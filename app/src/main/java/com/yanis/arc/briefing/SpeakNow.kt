package com.yanis.arc.briefing

import android.content.Context
import com.yanis.arc.data.MessageAlert
import com.yanis.arc.voice.WakeWordService

/**
 * Réponse que l'utilisateur a lui-même demandée (Claude, l'atelier, une réflexion) : dite aussitôt s'il est sur l'écran de YANIS,
 * sans toucher de notification. Jamais pour un message reçu, ni ailleurs, ni en mode travail ou discret.
 * Arrivée ailleurs ou écran éteint : elle est gardée et dite dès la prochaine ouverture de YANIS, une seule fois.
 */
object SpeakNow {
    /** Posé par l'écran principal quand il est ouvert après l'entrée. */
    @Volatile var sink: ((String) -> Unit)? = null

    fun allowed(visible: Boolean, onYanis: Boolean, unlocked: Boolean, mode: String): Boolean =
        visible && onYanis && unlocked && mode != "work" && mode != "quiet"

    private const val KEEP_MS = 12 * 3_600_000L
    /** Réponses pas encore dites, une par origine (la plus récente), dans l'ordre d'arrivée. */
    private val waiting = LinkedHashMap<String, Pair<String, Long>>()
    private val notices = mapOf(MorningBriefing.MARK_CLAUDE to 7451, MorningBriefing.MARK_PROJECT to 7442, MorningBriefing.MARK_THOUGHT to 7431)

    fun markOf(marked: String): String? = notices.keys.firstOrNull { marked.startsWith(it) }

    fun keep(marked: String, now: Long = System.currentTimeMillis()) {
        val mark = markOf(marked) ?: return
        synchronized(waiting) { waiting.remove(mark); waiting[mark] = marked to now }
    }

    fun forget(mark: String) { synchronized(waiting) { waiting.remove(mark) } }

    /** La plus ancienne réponse à dire, sans la retirer. Rien en mode discret. */
    fun next(mode: String, now: Long = System.currentTimeMillis()): String? = synchronized(waiting) {
        waiting.entries.removeAll { now - it.value.second > KEEP_MS }
        if (mode == "quiet") null else waiting.values.firstOrNull()?.first
    }

    fun next(ctx: Context): String? = next(MessageAlert.mode(ctx))

    /** Dite : plus rien à redire, et la notification devenue inutile disparaît. */
    fun told(ctx: Context, marked: String) {
        val mark = markOf(marked) ?: return
        forget(mark)
        if (mark == MorningBriefing.MARK_CLAUDE) com.yanis.arc.data.TaskQueue.heard(com.yanis.arc.control.ClaudeTermux.TITLE)
        if (mark == MorningBriefing.MARK_THOUGHT) com.yanis.arc.data.TaskQueue.heard("Réflexion")
        runCatching { (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager)?.cancel(notices.getValue(mark)) }
    }

    /** Vrai si YANIS prend la parole ; sinon l'appelant garde sa notification. */
    fun offer(ctx: Context, marked: String): Boolean {
        val out = sink
        val power = ctx.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
        val guard = ctx.getSystemService(Context.KEYGUARD_SERVICE) as? android.app.KeyguardManager
        val unlocked = power?.isInteractive == true && guard?.isKeyguardLocked != true
        if (!allowed(WakeWordService.activityVisible, out != null, unlocked, MessageAlert.mode(ctx))) { keep(marked); return false }
        return runCatching { out!!(marked) }.isSuccess
    }
}

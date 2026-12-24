package com.yanis.arc.briefing

import android.content.Context
import com.yanis.arc.data.MessageAlert

/**
 * Réponse que l'utilisateur a lui-même demandée (Claude, l'atelier, une réflexion) : dite aussitôt s'il est sur l'écran de YANIS,
 * sans toucher de notification. Jamais pour un message reçu, ni ailleurs, ni en mode travail ou discret.
 * Arrivée ailleurs ou écran éteint : elle est gardée et dite dès la prochaine ouverture de YANIS, une seule fois.
 */
object SpeakNow {
    /** Un écran de YANIS. [front] est lu au moment de parler : une ancienne copie de l'écran qui se ferme ne coupe plus la parole à la nouvelle. */
    class Screen(val front: () -> Boolean, val talking: () -> Boolean, val say: ((String) -> Unit)?)

    private val screens = java.util.concurrent.CopyOnWriteArrayList<Screen>()
    fun add(s: Screen) { screens.add(s) }
    fun remove(s: Screen) { screens.remove(s) }

    /** En conversation, il parle déjà avec YANIS : les modes travail et discret n'empêchent pas de donner ce qu'il a demandé. */
    fun allowed(visible: Boolean, onYanis: Boolean, unlocked: Boolean, mode: String, talking: Boolean = false): Boolean =
        visible && onYanis && unlocked && (talking || (mode != "work" && mode != "quiet"))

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

    /** La plus ancienne réponse à dire, sans la retirer. En mode discret : seulement s'il a lui-même ouvert la conversation. */
    fun next(mode: String, now: Long = System.currentTimeMillis(), talking: Boolean = false): String? = synchronized(waiting) {
        waiting.entries.removeAll { now - it.value.second > KEEP_MS }
        if (mode == "quiet" && !talking) null else waiting.values.firstOrNull()?.first
    }

    fun next(ctx: Context, talking: Boolean = false): String? = next(MessageAlert.mode(ctx), talking = talking)

    /** Dite : plus rien à redire, et la notification devenue inutile disparaît. */
    fun told(ctx: Context, marked: String) {
        val mark = markOf(marked) ?: return
        forget(mark)
        if (mark == MorningBriefing.MARK_CLAUDE) com.yanis.arc.data.TaskQueue.heard(com.yanis.arc.control.ClaudeTermux.TITLE)
        if (mark == MorningBriefing.MARK_THOUGHT) com.yanis.arc.data.TaskQueue.heard("Réflexion")
        runCatching { (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager)?.cancel(notices.getValue(mark)) }
    }

    private fun unlocked(ctx: Context): Boolean {
        val power = ctx.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
        val guard = ctx.getSystemService(Context.KEYGUARD_SERVICE) as? android.app.KeyguardManager
        return power?.isInteractive == true && guard?.isKeyguardLocked != true
    }

    /** Vrai si YANIS prend la parole ; sinon la réponse est gardée et l'appelant met sa notification. */
    fun offer(ctx: Context, marked: String): Boolean {
        val mode = MessageAlert.mode(ctx)
        val front = screens.lastOrNull { it.front() }
        val out = screens.lastOrNull { it.front() && it.say != null }
        val open = unlocked(ctx)
        if (allowed(front != null, out != null, open, mode, out?.talking?.invoke() == true) && runCatching { out!!.say!!(marked) }.isSuccess) return true
        keep(marked)
        // Sans paroles ni contenu : seulement la raison, pour le journal de panne.
        com.yanis.arc.data.VoiceJournal.note(com.yanis.arc.data.VoiceJournal.Kind.ANSWER_KEPT, when {
            front == null -> "YANIS n'était pas à l'écran"; !open -> "téléphone verrouillé"; out == null -> "écran d'entrée avec code"
            mode == "quiet" -> "mode discret"; mode == "work" -> "mode travail"; else -> "voix indisponible" })
        return false
    }

    @Volatile private var retried = "" to 0L

    /** Rappelé toutes les trois secondes par l'écran ouvert : une réponse gardée finit toujours par être dite. */
    fun retry(ctx: Context, now: Long = System.currentTimeMillis()) {
        val mode = MessageAlert.mode(ctx)
        val text = next(mode, now) ?: return
        val out = screens.lastOrNull { it.front() && it.say != null } ?: return
        if (!allowed(true, true, unlocked(ctx), mode) || (retried.first == text && now - retried.second < 20_000L)) return
        retried = text to now
        runCatching { out.say!!(text) }
    }
}

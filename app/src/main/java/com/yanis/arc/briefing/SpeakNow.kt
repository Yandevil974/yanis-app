package com.yanis.arc.briefing

import android.content.Context
import com.yanis.arc.data.MessageAlert
import com.yanis.arc.voice.WakeWordService

/**
 * Réponse que l'utilisateur a lui-même demandée (Claude, l'atelier, une réflexion) : dite aussitôt s'il est sur l'écran de YANIS,
 * sans toucher de notification. Jamais pour un message reçu, ni ailleurs, ni en mode travail ou discret.
 */
object SpeakNow {
    /** Posé par l'écran principal quand il est ouvert après l'entrée. */
    @Volatile var sink: ((String) -> Unit)? = null

    fun allowed(visible: Boolean, onYanis: Boolean, unlocked: Boolean, mode: String): Boolean =
        visible && onYanis && unlocked && mode != "work" && mode != "quiet"

    /** Vrai si YANIS prend la parole ; sinon l'appelant garde sa notification. */
    fun offer(ctx: Context, marked: String): Boolean {
        val out = sink
        val power = ctx.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
        val guard = ctx.getSystemService(Context.KEYGUARD_SERVICE) as? android.app.KeyguardManager
        val unlocked = power?.isInteractive == true && guard?.isKeyguardLocked != true
        if (!allowed(WakeWordService.activityVisible, out != null, unlocked, MessageAlert.mode(ctx))) return false
        return runCatching { out!!(marked) }.isSuccess
    }
}

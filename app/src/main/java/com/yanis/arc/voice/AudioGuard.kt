package com.yanis.arc.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent

/**
 * PROTECTION DE LA MUSIQUE (v56).
 *
 * Problème constaté sur l'appareil : dès qu'une musique joue, le lecteur se met
 * en pause « systématiquement ».
 *
 * Cause réelle : la reconnaissance vocale et la synthèse vocale demandent le
 * FOCUS AUDIO à Android. Spotify et compagnie réagissent à cette perte de focus
 * en mettant la lecture en pause — c'est leur comportement normal, pas un bug
 * de YANIS. Deux conséquences visibles :
 *   1. la musique s'arrête pendant une écoute ou une réponse ;
 *   2. le micro et la musique se disputent l'audio (le conflit signalé).
 *
 * Ce que fait cette classe :
 *   • [pauseWakeWhileMusic] : le service du mot d'activation cesse d'ouvrir le
 *     micro tant qu'une musique joue (réglage, désactivé par défaut) ;
 *   • [capture] / [resumeIfInterrupted] : quand YANIS prend la parole ou écoute,
 *     il retient si une musique jouait, puis renvoie une touche « lecture » pour
 *     la relancer — au lieu de laisser l'utilisateur le faire à la main.
 *
 * Limite honnête : on ne peut pas empêcher le moteur de reconnaissance du
 * téléphone de prendre le focus (il appartient à Google/Samsung). On peut
 * seulement rendre la main proprement, et éviter d'ouvrir le micro pour rien.
 */
object AudioGuard {

    private var musicWasPlaying = false
    private var capturedAt = 0L

    private fun audioManager(context: Context): AudioManager? =
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    fun isMusicActive(context: Context): Boolean =
        runCatching { audioManager(context)?.isMusicActive == true }.getOrDefault(false)

    /** À appeler AVANT d'ouvrir le micro ou de parler. */
    fun capture(context: Context) {
        musicWasPlaying = isMusicActive(context)
        capturedAt = System.currentTimeMillis()
    }

    /**
     * À appeler APRÈS l'écoute ou la réponse : si une musique jouait et qu'elle
     * s'est arrêtée entre-temps, on renvoie « lecture ».
     *
     * Le délai est nécessaire : le lecteur met une seconde ou deux à réagir à
     * la perte de focus, et lui envoyer la touche trop tôt ne ferait rien.
     */
    fun resumeIfInterrupted(context: Context, delayMs: Long = 1_600L) {
        if (!musicWasPlaying) return
        musicWasPlaying = false
        Handler(Looper.getMainLooper()).postDelayed({
            if (!isMusicActive(context)) sendMediaPlay(context)
        }, delayMs)
    }

    /** Abandon : l'utilisateur a lui-même arrêté la musique, on ne relance pas. */
    fun cancelPendingResume() {
        musicWasPlaying = false
    }

    fun elapsedSinceCapture(): Long = System.currentTimeMillis() - capturedAt

    private fun sendMediaPlay(context: Context) {
        runCatching {
            val am = audioManager(context) ?: return@runCatching
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY))
        }
    }

    /**
     * Attributs audio de la voix de YANIS : parole d'assistant.
     *
     * Avec ces attributs, Android présente la synthèse comme une annonce
     * d'assistant, ce qui laisse beaucoup de lecteurs « baisser » le son au
     * lieu de s'arrêter. Le résultat dépend du lecteur : c'est une amélioration,
     * pas une garantie — la reprise automatique ci-dessus reste le filet.
     */
    fun speechAttributes(): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

    /** Description lisible de l'état, pour les réglages. */
    fun describe(context: Context): String =
        if (isMusicActive(context)) "Musique en cours : YANIS parle sans la couper définitivement."
        else "Aucune musique en cours."
}

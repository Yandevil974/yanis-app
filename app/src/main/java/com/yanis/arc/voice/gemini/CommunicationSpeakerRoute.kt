package com.yanis.arc.voice.gemini

/**
 * En mode communication, Android peut envoyer la voix vers l'écouteur d'appel.
 * Choisit le haut-parleur, sauf si un casque ou une autre sortie externe est disponible.
 */
class CommunicationSpeakerRoute(
    private val hasExternalOutput: () -> Boolean,
    private val selectSpeaker: () -> Boolean,
    private val restore: () -> Unit
) {
    enum class Result { SPEAKER, EXTERNAL, FAILED }

    private var owned = false

    fun enter(): Result {
        check(!owned)
        return try {
            if (hasExternalOutput()) return Result.EXTERNAL
            // Acquis avant l'appel : une exception en cours de route sera quand même nettoyée.
            owned = true
            if (selectSpeaker()) Result.SPEAKER else { release(); Result.FAILED }
        } catch (_: Exception) {
            release()
            Result.FAILED
        }
    }

    fun release() {
        if (!owned) return
        owned = false
        try { restore() } catch (_: Exception) { /* Android peut avoir retiré l'accès. */ }
    }
}

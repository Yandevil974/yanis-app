package com.yanis.arc.voice

/** Les identifiants de voix appartiennent à un moteur précis. */
internal object VoiceSelectionRules {
    fun canRestore(savedEngine: String?, currentEngine: String?, savedVoice: String?, availableFrenchNames: Set<String>): Boolean =
        !savedEngine.isNullOrBlank() && savedEngine == currentEngine &&
            !savedVoice.isNullOrBlank() && savedVoice in availableFrenchNames
}

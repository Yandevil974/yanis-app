package com.yanis.arc.voice

/** Une nouvelle écoute n'est permise qu'après la fin confirmée de la réponse en cours. */
internal object VoiceAutoRearm {
    fun shouldRearm(active: Boolean, currentTurn: Long, callbackTurn: Long, phase: ConversationTurn.Phase): Boolean =
        active && currentTurn == callbackTurn && phase == ConversationTurn.Phase.SPEAKING
}

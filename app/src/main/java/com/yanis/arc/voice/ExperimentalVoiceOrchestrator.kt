package com.yanis.arc.voice

/**
 * Pont expérimental, non activé par l'application. Tous les appels et callbacks
 * doivent arriver sur le même thread. Les adaptateurs sont interchangeables ;
 * aucun ne doit être lancé sans action explicite de l'utilisateur.
 */
internal interface ExperimentalVoicePorts {
    fun listen(turn: Long)
    fun cancelListening()
    fun requestReply(turn: Long, text: String)
    fun speak(turn: Long, text: String)
    fun stopSpeaking()
}

internal class ExperimentalVoiceOrchestrator(
    private val ports: ExperimentalVoicePorts,
    private val voiceEnabled: () -> Boolean,
    private val onPhase: (ConversationTurn.Phase) -> Unit,
    private val onError: (String) -> Unit
) {
    private val turn = ConversationTurn()
    val phase: ConversationTurn.Phase get() = turn.phase
    val currentTurn: Long get() = turn.currentTurn
    private var closed = false

    private fun publish() = onPhase(turn.phase)

    fun start() {
        if (closed) return
        val result = turn.start()
        publish()
        if (result.effect == ConversationTurn.Effect.START_LISTENING) ports.listen(turn.currentTurn)
    }

    fun recognized(id: Long, text: String) {
        if (closed) return
        val result = turn.recognized(id, text)
        publish()
        if (result.effect == ConversationTurn.Effect.THINK) ports.requestReply(id, text.trim())
    }

    fun replyReady(id: Long, text: String) {
        if (closed) return
        val result = turn.replyReady(id, text, voiceEnabled())
        publish()
        if (result.effect == ConversationTurn.Effect.SPEAK) ports.speak(id, text)
    }

    fun speechStarted(id: Long) {
        if (closed) return
        turn.speechStarted(id)
        publish()
    }

    fun speechFinished(id: Long) {
        if (closed) return
        turn.speechFinished(id)
        publish()
    }

    fun failed(id: Long, phase: ConversationTurn.Phase, message: String) {
        if (closed) return
        val before = turn.phase
        turn.failed(id, phase)
        if (before != ConversationTurn.Phase.ERROR && turn.phase == ConversationTurn.Phase.ERROR) {
            publish()
            onError(message)
        }
    }

    /** Annuler une demande n'annule pas nécessairement une action déjà lancée par le cerveau. */
    fun cancel() {
        if (closed) return
        val result = turn.cancel()
        publish()
        when (result.effect) {
            ConversationTurn.Effect.CANCEL_LISTENING -> ports.cancelListening()
            ConversationTurn.Effect.STOP_SPEAKING -> ports.stopSpeaking()
            else -> Unit
        }
    }

    fun close() {
        if (closed) return
        cancel()
        closed = true
    }
}

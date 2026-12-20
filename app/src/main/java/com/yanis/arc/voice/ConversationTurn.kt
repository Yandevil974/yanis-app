package com.yanis.arc.voice

/**
 * Prototype isolé d'un tour vocal. Cette classe ne lance ni micro, ni réseau,
 * ni synthèse : les adaptateurs devront rapporter les événements réels.
 * Elle n'est pas encore raccordée à l'application.
 */
internal class ConversationTurn {
    enum class Phase { IDLE, LISTENING, THINKING, PREPARING_REPLY, SPEAKING, ERROR }
    enum class Effect { NONE, START_LISTENING, THINK, SPEAK, CANCEL_LISTENING, STOP_SPEAKING }
    data class Result(val phase: Phase, val effect: Effect = Effect.NONE)

    var phase: Phase = Phase.IDLE
        private set
    private var turn: Long = 0
    val currentTurn: Long get() = turn

    private fun result(effect: Effect = Effect.NONE) = Result(phase, effect)

    /** Nouvelle demande explicite. Aucun redémarrage automatique du micro. */
    fun start(): Result {
        if (phase != Phase.IDLE && phase != Phase.ERROR) return result()
        turn++
        phase = Phase.LISTENING
        return result(Effect.START_LISTENING)
    }

    fun recognized(id: Long, text: String): Result {
        if (id != turn || phase != Phase.LISTENING) return result()
        if (text.isBlank()) {
            phase = Phase.IDLE
            return result()
        }
        phase = Phase.THINKING
        return result(Effect.THINK)
    }

    fun replyReady(id: Long, text: String, voiceEnabled: Boolean): Result {
        if (id != turn || phase != Phase.THINKING) return result()
        if (!voiceEnabled || text.isBlank()) {
            phase = Phase.IDLE
            return result()
        }
        phase = Phase.PREPARING_REPLY
        return result(Effect.SPEAK)
    }

    /** Un appel speak() accepté ne prouve pas encore que le son a commencé. */
    fun speechStarted(id: Long): Result {
        if (id == turn && phase == Phase.PREPARING_REPLY) phase = Phase.SPEAKING
        return result()
    }

    fun speechFinished(id: Long): Result {
        if (id == turn && (phase == Phase.PREPARING_REPLY || phase == Phase.SPEAKING)) phase = Phase.IDLE
        return result()
    }

    /** Une panne ou un délai sans callback n'est pas assimilé à une fin réussie. */
    fun failed(id: Long, expectedPhase: Phase): Result {
        if (id == turn && phase == expectedPhase && phase != Phase.IDLE && phase != Phase.ERROR) {
            phase = Phase.ERROR
        }
        return result()
    }

    /** Arrêt explicite, avec invalidation des retours tardifs de l'ancien tour. */
    fun cancel(): Result {
        val effect = when (phase) {
            Phase.LISTENING -> Effect.CANCEL_LISTENING
            Phase.PREPARING_REPLY, Phase.SPEAKING -> Effect.STOP_SPEAKING
            else -> Effect.NONE
        }
        turn++
        phase = Phase.IDLE
        return result(effect)
    }
}

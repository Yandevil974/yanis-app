package com.yanis.arc.voice

import com.yanis.arc.voice.ConversationTurn.Effect
import com.yanis.arc.voice.ConversationTurn.Phase
import org.junit.Assert.assertEquals
import org.junit.Test

class ConversationTurnTest {
    @Test fun completeTurnRequiresActualSpeechStartAndFinish() {
        val c = ConversationTurn()
        assertEquals(Effect.START_LISTENING, c.start().effect)
        val id = c.currentTurn
        assertEquals(Effect.THINK, c.recognized(id, "Bonjour").effect)
        assertEquals(Effect.SPEAK, c.replyReady(id, "Bonjour Yanis", true).effect)
        assertEquals(Phase.PREPARING_REPLY, c.phase)
        c.speechStarted(id)
        assertEquals(Phase.SPEAKING, c.phase)
        c.speechFinished(id)
        assertEquals(Phase.IDLE, c.phase)
    }

    @Test fun cancelInvalidatesLateEventsAndOnlyStopsRelevantEngine() {
        val c = ConversationTurn()
        c.start()
        val old = c.currentTurn
        assertEquals(Effect.CANCEL_LISTENING, c.cancel().effect)
        c.start()
        c.recognized(old, "ancienne demande")
        assertEquals(Phase.LISTENING, c.phase)
        val id = c.currentTurn
        c.recognized(id, "nouvelle demande")
        c.replyReady(id, "réponse", true)
        assertEquals(Effect.STOP_SPEAKING, c.cancel().effect)
        c.speechStarted(id)
        assertEquals(Phase.IDLE, c.phase)
    }

    @Test fun emptyInputAndDisabledVoiceDoNotInventSpeech() {
        val c = ConversationTurn()
        c.start()
        c.recognized(c.currentTurn, "  ")
        assertEquals(Phase.IDLE, c.phase)
        c.start()
        val id = c.currentTurn
        c.recognized(id, "Bonjour")
        assertEquals(Effect.NONE, c.replyReady(id, "Réponse", false).effect)
        assertEquals(Phase.IDLE, c.phase)
    }

    @Test fun duplicatesAndFailuresDoNotStartNewWork() {
        val c = ConversationTurn()
        c.start()
        val id = c.currentTurn
        assertEquals(Effect.NONE, c.start().effect)
        c.recognized(id, "Bonjour")
        assertEquals(Effect.NONE, c.recognized(id, "Bonjour").effect)
        c.replyReady(id, "Réponse", true)
        c.failed(id, Phase.LISTENING) // erreur du micro reçue après la reconnaissance
        assertEquals(Phase.PREPARING_REPLY, c.phase)
        c.failed(id, Phase.PREPARING_REPLY)
        assertEquals(Phase.ERROR, c.phase)
        c.speechStarted(id)
        c.speechFinished(id)
        assertEquals(Phase.ERROR, c.phase)
        assertEquals(Effect.START_LISTENING, c.start().effect)
        c.failed(id, Phase.LISTENING)
        assertEquals(Phase.LISTENING, c.phase)
    }

    @Test fun blankReplyAndCallbacksFromOtherTurnsAreIgnored() {
        val c = ConversationTurn()
        c.start()
        val id = c.currentTurn
        c.speechStarted(id)
        assertEquals(Phase.LISTENING, c.phase)
        c.recognized(id, "Question")
        c.replyReady(id + 1, "Ancienne réponse", true)
        assertEquals(Phase.THINKING, c.phase)
        c.replyReady(id, " ", true)
        assertEquals(Phase.IDLE, c.phase)
    }
}

package com.yanis.arc.voice

import com.yanis.arc.voice.ConversationTurn.Phase
import org.junit.Assert.assertEquals
import org.junit.Test

class ExperimentalVoiceOrchestratorTest {
    private class Ports : ExperimentalVoicePorts {
        val calls = mutableListOf<String>()
        override fun listen(turn: Long) { calls.add("listen:$turn") }
        override fun cancelListening() { calls.add("cancel-listen") }
        override fun requestReply(turn: Long, text: String) { calls.add("brain:$turn:$text") }
        override fun speak(turn: Long, text: String) { calls.add("speak:$turn:$text") }
        override fun stopSpeaking() { calls.add("stop-speech") }
    }
    @Test fun voiceCycleWaitsForRealEvents() {
        val ports = Ports()
        val phases = mutableListOf<Phase>()
        val errors = mutableListOf<String>()
        val c = ExperimentalVoiceOrchestrator(ports, { true }, { phases.add(it) }, { errors.add(it) })
        c.start()
        val id = c.currentTurn
        c.recognized(id, " Bonjour ")
        c.replyReady(id, "Salut")
        assertEquals(Phase.PREPARING_REPLY, c.phase)
        c.speechStarted(id)
        assertEquals(Phase.SPEAKING, c.phase)
        c.speechFinished(id)
        assertEquals(Phase.IDLE, c.phase)
        assertEquals(listOf("listen:$id", "brain:$id:Bonjour", "speak:$id:Salut"), ports.calls)
        assertEquals(emptyList<String>(), errors)
    }
    @Test fun canceledTurnsAndLateResultsCannotRestartVoice() {
        val ports = Ports()
        val c = ExperimentalVoiceOrchestrator(ports, { true }, {}, {})
        c.start()
        val old = c.currentTurn
        c.recognized(old, "Bonjour")
        c.cancel()
        c.start()
        val current = c.currentTurn
        c.replyReady(old, "Ancienne réponse")
        c.failed(old, Phase.LISTENING, "ancienne erreur")
        assertEquals(Phase.LISTENING, c.phase)
        assertEquals(listOf("listen:$old", "brain:$old:Bonjour", "listen:$current"), ports.calls)
    }
    @Test fun stopAndCloseDoNotReopenMicrophone() {
        val ports = Ports()
        val c = ExperimentalVoiceOrchestrator(ports, { true }, {}, {})
        c.start()
        val id = c.currentTurn
        c.recognized(id, "Question")
        c.replyReady(id, "Réponse")
        c.speechStarted(id)
        c.close()
        c.speechFinished(id)
        c.start()
        assertEquals(listOf("listen:$id", "brain:$id:Question", "speak:$id:Réponse", "stop-speech"), ports.calls)
        assertEquals(Phase.IDLE, c.phase)
    }
    @Test fun voiceDisabledAndErrorsStayHonest() {
        val ports = Ports()
        val errors = mutableListOf<String>()
        val c = ExperimentalVoiceOrchestrator(ports, { false }, {}, { errors.add(it) })
        c.start()
        val first = c.currentTurn
        c.recognized(first, "Question")
        c.replyReady(first, "Réponse écrite")
        assertEquals(Phase.IDLE, c.phase)
        c.start()
        val second = c.currentTurn
        c.failed(second, Phase.LISTENING, "Micro indisponible")
        c.failed(second, Phase.LISTENING, "Doublon")
        assertEquals(listOf("Micro indisponible"), errors)
        assertEquals(listOf("listen:$first", "brain:$first:Question", "listen:$second"), ports.calls)
    }
}

package com.yanis.arc.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceAutoRearmTest {
    @Test fun resumesOnlyAfterConfirmedCurrentSpeech() {
        assertTrue(VoiceAutoRearm.shouldRearm(true, 3, 3, ConversationTurn.Phase.SPEAKING))
        assertFalse(VoiceAutoRearm.shouldRearm(false, 3, 3, ConversationTurn.Phase.SPEAKING))
        assertFalse(VoiceAutoRearm.shouldRearm(true, 4, 3, ConversationTurn.Phase.SPEAKING))
        assertFalse(VoiceAutoRearm.shouldRearm(true, 3, 3, ConversationTurn.Phase.PREPARING_REPLY))
        assertFalse(VoiceAutoRearm.shouldRearm(true, 3, 3, ConversationTurn.Phase.LISTENING))
    }
}

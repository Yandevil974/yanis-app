package com.yanis.arc.avatar

import com.yanis.arc.assistant.AssistantState as A
import com.yanis.arc.voice.ReplySpeechState as S
import org.junit.Assert.*
import org.junit.Test

class AwakeAvatarStateTest {
    private fun resolve(a: A, s: S, visible: Boolean = true, ready: Boolean = true) =
        AwakeAvatarRules.resolve(a, s, visible, ready)

    @Test fun listeningAndThinkingWakeButDoNotLightHeart() {
        for ((a, expected) in listOf(A.LISTENING to AvatarActivity.LISTENING, A.THINKING to AvatarActivity.THINKING, A.EXECUTING to AvatarActivity.EXECUTING)) {
            val state = resolve(a, S.IDLE)
            assertEquals(expected, state.activity)
            assertTrue(state.wantsAwake)
            assertFalse(state.heartLit)
        }
    }
    @Test fun onlyConfirmedSpeechLightsHeartEvenAfterEstimateEnds() {
        assertFalse(resolve(A.SPEAKING, S.PENDING).heartLit)
        assertFalse(resolve(A.SPEAKING, S.IDLE).heartLit)
        val speaking = resolve(A.IDLE, S.SPEAKING)
        assertEquals(AvatarActivity.SPEAKING, speaking.activity)
        assertTrue(speaking.heartLit)
        val uncertain = resolve(A.SPEAKING, S.UNKNOWN)
        assertEquals(AvatarActivity.UNCERTAIN, uncertain.activity)
        assertFalse(uncertain.heartLit)
        assertEquals(AvatarActivity.REST, resolve(A.IDLE, S.IDLE).activity)
    }
    @Test fun unavailableAvatarOrHiddenHologramNeverReplacesRestScene() {
        assertFalse(resolve(A.LISTENING, S.IDLE, ready = false).mayShowAvatar)
        assertFalse(resolve(A.LISTENING, S.IDLE, visible = false).mayShowAvatar)
        assertFalse(resolve(A.IDLE, S.IDLE).mayShowAvatar)
        assertTrue(resolve(A.LISTENING, S.IDLE).mayShowAvatar)
    }
    @Test fun interruptionAndErrorDoNotPretendSpeech() {
        assertEquals(AvatarActivity.LISTENING, resolve(A.LISTENING, S.IDLE).activity)
        assertEquals(AvatarActivity.ERROR, resolve(A.ERROR, S.IDLE).activity)
        assertFalse(resolve(A.ERROR, S.IDLE).heartLit)
        assertEquals(AvatarActivity.REST, resolve(A.IDLE, S.UNKNOWN).activity)
    }
}

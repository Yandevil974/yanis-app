package com.yanis.arc.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplySpeechTrackerTest {
    @Test fun pendingIsNotSpeakingAndStartAndFinishAreConfirmed() {
        val t = ReplySpeechTracker()
        t.requested("one")
        assertFalse(t.speaking.value)
        t.started("one")
        assertTrue(t.speaking.value)
        t.finished("one")
        assertFalse(t.speaking.value)
    }

    @Test fun lateCallbacksAndOtherUtterancesDoNotAffectCurrentReply() {
        val t = ReplySpeechTracker()
        t.requested("old")
        t.started("old")
        t.requested("new")
        t.started("old")
        assertFalse(t.speaking.value)
        t.started("new")
        t.finished("old")
        t.finished(null)
        assertTrue(t.speaking.value)
        t.finished("new")
        assertFalse(t.speaking.value)
        t.started("new")
        assertFalse(t.speaking.value)
    }

    @Test fun failureOrInterruptionClearsAndIgnoresLateStart() {
        val t = ReplySpeechTracker()
        t.requested("reply")
        t.clear()
        t.started("reply")
        assertFalse(t.speaking.value)
    }
    @Test fun missingCallbackBecomesUnknownAndCannotStayLit() {
        val t = ReplySpeechTracker()
        t.requested("one")
        assertEquals(ReplySpeechState.PENDING, t.state.value)
        t.started("one")
        assertEquals(ReplySpeechState.SPEAKING, t.state.value)
        t.timedOut("one")
        assertEquals(ReplySpeechState.UNKNOWN, t.state.value)
        assertFalse(t.speaking.value)
        t.started("one")
        t.finished("one")
        assertEquals(ReplySpeechState.UNKNOWN, t.state.value)
    }

    @Test fun oldTimeoutCannotAffectNewReplyAndRecoveryWorks() {
        val t = ReplySpeechTracker()
        t.requested("old")
        t.requested("new")
        t.started("new")
        t.timedOut("old")
        assertEquals(ReplySpeechState.SPEAKING, t.state.value)
        t.finished("new")
        assertEquals(ReplySpeechState.IDLE, t.state.value)
        t.requested("pending")
        t.timedOut("pending")
        assertEquals(ReplySpeechState.UNKNOWN, t.state.value)
        t.requested("next")
        t.started("next")
        t.finished("next")
        assertEquals(ReplySpeechState.IDLE, t.state.value)
    }
}

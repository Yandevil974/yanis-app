package com.yanis.arc.voice.gemini

import org.junit.Assert.*
import org.junit.Test

class CommunicationModeGuardTest {
    @Test fun takesFreeModeAndReleasesIt() {
        var mode = 0
        val guard = CommunicationModeGuard({ mode }, { mode = it }, 0, 3)
        assertTrue(guard.enter()); assertEquals(3, mode)
        guard.release(); assertEquals(0, mode)
    }
    @Test fun doesNotTakeAnAlreadyActiveCall() {
        var mode = 2
        val guard = CommunicationModeGuard({ mode }, { mode = it }, 0, 3)
        assertFalse(guard.enter()); guard.release(); assertEquals(2, mode)
    }
    @Test fun doesNotOverwriteADifferentModeAtStop() {
        var mode = 0
        val guard = CommunicationModeGuard({ mode }, { mode = it }, 0, 3)
        assertTrue(guard.enter()); mode = 2
        guard.release(); assertEquals(2, mode)
    }
    @Test fun rejectedChangeDoesNotClaimMode() {
        var mode = 0
        val guard = CommunicationModeGuard({ mode }, { if (it == 3) error("rejeté") else mode = it }, 0, 3)
        assertFalse(guard.enter()); guard.release(); assertEquals(0, mode)
    }
}

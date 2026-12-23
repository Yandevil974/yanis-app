package com.yanis.arc.briefing

import org.junit.Assert.*
import org.junit.Test

class SpeakNowTest {
    @Test fun speaksOnlyOnYanisUnlockedAndNotDiscreet() {
        assertTrue(SpeakNow.allowed(true, true, true, "")); assertTrue(SpeakNow.allowed(true, true, true, "car"))
        assertFalse(SpeakNow.allowed(false, true, true, "")); assertFalse(SpeakNow.allowed(true, false, true, ""))
        assertFalse(SpeakNow.allowed(true, true, false, "")); assertFalse(SpeakNow.allowed(true, true, true, "quiet")); assertFalse(SpeakNow.allowed(true, true, true, "work"))
    }
}

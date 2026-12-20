package com.yanis.arc.voice.gemini

import org.junit.Assert.assertEquals
import org.junit.Test

class GeminiStreamStatsTest {
    @Test fun gapsAreOnlyComparedInsideOneAnswer() {
        val s = GeminiStreamStats()
        s.event(true, false, false, 100)
        s.event(true, false, false, 400)
        s.event(false, true, false, 401)
        s.event(true, false, false, 10_000)
        s.event(true, false, false, 10_200)
        assertEquals(300L, s.longestGapMs)
        s.event(false, false, true, 10_300)
        s.event(true, false, false, 100_000)
        assertEquals(300L, s.longestGapMs)
        s.reset()
        assertEquals(0L, s.longestGapMs)
    }
}

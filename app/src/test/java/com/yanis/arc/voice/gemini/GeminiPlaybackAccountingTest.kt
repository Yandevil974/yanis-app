package com.yanis.arc.voice.gemini

import org.junit.Assert.assertEquals
import org.junit.Test

class GeminiPlaybackAccountingTest {
    @Test fun countsQueuedInFlightAndSystemAudio() {
        val a = GeminiPlaybackAccounting()
        a.beginChunk(4800)
        assertEquals(200L, a.pendingMs(4800, 0))
        a.wrote(2400)
        assertEquals(200L, a.pendingMs(4800, 0))
        assertEquals(150L, a.pendingMs(4800, 1200))
        a.wrote(2400)
        assertEquals(100L, a.pendingMs(0, 0))
        assertEquals(0L, a.pendingMs(0, 2400))
    }
    @Test fun resetAndUnsignedPlaybackHeadAreSafe() {
        val a = GeminiPlaybackAccounting()
        a.beginChunk(4800); a.wrote(4800)
        assertEquals(0L, a.pendingMs(0, -1))
        a.reset()
        assertEquals(0L, a.pendingMs(0, 0))
    }
}

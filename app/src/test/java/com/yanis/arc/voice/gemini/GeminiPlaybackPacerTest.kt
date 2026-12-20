package com.yanis.arc.voice.gemini

import org.junit.Assert.*
import org.junit.Test

class GeminiPlaybackPacerTest {
    @Test fun buffersBrieflyButNeverStrandsShortAnswer() {
        val p = GeminiPlaybackPacer()
        assertFalse(p.ready(100, 0))
        assertFalse(p.ready(100, 149))
        assertTrue(p.ready(100, 150))
        assertTrue(p.ready(2, 151))
    }
    @Test fun readyImmediatelyWhenThresholdArrives() {
        val p = GeminiPlaybackPacer()
        assertFalse(p.ready(2, 0))
        assertTrue(p.ready(5760, 10))
    }
    @Test fun shortGapsDoNotRestartBufferingAndInterruptClearsState() {
        val p = GeminiPlaybackPacer()
        assertTrue(p.ready(5760, 0))
        assertFalse(p.ready(0, 1))
        assertTrue(p.ready(2, 200))
        p.reset()
        assertFalse(p.ready(2, 201))
        assertTrue(p.ready(2, 351))
    }
    @Test fun longSilenceStartsFreshBuffer() {
        val p = GeminiPlaybackPacer()
        assertTrue(p.ready(5760, 0))
        assertFalse(p.ready(0, 10))
        assertFalse(p.ready(0, 260))
        assertFalse(p.ready(2, 261))
        assertTrue(p.ready(2, 411))
    }
    @Test fun smoothModeBuffersMoreButHasBoundedWaitAndCanInterrupt() {
        val p = GeminiPlaybackPacer(smooth = true)
        assertFalse(p.ready(5760, 0))
        assertFalse(p.ready(5760, 449))
        assertTrue(p.ready(5760, 450))
        p.reset()
        assertFalse(p.ready(2, 451))
        assertTrue(p.ready(19_200, 460))
    }
    @Test fun smoothModeCanHoldAudioAcrossShortArrivalGap() {
        val p = GeminiPlaybackPacer(smooth = true)
        assertFalse(p.ready(4800, 0))
        assertFalse(p.ready(4800, 361))
        assertTrue(p.ready(19_200, 362))
    }
}

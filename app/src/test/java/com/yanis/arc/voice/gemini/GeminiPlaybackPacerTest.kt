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

    @Test fun aHoleMidAnswerRebuildsABiggerReserve() {
        val p = GeminiPlaybackPacer(smooth = true)
        assertTrue(p.ready(19_200, 0, false))
        assertFalse(p.ready(0, 100, false)); assertTrue(p.ready(960, 110, false)) // le haut-parleur a encore du son : aucun arrêt
        assertFalse(p.ready(0, 600, true)); assertEquals(0, p.takeDips())
        p.arrived()
        assertFalse(p.ready(19_200, 610, true)) // réserve plus grande après un vrai trou
        assertTrue(p.ready(28_800, 620, true))
        assertEquals(1, p.takeDips()); assertEquals(0, p.takeDips())
    }
    @Test fun theEndOfAnAnswerIsNotAHoleAndIsNeverDelayed() {
        val p = GeminiPlaybackPacer(smooth = true)
        assertFalse(p.ready(960, 0, true))
        p.answerComplete()
        assertTrue(p.ready(960, 5, true))
        assertFalse(p.ready(0, 400, true)); assertEquals(0, p.takeDips())
        p.arrived(); assertFalse(p.ready(960, 500, true)); assertEquals(0, p.takeDips())
    }
}

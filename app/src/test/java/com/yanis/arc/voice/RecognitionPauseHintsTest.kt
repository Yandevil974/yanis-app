package com.yanis.arc.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionPauseHintsTest {
    @Test fun normalModeStaysUnchanged() {
        assertEquals(RecognitionPauseHints.Durations(1500, 1200, 900), RecognitionPauseHints.forTrial(false))
    }
    @Test fun trialAsksForLongerPausesWithoutChangingMinimum() {
        val standard = RecognitionPauseHints.forTrial(false)
        val trial = RecognitionPauseHints.forTrial(true)
        assertTrue(trial.completeMs > standard.completeMs)
        assertTrue(trial.possibleMs > standard.possibleMs)
        assertEquals(standard.minimumMs, trial.minimumMs)
        assertTrue(trial.completeMs >= trial.possibleMs)
    }
}

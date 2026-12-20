package com.yanis.arc.voice.gemini

import org.junit.Assert.assertEquals
import org.junit.Test

class GeminiPlaybackEvidenceTest {
    @Test fun countsOnlyChangesWithinGenerationAndResets() {
        val e = GeminiPlaybackEvidence()
        e.sample(3)
        e.event(true, false, false, 0)
        e.sample(4)
        e.event(false, true, false, 0)
        e.sample(9)
        e.event(true, false, false, 0)
        e.sample(11)
        assertEquals(3, e.underrunsDuringGeneration)
        e.reset()
        assertEquals(0, e.underrunsDuringGeneration)
    }
    @Test fun capturesReserveBeforeInterruptWithoutInferringCause() {
        val e = GeminiPlaybackEvidence()
        e.event(true, false, false, 0)
        e.event(false, false, true, 1250)
        assertEquals(1, e.interruptionsWithQueuedAudio)
        assertEquals(1250L, e.lastQueuedMsAtInterruption)
        e.event(false, false, true, 0)
        assertEquals(1, e.interruptionsWithQueuedAudio)
        assertEquals(0L, e.lastQueuedMsAtInterruption)
    }
    @Test fun handlesAndroidCounterResetWithoutNegativeCounts() {
        val e = GeminiPlaybackEvidence()
        e.sample(10); e.event(true, false, false, 0)
        e.sample(2); e.sample(4)
        assertEquals(2, e.underrunsDuringGeneration)
    }
}

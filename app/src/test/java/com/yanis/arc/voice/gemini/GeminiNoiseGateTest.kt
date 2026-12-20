package com.yanis.arc.voice.gemini

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiNoiseGateTest {
    private fun chunk(amplitude: Int) = ByteArray(1280) { i ->
        if (i % 2 == 0) (amplitude and 0xff).toByte() else (amplitude shr 8).toByte()
    }
    private fun silent(data: ByteArray) = data.all { it == 0.toByte() }

    @Test fun passesEverythingWhenNothingPlays() {
        val gate = GeminiNoiseGate()
        val quiet = chunk(100)
        assertEquals(listOf(quiet), gate.process(quiet, false))
    }

    @Test fun replacesShortNoiseWithSilenceOfSameLength() {
        val gate = GeminiNoiseGate()
        assertTrue(gate.process(chunk(8000), true).isEmpty())
        val out = gate.process(chunk(100), true)
        assertEquals(2, out.size)
        assertTrue(out.all { silent(it) && it.size == 1280 })
    }

    @Test fun sustainedSpeechInterruptsWithItsBeginning() {
        val gate = GeminiNoiseGate()
        repeat(GeminiNoiseGate.OPEN_CHUNKS - 1) { assertTrue(gate.process(chunk(8000), true).isEmpty()) }
        val out = gate.process(chunk(8000), true)
        assertEquals(GeminiNoiseGate.OPEN_CHUNKS, out.size)
        assertTrue(out.none { silent(it) })
        val pause = chunk(100)
        assertEquals(listOf(pause), gate.process(pause, true))
    }

    @Test fun loudEnvironmentNeverPushesThresholdOutOfReach() {
        val gate = GeminiNoiseGate()
        repeat(2000) { gate.process(chunk(10000), false) }
        assertEquals(GeminiNoiseGate.MAX_THRESHOLD, gate.threshold, 0.0)
    }
}

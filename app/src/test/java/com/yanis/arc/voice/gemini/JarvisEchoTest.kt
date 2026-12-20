package com.yanis.arc.voice.gemini

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JarvisEchoTest {
    private fun pcm(vararg v: Int): ByteArray {
        val b = ByteArray(v.size * 2)
        v.forEachIndexed { i, s -> b[2 * i] = (s and 0xFF).toByte(); b[2 * i + 1] = ((s shr 8) and 0xFF).toByte() }
        return b
    }
    private fun sample(b: ByteArray, i: Int) = ((b[2 * i + 1].toInt() shl 8) or (b[2 * i].toInt() and 0xFF)).toShort().toInt()

    @Test fun impulseGetsThreeEchoesAndSilenceStaysSilent() {
        val e = JarvisEcho(1000) // retards : 14, 58, 150 échantillons
        val n = 400
        val input = ByteArray(n * 2)
        input[0] = 0x10; input[1] = 0x27 // 10000
        val out = e.process(input)
        assertEquals(8200, sample(out, 0))
        assertEquals(3000, sample(out, 14))
        assertEquals(2000, sample(out, 58))
        assertEquals(1200, sample(out, 150))
        assertEquals(0, sample(out, 300))
    }

    @Test fun stateCarriesAcrossChunksAndResetClearsIt() {
        val e = JarvisEcho(1000)
        e.process(pcm(10000) + ByteArray(2 * 9))
        val second = e.process(ByteArray(2 * 10))
        assertEquals(3000, sample(second, 4)) // échantillon 14 du flux
        e.reset()
        assertTrue((0 until 10).all { sample(e.process(ByteArray(20)), it) == 0 })
    }

    @Test fun neverOverflows() {
        val e = JarvisEcho(1000)
        val loud = pcm(*IntArray(300) { 32767 })
        val out = e.process(loud)
        assertTrue((0 until 300).all { sample(out, it) in -32768..32767 })
    }
}

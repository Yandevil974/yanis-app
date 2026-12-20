package com.yanis.arc.voice.gemini

import org.junit.Assert.*
import org.junit.Test

class GeminiPlaybackBufferTest {
    @Test fun manyTinyMessagesAreNotConfusedWithFiveSecondsOfAudio() {
        val buffer = GeminiPlaybackBuffer()
        repeat(200) { assertTrue(buffer.offer(listOf(ByteArray(100)))) }
        assertEquals(20_000, buffer.bytes)
        repeat(200) { assertEquals(100, buffer.poll()!!.size) }
        assertEquals(0, buffer.bytes)
        assertNull(buffer.poll())
    }
    @Test fun longBurstsAreBoundedAndRefusalIsAtomic() {
        val buffer = GeminiPlaybackBuffer()
        repeat(6) { assertTrue(buffer.offer(GeminiAudioChunks.split(ByteArray(240_000))!!)) }
        assertEquals(GeminiPlaybackBuffer.MAX_BYTES, buffer.bytes)
        assertFalse(buffer.offer(listOf(ByteArray(2))))
        assertEquals(GeminiPlaybackBuffer.MAX_BYTES, buffer.bytes)
        buffer.clear()
        assertEquals(0, buffer.bytes)
        assertNull(buffer.poll())
        assertTrue(buffer.offer(listOf(ByteArray(2))))
    }
    @Test fun clearDiscardsAllSoundOnInterruption() {
        val buffer = GeminiPlaybackBuffer()
        buffer.offer(listOf(byteArrayOf(1, 2), byteArrayOf(3, 4)))
        assertArrayEquals(byteArrayOf(1, 2), buffer.poll())
        buffer.clear()
        assertNull(buffer.poll())
        assertEquals(0, buffer.bytes)
    }
}

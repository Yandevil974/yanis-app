package com.yanis.arc.voice.gemini

import org.junit.Assert.*
import org.junit.Test

class GeminiAudioChunksTest {
    @Test fun largeAudioIsSplitWithoutLoss() {
        val original = ByteArray(96_002) { (it % 251).toByte() }
        val pieces = GeminiAudioChunks.split(original)!!
        assertTrue(pieces.all { it.size <= 4800 && it.size % 2 == 0 })
        val combined = pieces.fold(ByteArray(0)) { acc, part -> acc + part }
        assertArrayEquals(original, combined)
    }
    @Test fun invalidOrTooLargeAudioIsRejected() {
        assertNull(GeminiAudioChunks.split(byteArrayOf()))
        assertNull(GeminiAudioChunks.split(byteArrayOf(1)))
        assertNull(GeminiAudioChunks.split(ByteArray(240_002)))
        assertNotNull(GeminiAudioChunks.split(ByteArray(240_000)))
    }
}

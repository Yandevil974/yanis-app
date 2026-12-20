package com.yanis.arc.voice.gemini

/** PCM 16 bits : découpe bornée sans perte et sans couper un échantillon. */
object GeminiAudioChunks {
    const val PIECE_BYTES = 4800
    const val MAX_BYTES = 240_000
    fun split(pcm: ByteArray): List<ByteArray>? {
        if (pcm.isEmpty() || pcm.size % 2 != 0 || pcm.size > MAX_BYTES) return null
        return (pcm.indices step PIECE_BYTES).map { start ->
            pcm.copyOfRange(start, minOf(start + PIECE_BYTES, pcm.size))
        }
    }
}

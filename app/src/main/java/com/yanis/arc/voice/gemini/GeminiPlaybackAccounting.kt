package com.yanis.arc.voice.gemini

/** Estimation PCM mono 16 bits, sans conserver d'audio. Protégée par le verrou du lecteur. */
class GeminiPlaybackAccounting {
    private var writtenBytes = 0L
    var inFlightBytes = 0
        private set

    fun beginChunk(bytes: Int) { require(bytes >= 0); inFlightBytes = bytes }
    fun wrote(bytes: Int) {
        require(bytes in 0..inFlightBytes)
        inFlightBytes -= bytes
        writtenBytes += bytes.toLong()
    }
    fun reset() { writtenBytes = 0; inFlightBytes = 0 }

    /** Android expose le nombre de trames présentées comme entier non signé 32 bits. */
    fun pendingMs(queueBytes: Int, playbackHead: Int): Long {
        val headFrames = playbackHead.toLong() and 0xffff_ffffL
        val systemBytes = (writtenBytes - headFrames * 2L).coerceAtLeast(0L)
        return (queueBytes.toLong() + inFlightBytes + systemBytes) * 1000L /
            (GeminiLiveProtocol.OUTPUT_RATE * 2L)
    }
}

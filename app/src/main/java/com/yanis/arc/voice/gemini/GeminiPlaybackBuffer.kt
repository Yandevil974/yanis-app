package com.yanis.arc.voice.gemini

/** Limite sur les octets audio réels, pas sur le nombre de petits messages réseau. */
class GeminiPlaybackBuffer {
    companion object {
        // PCM mono 16 bits à 24 kHz : 30 secondes, au maximum 1,44 Mo en attente.
        const val MAX_BYTES = 1_440_000
        const val MAX_PIECES = 10_000
    }
    private val pieces = ArrayDeque<ByteArray>()
    var bytes: Int = 0
        private set

    /** L'appelant synchronise l'accès ; insertion tout ou rien. */
    fun offer(chunks: List<ByteArray>): Boolean {
        val incoming = chunks.sumOf { it.size.toLong() }
        if (incoming > MAX_BYTES - bytes || chunks.size > MAX_PIECES - pieces.size) return false
        chunks.forEach { pieces.addLast(it) }
        bytes += incoming.toInt()
        return true
    }
    fun poll(): ByteArray? {
        val chunk = pieces.removeFirstOrNull() ?: return null
        bytes -= chunk.size
        return chunk
    }
    fun clear() { pieces.clear(); bytes = 0 }
}

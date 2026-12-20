package com.yanis.arc.voice.gemini

/** Petit préchargement borné pour lisser les arrivées irrégulières, sans attendre un tour entier. */
class GeminiPlaybackPacer(private val smooth: Boolean = false) {
    companion object {
        const val TARGET_BYTES = 5760 // 120 ms de PCM mono 24 kHz / 16 bits
        const val MAX_WAIT_MS = 150L
        const val IDLE_RESET_MS = 250L
        const val SMOOTH_TARGET_BYTES = 19_200 // 400 ms de PCM 24 kHz
        const val SMOOTH_MAX_WAIT_MS = 450L
    }
    private var waitingSince: Long? = null
    private var emptySince: Long? = null
    private var started = false

    /** Horloge monotone en millisecondes ; à appeler sous le verrou de lecture. */
    fun ready(queuedBytes: Int, now: Long): Boolean {
        if (queuedBytes <= 0) {
            if (emptySince == null) emptySince = now
            if (now - (emptySince ?: now) >= IDLE_RESET_MS) reset()
            return false
        }
        emptySince = null
        if (started) return true
        if (waitingSince == null) waitingSince = now
        val targetBytes = if (smooth) SMOOTH_TARGET_BYTES else TARGET_BYTES
        val maxWaitMs = if (smooth) SMOOTH_MAX_WAIT_MS else MAX_WAIT_MS
        if (queuedBytes >= targetBytes || now - (waitingSince ?: now) >= maxWaitMs) {
            started = true
            waitingSince = null
            return true
        }
        return false
    }
    fun reset() { waitingSince = null; emptySince = null; started = false }
}

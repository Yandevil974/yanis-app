package com.yanis.arc.voice.gemini

/** Écarts entre réceptions dans une même réponse ; aucune donnée audio ni texte conservés. */
class GeminiStreamStats {
    private var previousAudioAt: Long? = null
    var longestGapMs: Long = 0
        private set

    fun event(hasAudio: Boolean, turnComplete: Boolean, interrupted: Boolean, now: Long) {
        if (hasAudio) {
            previousAudioAt?.let { previous ->
                val gap = (now - previous).coerceAtLeast(0)
                longestGapMs = maxOf(longestGapMs, gap)
            }
            previousAudioAt = now
        }
        if (turnComplete || interrupted) previousAudioAt = null
    }
    fun reset() { previousAudioAt = null; longestGapMs = 0 }
}

package com.yanis.arc.voice.gemini

/** Écarts entre réceptions dans une même réponse ; aucune donnée audio ni texte conservés. */
class GeminiStreamStats {
    private var previousAudioAt: Long? = null
    @Volatile var longestGapMs: Long = 0
        private set
    private var turnGapMs = 0L
    /** Plus long écart entre deux morceaux dans la dernière réponse terminée. */
    @Volatile var lastTurnGapMs: Long = 0
        private set

    @Synchronized fun event(hasAudio: Boolean, turnComplete: Boolean, interrupted: Boolean, now: Long) {
        if (hasAudio) {
            previousAudioAt?.let { previous ->
                val gap = (now - previous).coerceAtLeast(0)
                longestGapMs = maxOf(longestGapMs, gap)
                turnGapMs = maxOf(turnGapMs, gap)
            }
            previousAudioAt = now
        }
        if (turnComplete || interrupted) { previousAudioAt = null; lastTurnGapMs = turnGapMs; turnGapMs = 0L }
    }
    @Synchronized fun reset() { previousAudioAt = null; longestGapMs = 0 }
}

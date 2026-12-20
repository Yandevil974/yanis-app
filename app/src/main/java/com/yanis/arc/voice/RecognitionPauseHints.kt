package com.yanis.arc.voice

/** Indications facultatives : le service Android peut les ignorer. */
internal object RecognitionPauseHints {
    data class Durations(val completeMs: Long, val possibleMs: Long, val minimumMs: Long)
    fun forTrial(longPauses: Boolean): Durations = if (longPauses) {
        Durations(3500L, 2500L, 900L)
    } else {
        Durations(1500L, 1200L, 900L)
    }
}

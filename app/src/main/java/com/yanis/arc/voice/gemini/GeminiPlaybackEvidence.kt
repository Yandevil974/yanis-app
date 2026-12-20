package com.yanis.arc.voice.gemini

/** Compteurs locaux, sans voix ni transcription ; toutes les opérations sont sur le fil principal. */
class GeminiPlaybackEvidence {
    var underrunsDuringGeneration: Int = 0
        private set
    var interruptionsWithQueuedAudio: Int = 0
        private set
    var lastQueuedMsAtInterruption: Long = 0
        private set
    private var previousUnderruns: Int? = null
    private var generating = false

    /** Le compteur Android peut inclure des silences et peut repartir à zéro. */
    fun sample(underruns: Int) {
        val count = underruns.coerceAtLeast(0)
        val previous = previousUnderruns
        if (generating && previous != null && count >= previous) {
            underrunsDuringGeneration += count - previous
        }
        previousUnderruns = count
    }
    /** Appeler après avoir échantillonné le compteur et avant de vider le lecteur. */
    fun event(hasAudio: Boolean, turnComplete: Boolean, interrupted: Boolean, queuedMs: Long) {
        if (interrupted) {
            lastQueuedMsAtInterruption = queuedMs.coerceAtLeast(0)
            if (queuedMs > 0) interruptionsWithQueuedAudio++
            generating = false
            return
        }
        if (hasAudio) generating = true
        if (turnComplete) generating = false
    }
    fun reset() {
        underrunsDuringGeneration = 0
        interruptionsWithQueuedAudio = 0
        lastQueuedMsAtInterruption = 0
        previousUnderruns = null
        generating = false
    }
}

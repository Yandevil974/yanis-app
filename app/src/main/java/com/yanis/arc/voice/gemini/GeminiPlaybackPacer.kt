package com.yanis.arc.voice.gemini

/**
 * Petit préchargement borné pour lisser les arrivées irrégulières, sans attendre un tour entier.
 * En mode lissé, un trou en pleine réponse fait refaire une réserve, un peu plus grande à chaque trou :
 * une courte pause au lieu d'une voix hachée. La réserve redescend quand la connexion redevient bonne.
 */
class GeminiPlaybackPacer(private val smooth: Boolean = false) {
    companion object {
        const val TARGET_BYTES = 5760 // 120 ms de PCM mono 24 kHz / 16 bits
        const val MAX_WAIT_MS = 150L
        const val IDLE_RESET_MS = 250L
        const val SMOOTH_TARGET_BYTES = 19_200 // 400 ms de PCM 24 kHz
        const val SMOOTH_MAX_WAIT_MS = 450L
        const val STEP_BYTES = 9_600 // 200 ms
        const val MAX_EXTRA_BYTES = 28_800 // 600 ms de plus au maximum
    }
    private var waitingSince: Long? = null
    private var emptySince: Long? = null
    private var started = false
    private var complete = false
    private var emptied = false
    private var extra = 0
    private var answerDips = 0
    private var dips = 0

    /** Un morceau de voix arrive : la réponse n'est pas finie. */
    fun arrived() {
        // Le haut-parleur s'était tu et la réponse continue : c'était bien un trou, pas la fin.
        if (emptied && !complete && smooth) { dips++; answerDips++; extra = (extra + STEP_BYTES).coerceAtMost(MAX_EXTRA_BYTES) }
        emptied = false
        complete = false
    }

    /** Tout le son de la réponse est arrivé : plus rien à attendre, et la fin n'est pas un trou. */
    fun answerComplete() {
        if (!complete && answerDips == 0) extra = (extra - STEP_BYTES / 2).coerceAtLeast(0)
        answerDips = 0
        emptied = false
        complete = true
    }

    /** Trous depuis le dernier appel, pour le journal de panne. */
    fun takeDips(): Int = dips.also { dips = 0 }

    /**
     * Horloge monotone en millisecondes ; à appeler sous le verrou de lecture.
     * [drained] : le haut-parleur n'a vraiment plus rien à jouer ; null si l'appelant ne le sait pas.
     */
    fun ready(queuedBytes: Int, now: Long, drained: Boolean? = null): Boolean {
        if (queuedBytes <= 0) {
            if (drained != null) {
                if (drained && started) {
                    started = false; waitingSince = null; emptied = !complete
                }
                return false
            }
            if (emptySince == null) emptySince = now
            if (now - (emptySince ?: now) >= IDLE_RESET_MS) reset()
            return false
        }
        emptySince = null
        if (started) return true
        if (complete) { started = true; waitingSince = null; return true }
        if (waitingSince == null) waitingSince = now
        val targetBytes = if (smooth) SMOOTH_TARGET_BYTES + extra else TARGET_BYTES
        val maxWaitMs = if (smooth) SMOOTH_MAX_WAIT_MS + extra / 48 else MAX_WAIT_MS
        if (queuedBytes >= targetBytes || now - (waitingSince ?: now) >= maxWaitMs) {
            started = true
            waitingSince = null
            return true
        }
        return false
    }
    fun reset() { waitingSince = null; emptySince = null; started = false; complete = false; emptied = false; answerDips = 0 }
}

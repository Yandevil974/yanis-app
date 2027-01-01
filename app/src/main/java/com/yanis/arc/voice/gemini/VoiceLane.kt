package com.yanis.arc.voice.gemini

/**
 * Deux lignes, un seul haut-parleur : pendant une annonce de séance, la réponse de la conversation attend son tour, entière.
 * Sans cela, les deux voix se mélangeraient morceau par morceau. Pur : testable.
 */
class VoiceLane(private val play: (ByteArray) -> Unit, private val complete: () -> Unit) {
    private var holding = false
    private val held = ArrayList<ByteArray>()
    private var bytes = 0
    private var heldDone = false
    val busy: Boolean @Synchronized get() = holding

    @Synchronized fun begin() { holding = true }
    @Synchronized fun announce(chunk: ByteArray) { if (holding) play(chunk) }

    /** Vrai : gardé pour après l'annonce. Faux : à jouer tout de suite. */
    @Synchronized fun hold(chunk: ByteArray): Boolean {
        if (!holding) return false
        if (bytes + chunk.size <= MAX_BYTES) { held.add(chunk); bytes += chunk.size }
        return true
    }
    @Synchronized fun holdDone(): Boolean = holding.also { if (it) heldDone = true }
    /** La conversation a été interrompue : ce qui attendait ne sera pas dit, l'annonce continue. */
    @Synchronized fun holdCut(): Boolean = holding.also { if (it) { held.clear(); bytes = 0; heldDone = false } }

    @Synchronized fun end() {
        if (!holding) return
        holding = false
        complete()
        held.forEach(play)
        if (heldDone) complete()
        held.clear(); bytes = 0; heldDone = false
    }

    private companion object { const val MAX_BYTES = 24_000 * 2 * 15 } // quinze secondes
}

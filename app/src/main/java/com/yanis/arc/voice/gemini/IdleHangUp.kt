package com.yanis.arc.voice.gemini

/**
 * Raccroche tout seul quand plus personne ne parle à YANIS : l'écran vidéo revient et le micro se ferme.
 * Un bruit ou une discussion voisine ne prolonge pas la conversation indéfiniment. Pur : l'heure est fournie.
 */
class IdleHangUp {
    private var last = 0L
    private var ambient = 0L
    private var stay = false

    fun reset(now: Long) { last = now; ambient = 0L; stay = false }
    /** YANIS parle, travaille, attend un « oui », ou on lui a parlé. */
    fun active(now: Long) { last = now }
    /** Des mots entendus sans savoir s'ils sont pour lui : on ne coupe pas la parole, mais trois minutes au plus. */
    fun heard(now: Long) { ambient = now }
    /** « Ne raccroche pas » : une demi-heure sans parole pour cette conversation. */
    fun stayOpen(now: Long) { stay = true; last = now }

    fun due(now: Long, limitMs: Long): Boolean {
        val limit = if (stay) maxOf(limitMs, STAY_MS) else limitMs
        if (now - last < limit) return false
        val someoneTalking = ambient != 0L && now - ambient < TALK_MS
        return !someoneTalking || now - last >= maxOf(limit, AMBIENT_MAX_MS)
    }

    companion object {
        const val NORMAL_MS = 60_000L
        /** En voiture ou pendant une séance de sport, les pauses sont longues. */
        const val HANDS_BUSY_MS = 300_000L
        private const val STAY_MS = 1_800_000L
        private const val TALK_MS = 8_000L
        private const val AMBIENT_MAX_MS = 180_000L
    }
}

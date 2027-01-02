package com.yanis.arc.voice.gemini

/**
 * Une annonce de séance n'est faite que si YANIS l'a vraiment dite. Un bruit de salle peut la couper avant le premier mot,
 * ou au milieu : elle est alors redite, deux fois au plus. Pur : testable, l'heure est fournie.
 */
class SportDelivery {
    private var text: String? = null
    private var sentAt = 0L
    private var cutAt = 0L
    private var voice = false
    private var tries = 0
    private var wasCut = false

    @Synchronized fun sent(text: String, now: Long, again: Boolean = false) {
        this.text = text; sentAt = now; cutAt = 0L; voice = false; wasCut = false; tries = if (again) tries + 1 else 0
    }
    /** YANIS commence à parler. Après une coupure en pleine annonce, ce qu'il dit ensuite est une autre phrase. */
    @Synchronized fun voice() { if (text != null && !(cutAt != 0L && voice)) { voice = true; cutAt = 0L } }

    /** [leftMs] : ce qui restait à entendre. Presque tout était dit : c'est bon. */
    @Synchronized fun cut(leftMs: Long, now: Long) {
        if (text == null) return
        if (voice && cutAt == 0L && leftMs < 700L) text = null else if (cutAt == 0L) { cutAt = now; wasCut = true }
    }
    /** [spoken] : ce qu'il a dit. Après un bruit, il a pu répondre au bruit (« Oui, Monsieur ? ») au lieu de l'annonce. */
    @Synchronized fun ended(now: Long, spoken: String = "") {
        val t = text ?: return
        if (cutAt != 0L) return
        if (voice && (!wasCut || spoken.isBlank() || covers(t, spoken))) text = null else cutAt = now
    }
    /** L'annonce perdue, à redire ; une seule fois par perte. */
    @Synchronized fun lost(now: Long): String? {
        val t = text ?: return null
        val gone = if (cutAt != 0L) now - cutAt >= WAIT_MS else !voice && now - sentAt >= SILENT_MS
        if (!gone) return null
        text = null
        return t.takeIf { tries < MAX_TRIES }
    }
    val waiting: Boolean @Synchronized get() = text != null
    @Synchronized fun reset() { text = null; tries = 0 }

    companion object {
        private fun words(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").split(Regex("[^a-z0-9]+")).filter { it.length > 3 }.map { it.trimEnd('s') }.toSet()
        /** L'annonce est-elle dans ce qu'il a dit ? Le nom de l'exercice guidé, ou un mot du chrono. */
        fun covers(text: String, spoken: String): Boolean {
            val said = words(spoken)
            val name = Regex("\\d+ sur \\d+ : [^:]*: ([^,]+),|chrono reprend sur ([^,]+),").find(text)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }
            return if (name != null) words(name).let { it.isEmpty() || it.any { w -> w in said } }
            else listOf("second", "minute", "repo", "parti", "commence", "chauffement", "etirement", "serie", "seance", "alle", "part", "pret", "prep", "fini").any { w -> said.any { it.contains(w) } }
        }
        const val WAIT_MS = 1_200L
        const val SILENT_MS = 5_500L
        const val MAX_TRIES = 2
        const val AGAIN = " (Un bruit a couvert cette annonce : dis-la sans t'excuser ni parler du bruit.)"
    }
}

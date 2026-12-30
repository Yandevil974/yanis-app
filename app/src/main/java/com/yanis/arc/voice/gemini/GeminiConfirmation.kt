package com.yanis.arc.voice.gemini

import java.text.Normalizer

/**
 * Une action sensible attend un « oui » entendu par le téléphone, pas seulement par le modèle.
 * Le texte entendu vient de la transcription audio de l'utilisateur. Il ne compte qu'après la fin
 * du tour où YANIS a lu le récapitulatif : la demande d'origine ne peut pas valoir confirmation.
 * Aucun code Android ici.
 */
class GeminiConfirmation(
    private val now: () -> Long = { System.currentTimeMillis() },
    private val ttlMs: Long = 90_000L,
    private val echoGuardMs: Long = 500L
) {
    enum class Status { NONE, WAITING, CANCELLED, EXPIRED, CONFIRMED }
    data class Result(val status: Status, val message: String = "")

    private class Pending(val summary: String, val run: () -> String, val createdAt: Long, val clear: Boolean = false, val ttl: Long = 0L, val veto: Regex? = null)
    private fun expired(p: Pending) = now() - p.createdAt > maxOf(ttlMs, p.ttl)
    /** Les morceaux tels que reçus : un mot coupé en deux par la transcription reste lisible. */
    private val raw = StringBuilder()

    private var pending: Pending? = null
    private var armed = false
    private var armedAt = 0L
    private val heard = StringBuilder()

    /** Remplace toute action déjà en attente. */
    @Synchronized fun create(summary: String, clearYes: Boolean = false, ttl: Long = 0L, veto: Regex? = null, run: () -> String) {
        pending = Pending(summary, run, now(), clearYes, ttl, veto)
        armed = false
        heard.setLength(0); raw.setLength(0)
    }

    /** Une deuxième demande dans le même tour de parole s'ajoute à la première : un seul oui pour les deux. null : rien à compléter. */
    @Synchronized fun chain(summary: String, run: () -> String): String? {
        val p = pending ?: return null
        if (armed || expired(p)) return null
        val all = "${p.summary} ; puis $summary"
        pending = Pending(all, { listOf(p.run(), run()).joinToString(" ") }, now(), p.clear, p.ttl, p.veto)
        return all
    }

    /** Appelé à la fin du tour de YANIS : à partir de là, ce que dit l'utilisateur est une réponse. */
    @Synchronized fun arm() {
        if (pending != null && !armed) { armed = true; armedAt = now() }
    }

    @Synchronized fun hear(text: String) {
        // Les premiers instants après la voix de YANIS peuvent contenir son écho : ignorés.
        if (pending != null && armed && now() - armedAt >= echoGuardMs && text.isNotBlank()) { heard.append(' ').append(text); raw.append(text) }
    }

    @Synchronized fun summary(): String? = pending?.takeIf { !expired(it) }?.summary

    @Synchronized fun cancel(): Boolean {
        val had = pending != null
        clear()
        return had
    }

    fun confirm(): Result {
        val toRun: Pending = synchronized(this) {
            val p = pending ?: return Result(Status.NONE)
            if (expired(p)) { clear(); return Result(Status.EXPIRED) }
            val text = heard.toString()
            if (if (p.clear) isNo(softNo.replace(normalize(text), " ")) else isNo(text)) { clear(); return Result(Status.CANCELLED) }
            // « Oui, mais huit » est une correction : la voix rappelle l'outil avec la bonne valeur.
            if (p.clear && correction.containsMatchIn(normalize(text))) return Result(Status.WAITING)
            // « Oui, on reprend » n'accepte pas « tout est fait » : cette demande est abandonnée.
            if (p.veto?.containsMatchIn(normalize(text)) == true) { clear(); return Result(Status.CANCELLED) }
            if (if (p.clear) !(isClearYes(text) || isClearYes(raw.toString())) else !isYes(text)) return Result(Status.WAITING)
            clear()
            p
        }
        return Result(Status.CONFIRMED, toRun.run())
    }

    /**
     * Mode dégradé, seulement quand la transcription ne fonctionne pas du tout : le modèle n'agit qu'après une vraie
     * parole de l'utilisateur, donc son appel après la fin de sa phrase vaut réponse. Refusé tant que le récap n'est pas fini.
     */
    fun forceConfirm(minAfterArmMs: Long = 1_500L): Result {
        val toRun: Pending = synchronized(this) {
            val p = pending ?: return Result(Status.NONE)
            if (expired(p)) { clear(); return Result(Status.EXPIRED) }
            if (p.clear || !armed || now() - armedAt < minAfterArmMs) return Result(Status.WAITING)
            if (isNo(heard.toString())) { clear(); return Result(Status.CANCELLED) }
            clear()
            p
        }
        return Result(Status.CONFIRMED, toRun.run())
    }

    private fun clear() {
        pending = null
        armed = false
        heard.setLength(0); raw.setLength(0)
    }

    companion object {
        private val YES = setOf(
            "oui", "ouais", "ok", "okay", "d'accord", "daccord", "confirme", "confirmer", "confirmé",
            "envoie", "envoies", "envoyez", "vas-y", "vasy", "go", "parfait", "exact", "affirmatif"
        )
        private val YES_PHRASES = listOf(" bien sur ", " c'est bon ", " cest bon ", " tout a fait ")
        private val NO = setOf(
            "non", "annule", "annuler", "annulez", "stop", "attends", "attendez", "pas", "jamais",
            "surtout", "oublie", "laisse"
        )

        private fun normalize(text: String): String =
            Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
                .replace('’', '\'')

        private fun tokens(text: String): Set<String> =
            normalize(text).split(Regex("[^a-z'\\-]+")).filter { it.isNotEmpty() }.toSet()

        /** Une série de sport demande un vrai oui : « ok », « go » ou « parfait » se disent trop facilement dans une salle. */
        fun isClearYes(text: String): Boolean {
            // « Je valide ? » est la question de YANIS : revenue par l'enceinte, elle ne vaut pas un oui.
            // Les morceaux arrivent avec leurs espaces : sans les réunir, l'écho « Je » « valide » « ? » passait pour un accord.
            val t = echo.replace(normalize(text).replace(Regex("\\s+"), " "), " ")
            return tokens(t).any { it in CLEAR_YES } || t.contains("c'est bon")
        }
        private val echo = Regex("(je|tu|on|vous|nous) (le |la |l')?valid(e|es|ez|ons)? ?\\?|(tu|vous) valid(es|ez)|(c'est bon|d'accord|c'est exact|exact)( pour (toi|vous))?( monsieur)? ?\\?")
        /** « C'était pas facile », « pas de souci » : un « pas » qui ne refuse rien. */
        private val softNo = Regex("pas (tres |trop |si |mal |plus )?(mal|facile|dur|dure|evident|simple|lourd|leger|difficile|(de |d')?(souci|soucis|probleme|problemes|inquietude))")
        private val correction = Regex("\\b(mais|plutot|sauf|corrige|au lieu)\\b")
        private val CLEAR_YES = setOf("oui", "ouais", "ouai", "ouaip", "ouep", "exact", "confirme", "valide", "valides", "valider", "d'accord")

        fun isNo(text: String): Boolean = tokens(text).any { it in NO }

        fun isYes(text: String): Boolean {
            val t = tokens(text)
            if (t.any { it in YES.map { w -> normalize(w) } }) return true
            val padded = " " + normalize(text).replace(Regex("[^a-z' ]"), " ").replace(Regex("\\s+"), " ") + " "
            return YES_PHRASES.any { padded.contains(it) }
        }
    }
}

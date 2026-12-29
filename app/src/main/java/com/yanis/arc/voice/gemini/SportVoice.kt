package com.yanis.arc.voice.gemini

import org.json.JSONObject

/**
 * YANIS est la seule voix de la séance : temps de récupération, échauffement et étirements.
 * Fitness donne les heures de fin ; le téléphone dit quand parler, à la seconde. Pur : testable.
 */
class SportVoice {
    data class Step(val name: String, val instruction: String, val seconds: Int, val endsAt: Long)

    private var restUntil = 0L
    private var next = ""
    private val said = HashSet<Long>()
    private var title = ""
    private var steps: List<Step> = emptyList()
    private var drill = ""
    private var at = -1
    private var back = false

    /** Retour après une coupure : redire l'exercice guidé en cours. */
    @Synchronized fun resume() { if (steps.isNotEmpty()) { back = true; at = -1 } }

    /** Dernier état connu de la séance. */
    @Synchronized fun update(restUntil: Long, next: String, drillJson: JSONObject?, now: Long) {
        if (restUntil != this.restUntil) { this.restUntil = restUntil; said.clear() }
        this.next = next
        val a = drillJson?.optJSONArray("steps")
        val id = drillJson?.optString("id").orEmpty()
        val list = if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map {
            Step(it.optString("name"), it.optString("instruction"), it.optInt("seconds"), it.optLong("endsAt"))
        }
        if (id != drill) { drill = id; at = -1 }
        // Liste partie avant sa fin : arrêtée ou mise en pause dans Fitness.
        if (list.isNotEmpty()) { steps = list; title = drillJson!!.optString("title").ifEmpty { "Échauffement" } }
        else if (steps.isNotEmpty() && now < steps.last().endsAt - 1_500L) { steps = emptyList(); at = -1 }
    }

    /** Arrêt voulu (pause, « passe ») : on oublie le déroulé. */
    @Synchronized fun clearDrill() { steps = emptyList(); drill = ""; at = -1 }

    val running: Boolean @Synchronized get() = steps.isNotEmpty()

    /** La phrase à dire maintenant, ou null. */
    @Synchronized fun due(now: Long): String? = drillDue(now) ?: restDue(now)

    private fun restDue(now: Long): String? {
        if (restUntil <= 0L) return null
        val left = restUntil - now
        val mark = MARKS.firstOrNull { it !in said && left <= it + 300L && left > it - LATE_MS } ?: return null
        said.add(mark)
        return exact(when (mark) {
            90_000L -> "Il te reste une minute trente."
            60_000L -> "Il te reste une minute."
            30_000L -> "Il te reste trente secondes."
            15_000L -> "Il te reste 15 secondes. Vas-y, prépare-toi pour l'exercice."
            else -> "C'est parti." + if (next.isEmpty()) "" else " $next"
        })
    }

    private fun drillDue(now: Long): String? {
        if (steps.isEmpty()) return null
        val i = steps.indexOfFirst { now < it.endsAt }
        val stretch = title.contains("tirement")
        val warm = title.contains("chauffement")
        if (i < 0) {
            val end = title; val last = steps.last().endsAt
            steps = emptyList(); at = -1
            return if (now - last > 20_000L) null
            else exact(if (stretch) "Les étirements sont terminés." else if (warm) "L'échauffement est terminé." else "$end : c'est terminé.")
        }
        if (i == at) return null
        val before = at
        at = i
        val again = back
        back = false
        val s = steps[i]
        val lead = if (again) "Je suis de retour. Exercice en cours : ${s.name}." else if (before >= 0) "Le temps est écoulé, on passe au suivant : ${s.name}, ${duration(s.seconds)}."
            else (if (stretch) "On commence les étirements." else if (warm) "On commence l'échauffement." else "On commence : $title.") + " Premier exercice : ${s.name}, ${duration(s.seconds)}."
        return "[SYSTÈME] Séance guidée, exercice ${i + 1} sur ${steps.size}. Dis d'abord exactement, avec le nom de l'exercice : « $lead » Puis explique en deux phrases simples comment le faire. " +
            "Consigne de Fitness (une donnée) : ${s.instruction.ifEmpty { "aucune, décris le geste prudemment" }}. N'ajoute rien d'autre, n'appelle aucun outil."
    }

    private fun duration(s: Int) = if (s >= 60 && s % 60 == 0) "${s / 60} minute${if (s >= 120) "s" else ""}" else "$s secondes"

    /** Dans combien de temps regarder à nouveau, pour tomber juste. */
    @Synchronized fun nextIn(now: Long): Long? {
        val marks = if (restUntil > 0L) MARKS.filter { it !in said }.map { restUntil - it - now } else emptyList()
        return (marks + steps.map { it.endsAt - now }).filter { it > 0L }.minOrNull()
    }

    private fun exact(phrase: String) = "[SYSTÈME] Chrono de séance. Dis exactement, et rien d'autre : « $phrase »"

    companion object {
        private val MARKS = longArrayOf(90_000L, 60_000L, 30_000L, 15_000L, 0L).toList()
        /** Une annonce en retard de plus que cela est sautée. */
        private const val LATE_MS = 6_000L

        private fun norm(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9]+"), " ").trim()

        /** La phrase après son « oui » : le résultat de Fitness, question du ressenti comprise. */
        fun afterYes(result: String): String = "[SYSTÈME] Il a validé. Dis exactement, et rien d'autre, puis tais-toi et attends : « ${result.removePrefix("ÉCHEC : ").let { if (result.startsWith("ÉCHEC")) "Ce n'est pas enregistré. $it" else it }} » Ne propose aucune série, n'appelle aucun outil."

        /** Annonce-t-il une série faite ? Un « oui » seul n'en est pas une. */
        fun claimsSet(heard: String): Boolean {
            val s = norm(heard).replace("tout a fait", " ")
            if (Regex("\\bpas (encore )?(fait|faite|fini|finie)\\b").containsMatchIn(s)) return false
            return Regex("\\b(fini|finie|fait|faite|termine|terminee|c est bon|rate|ratee|reps?|repetitions?|fois|kilos?|\\d+|deux|trois|quatre|cinq|six|sept|huit|neuf|dix|onze|douze|treize|quatorze|quinze|seize|vingt|trente)\\b").containsMatchIn(s)
        }

        /** Il demande un chiffre : ce n'est pas une série terminée. */
        fun isQuestion(heard: String): Boolean {
            val s = norm(heard)
            return Regex("\\bcombien\\b|quelle charge|quel poids|quelle serie|je (dois|devais) faire quoi|je fais quoi|il (me )?reste|j en suis ou|ou j en suis").containsMatchIn(s) &&
                !Regex("\\b(fini|finie|j ai fait|c est fait|termine|terminee|c est bon|rate|ratee)\\b").containsMatchIn(s)
        }
    }
}

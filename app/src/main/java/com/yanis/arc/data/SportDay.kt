package com.yanis.arc.data

import java.time.LocalDate

/**
 * La séance du jour : Fitness fait foi, et YANIS ne demande jamais ce qu'il peut y lire.
 * Pur Kotlin : testable.
 */
object SportDay {
    private val ABOUT = Regex("\\b(sport|seances?|muscu|musculation|entrainement|salle|fitness)\\b")
    private val DONE = Regex("\\b(fait|faite|faits|faites|fini|finie|finis|finies|terminee?s?|validee?s?|boucle|bouclee)\\b")
    private val NOT_YET = Regex("\\b(pas|jamais|aucune?|non|vais|vas|faudra|dois|devrais|demain|plus tard|tout a l heure je|a faire|reste)\\b")

    /** Ses mots disent-ils que la séance est faite ? La dernière phrase qui en parle l'emporte ; un « oui » seul ne suffit pas. */
    fun saysDone(words: String): Boolean {
        val parts = Plan2027.plain(words).replace(Regex("['’-]"), " ").split(Regex("[.!?;,]| mais ")).filter { it.isNotBlank() }
        val about = parts.filter { ABOUT.containsMatchIn(it) && (DONE.containsMatchIn(it) || NOT_YET.containsMatchIn(it)) }
        val last = about.lastOrNull() ?: parts.lastOrNull { DONE.containsMatchIn(it) || NOT_YET.containsMatchIn(it) } ?: return false
        return DONE.containsMatchIn(last) && !NOT_YET.containsMatchIn(last)
    }

    private fun names(rows: List<Plan2027.Fit>) = rows.joinToString(", ") { "« ${it.name} »" }

    /** Ce qu'il faut savoir de la séance d'aujourd'hui. [fresh] : Fitness vient d'être relue. null : pas de Fitness. */
    fun line(s: Plan2027.State, today: LocalDate, fresh: Boolean): String? {
        if (s.fit.isEmpty() && s.fitGoal.isEmpty()) return null
        val rows = s.fit.filter { it.date == today.toString() }
        val done = rows.filter { it.status == "completed" }
        val partial = rows.filter { it.status == "partial" }
        val left = rows.filter { it.status == "planned" }
        val facts = listOfNotNull(
            done.takeIf { it.isNotEmpty() }?.let { "Fitness : ${names(it)} validée aujourd'hui. Dis-le comme un fait, ne demande jamais s'il l'a faite ou validée." },
            partial.takeIf { it.isNotEmpty() }?.let { "Fitness : ${names(it)} enregistrée en partie aujourd'hui. Ne demande pas s'il l'a validée." }
        )
        if (!fresh) return (facts + "Fitness n'a pas répondu à l'instant : si tu parles de la séance, dis que tu n'as pas pu la relire, ne suppose rien.").joinToString(" ")
        val rest = when {
            left.isNotEmpty() -> "Fitness : ${names(left)} prévue aujourd'hui, pas validée. Ne demande pas s'il l'a validée. S'il dit qu'elle est faite, appelle aussitôt plan_2027 action log avec sport oui : elle est validée dans Fitness, sans autre question."
            rows.isEmpty() -> "Fitness : aucune séance prévue aujourd'hui, ne demande rien sur le sport."
            else -> null
        }
        return (facts + listOfNotNull(rest)).joinToString(" ")
    }
}

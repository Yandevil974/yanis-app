package com.yanis.arc.briefing

import com.yanis.arc.control.SportSummary
import com.yanis.arc.data.Ledger
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Bilan du soir (chaque jour) et bilan de la semaine (le dimanche, ajouté au bilan du soir).
 * Texte pur construit à partir de données du téléphone : rien n'est inventé, une donnée absente est dite absente.
 */
object Evening {
    const val MINUTES = 21 * 60

    data class Input(
        val today: LocalDate,
        val sport: SportSummary?,
        val tomorrowEvents: List<String>,
        val tomorrowReminders: List<String>,
        val ledger: Ledger.State,
        val tomorrowKcal: Int? = null,
        val trip: String? = null
    )

    private fun n(count: Int, one: String, many: String) = "$count ${if (count > 1) many else one}"

    /** Instantané du jour pour la semaine ; null si le résumé du sport n'est pas celui d'aujourd'hui. */
    fun snapshot(sport: SportSummary?, today: LocalDate): Ledger.Day? {
        val s = sport?.takeIf { it.ready && !it.isStale(today.toString()) } ?: return null
        val planned = s.today.count { it.status != "superseded" }
        val done = s.today.count { it.status == "completed" || it.status == "partial" }
        return Ledger.Day(today.toString(), planned, done, s.nutritionToday)
    }

    fun sportLine(sport: SportSummary?, today: LocalDate): String {
        val s = sport
        if (s == null || !s.ready) return "Sport : l'appli de sport ne m'a encore rien transmis."
        if (s.isStale(today.toString())) return "Sport : je n'ai pas le résumé d'aujourd'hui, ouvrez l'appli de sport pour le mettre à jour."
        val done = s.today.filter { it.status == "completed" || it.status == "partial" }
        val missed = s.today.filter { it.status == "missed" }
        val planned = s.plannedToday
        return when {
            done.isNotEmpty() -> "Sport : " + done.joinToString(", ") { it.name } + " fait" + (if (planned.isNotEmpty()) ", il reste " + planned.joinToString(", ") { it.name } else "") + "."
            planned.isNotEmpty() -> "Sport : " + planned.joinToString(", ") { it.name } + " n'a pas été fait aujourd'hui."
            missed.isNotEmpty() -> "Sport : " + missed.joinToString(", ") { it.name } + " manqué aujourd'hui."
            else -> "Sport : pas de séance prévue aujourd'hui."
        }
    }

    fun build(i: Input): String {
        val parts = ArrayList<String>()
        i.trip?.let { parts.add(it) }
        parts.add(sportLine(i.sport, i.today))
        val led = i.ledger
        if (led.open.isNotEmpty()) {
            parts.add("Messages qui attendent peut-être votre réponse : " + led.open.takeLast(4).joinToString(", ") { "${it.who} sur ${it.app}" } + ".")
        }
        val mine = led.promises.filter { it.mine }
        val theirs = led.promises.filterNot { it.mine }
        if (mine.isNotEmpty()) parts.add("Vous avez promis : " + mine.takeLast(3).joinToString(" ; ") { "à ${it.who}, ${it.text}" } + ".")
        if (theirs.isNotEmpty()) parts.add("On vous a promis : " + theirs.takeLast(3).joinToString(" ; ") { "${it.who}, ${it.text}" } + ".")
        if (i.tomorrowEvents.isNotEmpty()) parts.add("Demain à l'agenda : " + i.tomorrowEvents.take(4).joinToString(", ") + ".")
        else parts.add("Rien à l'agenda demain.")
        if (i.tomorrowReminders.isNotEmpty()) parts.add("Rappels de demain : " + i.tomorrowReminders.take(4).joinToString(", ") + ".")
        i.tomorrowKcal?.let { parts.add("La fiche de repas de demain fait $it calories.") }
        var text = parts.joinToString(" ")
        if (i.today.dayOfWeek == DayOfWeek.SUNDAY) week(led, i.today)?.let { text = "$it $text" }
        return text.take(1200)
    }

    /** Bilan de la semaine à partir des instantanés pris par YANIS (7 derniers jours). Null sans donnée. */
    fun week(led: Ledger.State, today: LocalDate): String? {
        val from = today.minusDays(6).toString()
        val days = led.days.filter { it.date >= from && it.date <= today.toString() }
        if (days.isEmpty()) return null
        val planned = days.sumOf { it.planned }
        val done = days.sumOf { it.done }
        val meals = days.count { it.meals }
        val parts = ArrayList<String>()
        parts.add("Votre semaine. Séances : $done faite${if (done > 1) "s" else ""} sur $planned prévue${if (planned > 1) "s" else ""}.")
        parts.add("Repas notés dans l'appli de sport : ${n(meals, "jour", "jours")} sur ${days.size}.")
        if (led.promisesMade > 0) parts.add("Promesses : ${led.promisesKept} tenue${if (led.promisesKept > 1) "s" else ""} sur ${led.promisesMade}.")
        if (days.size < 7) parts.add("Je n'ai que ${n(days.size, "jour", "jours")} de suivi, cette semaine est partielle.")
        return parts.joinToString(" ")
    }
}

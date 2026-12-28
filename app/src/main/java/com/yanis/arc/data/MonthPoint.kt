package com.yanis.arc.data

import java.time.DayOfWeek
import java.time.LocalDate

/** Le point du mois sur son objectif sportif : le premier dimanche, avec le bilan. Aucun code Android ici. */
object MonthPoint {
    fun due(date: LocalDate): Boolean = date.dayOfWeek == DayOfWeek.SUNDAY && date.dayOfMonth <= 7

    /** Évolution des 1RM depuis le relevé d'un mois précédent. Rien n'est inventé quand il manque une valeur. */
    fun compare(before: Map<String, Double>, now: Map<String, Double>): String {
        val lines = now.mapNotNull { (lift, kg) -> before[lift]?.let { old ->
            val d = Math.round((kg - old) * 10) / 10.0
            "$lift : " + if (d == 0.0) "stable" else (if (d > 0) "+" else "") + d.toString().removeSuffix(".0").replace('.', ',') + " kg"
        } }
        return if (lines.isEmpty()) "Pas encore de relevé d'un mois précédent à comparer." else "Depuis le relevé précédent : ${lines.joinToString(", ")}."
    }
}

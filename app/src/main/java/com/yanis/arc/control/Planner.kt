package com.yanis.arc.control

import java.util.Locale
import kotlin.math.roundToInt

/** Calculs purs de l'agenda : créneaux libres et heure de départ. Testables sans téléphone. */
object Planner {
    /** Rendez-vous d'une journée, en minutes depuis minuit (début et fin dans la journée). */
    data class Ev(val title: String, val startMin: Int, val endMin: Int, val location: String = "")

    const val DAY_START = 6 * 60
    const val DAY_END = 21 * 60 + 30

    /** Créneaux libres d'au moins [minLen] minutes entre 6 h et 21 h 30. */
    fun freeWindows(events: List<Ev>, minLen: Int = 60, from: Int = DAY_START, to: Int = DAY_END): List<Pair<Int, Int>> {
        val busy = events.map { it.startMin.coerceIn(from, to) to it.endMin.coerceIn(from, to) }
            .filter { it.second > it.first }.sortedBy { it.first }
        val out = ArrayList<Pair<Int, Int>>()
        var cursor = from
        for ((s, e) in busy) {
            if (s - cursor >= minLen) out.add(cursor to s)
            if (e > cursor) cursor = e
        }
        if (to - cursor >= minLen) out.add(cursor to to)
        return out
    }

    fun hhmm(min: Int): String = String.format(Locale.FRANCE, "%02d h %02d", min / 60, min % 60).replace(" 00", "")

    fun spokenDay(label: String, events: List<Ev>): String {
        val ev = if (events.isEmpty()) "Rien à l'agenda." else
            "À l'agenda : " + events.sortedBy { it.startMin }.joinToString(", ") { "${it.title} de ${hhmm(it.startMin)} à ${hhmm(it.endMin)}" } + "."
        val free = freeWindows(events)
        val fr = if (free.isEmpty()) "Aucun créneau libre d'une heure." else
            "Créneaux libres d'au moins une heure : " + free.joinToString(", ") { "de ${hhmm(it.first)} à ${hhmm(it.second)}" } + "."
        return "$label. $ev $fr"
    }

    /** Durée de trajet estimée, en minutes : à vol d'oiseau ×1,4, 35 km/h de moyenne, 8 minutes de marge. Sans trafic réel. */
    fun travelMinutes(distanceKm: Double): Int = (distanceKm * 1.4 / 35.0 * 60.0).roundToInt() + 8

    /** Heure de départ (minutes depuis minuit) pour arriver [margin] minutes avant. */
    fun leaveAt(eventStartMin: Int, travelMin: Int, margin: Int = 10): Int = eventStartMin - travelMin - margin
}

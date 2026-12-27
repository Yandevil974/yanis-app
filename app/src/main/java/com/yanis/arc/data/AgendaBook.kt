package com.yanis.arc.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters
import org.json.JSONArray

/** Les rendez-vous lus sur son cahier, et le point agenda du jeudi. Aucun code Android ici. */
object AgendaBook {
    /** Le premier point du jeudi : après ses congés. */
    val FIRST_THURSDAY: LocalDate = LocalDate.of(2027, 1, 14)
    const val DEFAULT_MINUTES = 9 * 60

    data class Rdv(val date: LocalDate, val start: Int, val duration: Int, val title: String, val place: String = "") {
        val spoken: String get() = Plan2027.DAYS[date.dayOfWeek.value - 1] + " ${date.dayOfMonth}/${date.monthValue} à ${Plan2027.clock(start)}, $title" +
            if (place.isEmpty()) "" else " ($place)"
    }

    /** [rdv] : ceux qui sont complets ; [rejected] : lignes sans date, heure ou nom lisibles. */
    data class Parsed(val rdv: List<Rdv>, val rejected: Int)

    /** [{"date":"2027-01-14","time":"14h30","title":"…","duration":60,"place":"…"}]. Rien n'est deviné. */
    fun parse(json: String, today: LocalDate): Parsed {
        val a = runCatching { JSONArray(json) }.getOrNull() ?: return Parsed(emptyList(), 0)
        var rejected = 0
        val out = (0 until minOf(a.length(), 30)).mapNotNull { i ->
            val o = a.optJSONObject(i)
            val date = o?.let { runCatching { LocalDate.parse(it.optString("date").trim()) }.getOrNull() }
            val time = o?.optString("time")?.trim().orEmpty()
            // « matin » ou « soir » ne sont pas une heure écrite : on demande.
            val start = if (time.any { it.isDigit() }) Plan2027.minutes(time) else null
            val title = o?.optString("title")?.trim()?.take(80).orEmpty()
            if (o == null || date == null || start == null || title.isEmpty() || date.isBefore(today) || date.isAfter(today.plusYears(1))) {
                rejected++; null
            } else Rdv(date, start, o.optInt("duration", 60).coerceIn(15, 12 * 60), title, o.optString("place").trim().take(80))
        }.distinct()
        return Parsed(out, rejected + maxOf(0, a.length() - 30))
    }

    /** Prochain jeudi à [minutes], jamais avant [FIRST_THURSDAY]. */
    fun nextThursday(now: ZonedDateTime, minutes: Int): ZonedDateTime {
        val m = minutes.coerceIn(0, 24 * 60 - 1)
        fun at(d: LocalDate) = d.atTime(m / 60, m % 60).atZone(now.zone)
        val from = maxOf(now.toLocalDate(), FIRST_THURSDAY)
        val day = from.with(TemporalAdjusters.nextOrSame(DayOfWeek.THURSDAY))
        return if (at(day).isAfter(now)) at(day) else at(day.plusWeeks(1))
    }
}

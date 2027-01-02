package com.yanis.arc.briefing

import android.content.Context
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Séance reportée à la voix (« reporte ma séance à demain 10 h 30 »). Gardée par YANIS, avec ses propres rappels :
 * quinze minutes avant, puis à l'heure. L'appli de sport garde son calendrier : YANIS ne prétend pas l'avoir changé.
 */
object SportMove {
    data class Move(val at: Long, val name: String) {
        fun day(zone: ZoneId): LocalDate = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
        fun hour(zone: ZoneId): String = Instant.ofEpochMilli(at).atZone(zone).let { "%02d:%02d".format(it.hour, it.minute) }
        /** « 10 h 30 », pour la voix. */
        fun spokenHour(zone: ZoneId): String = Instant.ofEpochMilli(at).atZone(zone).let { "${it.hour} heures" + if (it.minute > 0) " ${it.minute}" else "" }
    }

    const val LEAD_MS = 15 * 60_000L

    /** Heures de sonnerie encore à venir : avertissement (null s'il est trop tard) et heure exacte. */
    fun alarms(at: Long, now: Long): Pair<Long?, Long?> = (at - LEAD_MS).takeIf { it > now + 60_000L } to at.takeIf { it > now }

    /** Un report ne sert plus dès le lendemain de sa date. */
    fun current(m: Move?, now: Long, zone: ZoneId): Move? = m?.takeIf { it.day(zone) >= Instant.ofEpochMilli(now).atZone(zone).toLocalDate() }

    fun phrase(m: Move, soon: Boolean, zone: ZoneId): String =
        if (soon) "${m.name}, reportée à ${m.spokenHour(zone)} : c'est dans un quart d'heure." else "${m.name}, reportée à ${m.spokenHour(zone)} : c'est l'heure. Je la lance ?"

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("yanis_sport_report", Context.MODE_PRIVATE)
    fun get(ctx: Context, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Move? = prefs(ctx).let { p ->
        if (!p.contains("at")) null else current(Move(p.getLong("at", 0L), p.getString("name", null).orEmpty().ifBlank { "Votre séance de sport" }), now, zone)
    }
    /** commit : le rappel et l'écran relisent aussitôt. */
    fun set(ctx: Context, m: Move): Boolean = prefs(ctx).edit().putLong("at", m.at).putString("name", m.name.trim().take(80)).commit()
    fun clear(ctx: Context) { prefs(ctx).edit().clear().commit() }
}

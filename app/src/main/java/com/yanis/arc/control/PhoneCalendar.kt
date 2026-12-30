package com.yanis.arc.control

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.yanis.arc.data.AgendaBook
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** L'agenda du téléphone : lire les jours qui viennent, et ajouter les rendez-vous qu'il a validés. */
object PhoneCalendar {
    private fun granted(ctx: Context, p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
    fun canRead(ctx: Context) = granted(ctx, Manifest.permission.READ_CALENDAR)
    fun canWrite(ctx: Context) = canRead(ctx) && granted(ctx, Manifest.permission.WRITE_CALENDAR)

    /** L'agenda principal où l'on peut écrire : identifiant et nom. */
    fun target(ctx: Context): Pair<Long, String>? = runCatching {
        ctx.contentResolver.query(CalendarContract.Calendars.CONTENT_URI,
            arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME),
            "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ${CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR} AND ${CalendarContract.Calendars.VISIBLE} = 1",
            null, "${CalendarContract.Calendars.IS_PRIMARY} DESC, ${CalendarContract.Calendars._ID} ASC")?.use { c ->
            if (c.moveToFirst()) c.getLong(0) to (c.getString(1) ?: "agenda") else null
        }
    }.getOrNull()

    /** Rendez-vous de [from] pendant [days] jours, répétitions comprises. */
    fun upcoming(ctx: Context, from: LocalDate, days: Int): List<AgendaBook.Rdv> {
        if (!canRead(ctx)) return emptyList()
        val zone = ZoneId.systemDefault()
        val out = ArrayList<AgendaBook.Rdv>()
        runCatching {
            CalendarContract.Instances.query(ctx.contentResolver,
                arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
                    CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.EVENT_LOCATION),
                from.atStartOfDay(zone).toInstant().toEpochMilli(), from.plusDays(days.toLong()).atStartOfDay(zone).toInstant().toEpochMilli())?.use { c ->
                while (c.moveToNext() && out.size < 60) {
                    if (c.getInt(3) == 1) continue
                    val s = Instant.ofEpochMilli(c.getLong(1)).atZone(zone)
                    out.add(AgendaBook.Rdv(s.toLocalDate(), s.hour * 60 + s.minute, ((c.getLong(2) - c.getLong(1)) / 60_000L).toInt(),
                        (c.getString(0) ?: "Rendez-vous").take(80), (c.getString(4) ?: "").take(80)))
                }
            }
        }
        return out.sortedWith(compareBy({ it.date }, { it.start }))
    }

    /** Ce qui dure toute la journée : voyage, congés, anniversaire. Android donne ces dates à minuit UTC, fin non comprise. */
    fun allDay(ctx: Context, from: LocalDate, days: Int): List<com.yanis.arc.data.Situation.AllDay> {
        if (!canRead(ctx)) return emptyList()
        val out = ArrayList<com.yanis.arc.data.Situation.AllDay>()
        val utc = java.time.ZoneOffset.UTC
        runCatching {
            CalendarContract.Instances.query(ctx.contentResolver,
                arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY),
                from.atStartOfDay(utc).toInstant().toEpochMilli(), from.plusDays(days.toLong()).atStartOfDay(utc).toInstant().toEpochMilli() - 1)?.use { c ->
                while (c.moveToNext() && out.size < 30) {
                    if (c.getInt(3) != 1) continue
                    val a = Instant.ofEpochMilli(c.getLong(1)).atZone(utc).toLocalDate()
                    val b = Instant.ofEpochMilli(c.getLong(2) - 1).atZone(utc).toLocalDate()
                    out.add(com.yanis.arc.data.Situation.AllDay(a, maxOf(a, b), (c.getString(0) ?: "Journée entière").take(80)))
                }
            }
        }
        return out.filter { it.to >= from }.distinct()
    }

    /** Ajoute ce qui n'y est pas déjà. Rend (ajoutés, déjà présents) ; le reste a échoué. */
    fun add(ctx: Context, calendar: Long, list: List<AgendaBook.Rdv>): Pair<Int, Int> {
        val zone = ZoneId.systemDefault()
        var added = 0
        var known = 0
        for (r in list) {
            if (upcoming(ctx, r.date, 1).any { it.date == r.date && it.start == r.start && it.title.equals(r.title, ignoreCase = true) }) { known++; continue }
            val start = r.date.atTime(r.start / 60, r.start % 60).atZone(zone).toInstant().toEpochMilli()
            val values = ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, calendar)
                put(CalendarContract.Events.TITLE, r.title)
                put(CalendarContract.Events.EVENT_LOCATION, r.place)
                put(CalendarContract.Events.DTSTART, start)
                put(CalendarContract.Events.DTEND, start + r.duration * 60_000L)
                put(CalendarContract.Events.EVENT_TIMEZONE, zone.id)
            }
            if (runCatching { ctx.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values) }.getOrNull() != null) added++
        }
        return added to known
    }
}

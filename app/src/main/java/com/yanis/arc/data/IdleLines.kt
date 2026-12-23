package com.yanis.arc.data

import android.content.Context
import com.yanis.arc.control.SportBridge
import com.yanis.arc.control.SportSummary
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Les trois lignes de l'écran d'entrée, sous le cockpit : prochain rendez-vous, séance du jour, atelier.
 * Une ligne sans information n'existe pas. Avec le code activé, cet écran se voit avant le code : les détails sont masqués.
 */
object IdleLines {
    enum class Kind { AGENDA, SPORT, ATELIER }
    data class Line(val kind: Kind, val label: String, val text: String)
    data class Event(val title: String, val startMs: Long)

    fun build(events: List<Event>, sport: SportSummary?, project: Atelier.Project?, hide: Boolean, now: Long, zone: ZoneId): List<Line> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return listOfNotNull(agenda(events, hide, now, today, zone), workout(sport, hide, today), workshop(project))
    }

    private fun agenda(events: List<Event>, hide: Boolean, now: Long, today: LocalDate, zone: ZoneId): Line? {
        val next = events.filter { it.startMs >= now }.minByOrNull { it.startMs } ?: return null
        val at = Instant.ofEpochMilli(next.startMs).atZone(zone)
        val day = when (at.toLocalDate()) { today -> ""; today.plusDays(1) -> "Demain "; else -> return null }
        val hour = "%02d:%02d".format(at.hour, at.minute)
        return Line(Kind.AGENDA, "Prochain rendez-vous", day + hour + if (hide) "" else " · " + next.title.trim().ifEmpty { "Rendez-vous" })
    }

    private fun workout(s: SportSummary?, hide: Boolean, today: LocalDate): Line? {
        if (s == null || !s.ready || s.isStale(today.toString())) return null
        val planned = s.plannedToday
        val done = s.today.filter { it.status == "completed" || it.status == "partial" }
        val (name, state) = when {
            s.workoutActive -> s.workoutName to "en cours"
            planned.isNotEmpty() -> planned.first().name + (if (planned.size > 1) " +${planned.size - 1}" else "") to "à faire"
            done.isNotEmpty() -> done.last().name to "faite"
            else -> return null
        }
        return Line(Kind.SPORT, "Séance du jour", if (hide || name.isBlank()) state.replaceFirstChar { it.uppercase() } else "$name · $state")
    }

    private fun workshop(p: Atelier.Project?): Line? =
        if (p == null || p.step == Atelier.Step.DONE) null
        else Line(Kind.ATELIER, "Atelier", p.app.removePrefix("Yanis ") + " · " + Atelier.label(p).replaceFirstChar { it.lowercase() })

    /** Rendez-vous à venir d'ici demain soir ; vide sans l'autorisation Calendrier. Bloquant. */
    private fun events(ctx: Context, now: Long, zone: ZoneId): List<Event> {
        if (androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.READ_CALENDAR) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED) return emptyList()
        val end = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
        return runCatching {
            val out = ArrayList<Event>()
            android.provider.CalendarContract.Instances.query(ctx.contentResolver,
                arrayOf(android.provider.CalendarContract.Instances.TITLE, android.provider.CalendarContract.Instances.BEGIN,
                    android.provider.CalendarContract.Instances.ALL_DAY), now, end)?.use { c ->
                while (c.moveToNext()) if (c.getInt(2) != 1 && c.getLong(1) >= now) out.add(Event((c.getString(0) ?: "").take(60), c.getLong(1)))
            }
            out
        }.getOrDefault(emptyList())
    }

    @Volatile private var sport: SportSummary? = null

    /** Bloquant, hors du fil principal. [askSport] : redemande aussi le résumé à l'appli de sport. */
    fun load(ctx: Context, askSport: Boolean): List<Line> {
        val app = ctx.applicationContext
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        if (askSport) sport = (SportBridge.fetch(app) as? SportBridge.Fetch.Ok)?.summary
        val hide = PinLockStore.isEnabled(app) && PinLockStore.lockReactor(app)
        return build(events(app, now, zone), sport, Atelier.current(app), hide, now, zone)
    }
}

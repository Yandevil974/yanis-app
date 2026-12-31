package com.yanis.arc.data

import android.content.Context
import com.yanis.arc.control.PhoneCalendar
import java.time.LocalDate

/**
 * Le point de situation commun : Fitness, agenda, Mon 2027, promesses et voyages mis côte à côte, avec leurs sources.
 * Une source illisible est dite, jamais remplacée. [text] est pur : testable.
 */
object Situation {
    data class AllDay(val from: LocalDate, val to: LocalDate, val title: String)
    /** [rdv] null : agenda pas autorisé. [fitness] : lu à l'instant, gardé en mémoire, ou absent. */
    data class Facts(val rdv: List<AgendaBook.Rdv>?, val allDay: List<AllDay>, val plan: Plan2027.State, val promises: List<Ledger.Promise>, val fitness: Fresh)
    enum class Fresh { NOW, KEPT, ABSENT }

    const val FIT = "séance Fitness"
    const val PLAN = "Mon 2027"
    data class Overlap(val date: LocalDate, val first: Slot, val second: Slot)
    data class Slot(val date: LocalDate, val start: Int, val minutes: Int, val title: String, val source: String)
    private val TRIP = Regex("\\b(voyages?|sejour|vacances|conges?|deplacement|hotel|vol|avion|train|tgv|aeroport|week-?end)\\b")
    fun isTrip(title: String) = TRIP.containsMatchIn(Plan2027.plain(title))

    private fun day(d: LocalDate) = "${Plan2027.DAYS[d.dayOfWeek.value - 1]} ${d.dayOfMonth}/${d.monthValue}"

    private fun slots(f: Facts, span: List<LocalDate>): List<Slot> = span.flatMap { d ->
        f.rdv.orEmpty().filter { it.date == d }.map { Slot(d, it.start, it.duration, it.title, "agenda") } +
            f.plan.fitOn(d).filter { it.status == "planned" }.map { Slot(d, Plan2027.minutes(it.time) ?: 1_080, it.minutes, it.name, FIT) } +
            f.plan.blocksOn(d).filter { Plan2027.key(it.time, it.title) !in f.plan.log(d).done }.map { Slot(d, Plan2027.minutes(it.time) ?: 0, it.minutes, it.title, PLAN) }
    }.sortedWith(compareBy({ it.date }, { it.start }))

    private fun clashes(coming: List<Slot>): List<Overlap> {
        val out = ArrayList<Overlap>()
        for (i in coming.indices) for (j in i + 1 until coming.size) {
            val a = coming[i]; val b = coming[j]
            if (a.date == b.date && a.source != b.source && b.start < a.start + a.minutes) out += Overlap(a.date, a, b)
        }
        return out
    }

    /** Ce qui se chevauche et n'est pas encore passé. */
    fun overlaps(f: Facts, today: LocalDate, nowMinutes: Int, days: Int): List<Overlap> =
        clashes(slots(f, (0L until days).map { today.plusDays(it) }).filter { it.date > today || it.start > nowMinutes })

    fun text(f: Facts, today: LocalDate, nowMinutes: Int, days: Int = 7): String {
        val span = (0L until days).map { today.plusDays(it) }
        val coming = slots(f, span).filter { it.date > today || it.start + it.minutes > nowMinutes }
        val trips = f.allDay.filter { it.to >= today && it.from <= span.last() }
        val lines = span.mapNotNull { d ->
            val all = trips.filter { d in it.from..it.to }.map { "toute la journée ${it.title} (agenda)" } +
                coming.filter { it.date == d }.map { "${Plan2027.clock(it.start)} ${it.title} (${it.source})" }
            if (all.isEmpty()) null else "${day(d)} : ${all.joinToString(", ")}"
        }
        val clash = ArrayList<String>()
        for (o in clashes(coming))
            clash += "${day(o.date)}, « ${o.first.title} » (${o.first.source}, ${Plan2027.clock(o.first.start)}) et « ${o.second.title} » (${o.second.source}, ${Plan2027.clock(o.second.start)}) se chevauchent"
        for (t in trips.filter { isTrip(it.title) }) coming.filter { it.source == "séance Fitness" && it.date in t.from..t.to }.takeIf { it.isNotEmpty() }
            ?.let { s -> clash += "pendant « ${t.title} » : ${s.joinToString(", ") { "${it.title} ${day(it.date)}" }}" }
        val missed = f.plan.fit.filter { it.date < today.toString() && it.date >= Plan2027.weekDates(today).first().toString() && it.status in setOf("missed", "planned") }
        val goal = f.plan.goals.firstOrNull { it.fit }
        val own = goal?.steps.orEmpty().filter { !it.fit && !it.done }
        return listOfNotNull(
            "Sources : Fitness " + when (f.fitness) { Fresh.NOW -> "lue à l'instant"; Fresh.KEPT -> "pas relue à l'instant, dernières données connues"; Fresh.ABSENT -> "sans données" } +
                " ; agenda " + (if (f.rdv == null) "ILLISIBLE, autorisation Calendrier manquante" else "lu") + " ; Mon 2027 lu.",
            "À venir sur $days jours : " + lines.joinToString(" ; ").ifEmpty { "rien d'écrit" } + ".",
            if (clash.isEmpty()) "Aucun chevauchement repéré." else "À SIGNALER : " + clash.distinct().take(5).joinToString(" ; ") + ".",
            if (f.plan.started) "Mon 2027, ${Plan2027.count(f.plan)}" else "Mon 2027 : aucun objectif pour l'instant.",
            goal?.let { "Objectif lié à Fitness : ${it.title}" + (if (it.due.isEmpty()) "" else ", pour ${it.due}") + "." +
                it.steps.filter { s -> s.fit && !s.done }.let { s -> if (s.isEmpty()) " Aucune étape reçue de Fitness." else " Étapes de Fitness : ${s.joinToString(", ") { x -> x.text }}." } +
                if (own.isEmpty()) "" else " Étapes qui ne viennent PAS de Fitness : ${own.joinToString(", ") { x -> x.text }}." },
            missed.takeIf { it.isNotEmpty() }?.let { m -> "Séances non faites cette semaine : ${m.joinToString(", ") { it.name + " " + day(LocalDate.parse(it.date)) }}." },
            f.promises.filter { it.mine }.takeLast(5).takeIf { it.isNotEmpty() }?.let { p -> "Ses promesses en attente : ${p.joinToString(" ; ") { "à ${it.who}, « ${it.text.take(80)} »" }}." }
        ).joinToString(" ")
    }

    /** Lecture sur le téléphone. [sync] interroge Fitness (jusqu'à deux secondes) : jamais sur le fil principal. */
    fun facts(ctx: Context, today: LocalDate, days: Int, sync: Boolean): Facts {
        val fresh = sync && runCatching { Plan2027Store.syncSport(ctx) }.getOrDefault(false)
        val plan = Plan2027Store.load(ctx)
        val ok = PhoneCalendar.canRead(ctx)
        return Facts(if (ok) PhoneCalendar.upcoming(ctx, today, days) else null, if (ok) PhoneCalendar.allDay(ctx, today, days) else emptyList(), plan,
            Ledger.load(ctx).promises, if (fresh) Fresh.NOW else if (plan.fit.isEmpty() && plan.fitGoal.isEmpty()) Fresh.ABSENT else Fresh.KEPT)
    }

    fun read(ctx: Context, days: Int, sync: Boolean): String {
        val today = LocalDate.now()
        val f = facts(ctx, today, days, sync)
        val now = java.time.LocalTime.now()
        return text(f, today, now.hour * 60 + now.minute, days)
    }
}

package com.yanis.arc.data

import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject

/**
 * Ce que l'écran « Mon 2027 » montre. [view] : « map », « goal:i », « sub:i:j », « today » ou « week:n »
 * (n : semaines d'écart avec la semaine en cours). Aucun code Android ici.
 */
object Plan2027Screen {
    private val SHORT = listOf("LUN", "MAR", "MER", "JEU", "VEN", "SAM", "DIM")
    private val MONTHS = listOf("JAN", "FÉV", "MARS", "AVR", "MAI", "JUIN", "JUIL", "AOÛT", "SEPT", "OCT", "NOV", "DÉC")

    fun offset(view: String): Int = view.substringAfter("week:", "0").toIntOrNull() ?: 0

    /** Le lundi de la semaine montrée. */
    fun monday(view: String, today: LocalDate): LocalDate = Plan2027.weekDates(today).first().plusWeeks(offset(view).toLong())

    fun model(s: Plan2027.State, view: String, today: LocalDate, rdv: List<AgendaBook.Rdv>, routines: List<Plan2027.Routine> = emptyList()): JSONObject {
        val parts = view.split(':')
        val name = parts[0]
        val o = JSONObject().put("view", name).put("color", s.color)
            .put("goals", JSONArray(s.goals.map { g ->
                JSONObject().put("title", g.title).put("why", g.why).put("planB", g.planB).put("due", g.due).put("percent", g.percent).put("fit", if (g.fit) fitLine(s, today) else "")
                    .put("linked", g.fit).put("label", g.label).put("tips", JSONArray(g.tips)).put("steps", JSONArray(g.steps.map {
                        JSONObject().put("text", it.text).put("done", it.done).put("actions", JSONArray(it.actions)).put("perWeek", it.perWeek).put("time", it.time).put("fit", it.fit)
                            .put("short", it.short).put("doneActions", JSONArray(it.doneActions)).put("dates", if (it.fit) it.text.substringAfter(", ", "") else "")
                    }))
            }))
        val goal = parts.getOrNull(1)?.toIntOrNull()?.takeIf { (name == "goal" || name == "sub") && it in s.goals.indices }
        o.put("goal", goal ?: -1)
        o.put("sub", parts.getOrNull(2)?.toIntOrNull()?.takeIf { goal != null && it in s.goals[goal].steps.indices } ?: -1)
        if (name == "today") o.put("today", today(s, today, rdv))
        if (name == "week") o.put("week", week(s, monday(view, today), today, rdv, if (s.routines) routines else emptyList()))
        return o
    }

    /** Ce que Fitness mesure, sous un objectif sportif. */
    fun fitLine(s: Plan2027.State, today: LocalDate): String {
        if (s.fit.isEmpty() && s.fitInfo.isEmpty()) return ""
        val (done, planned) = Plan2027.sport(s, today)
        return "$done séance${if (done > 1) "s" else ""} sur $planned cette semaine. ${s.fitInfo}".trim()
    }

    /** Sous-objectifs qu'il pourrait faire aujourd'hui : deux par objectif au plus, pas encore prévus. */
    fun possible(s: Plan2027.State, today: LocalDate): List<Pair<Int, Plan2027.Step>> {
        val planned = s.blocksOn(today).map { it.title.lowercase() }
        return s.goals.flatMapIndexed { i, g ->
            g.steps.filter { !it.done && !it.fit && planned.none { t -> t == it.text.lowercase() } }.take(2).map { i to it }
        }
    }

    private fun today(s: Plan2027.State, today: LocalDate, rdv: List<AgendaBook.Rdv>): JSONObject {
        val log = s.log(today)
        val events = (s.blocksOn(today).map { Triple(it.time, it.title, "") } +
            rdv.filter { it.date == today }.map { Triple(Plan2027.clock(it.start), it.title, it.place) }).sortedBy { it.first }
        val steps = s.goals.flatMap { g -> g.steps.map { g to it } }
        return JSONObject()
            .put("day", Plan2027.DAYS[today.dayOfWeek.value - 1].uppercase()).put("date", "${today.dayOfMonth} ${MONTHS[today.monthValue - 1]}")
            .put("events", JSONArray(s.fitOn(today).map {
                JSONObject().put("key", "").put("time", it.time).put("title", it.name).put("done", it.done).put("sub", "Séance de Fitness")
            } + events.map { (time, title, place) ->
                val match = steps.firstOrNull { it.second.text.equals(title, ignoreCase = true) }
                val key = Plan2027.key(time, title)
                JSONObject().put("key", key).put("time", time).put("title", title).put("done", key in log.done)
                    .put("sub", match?.let { (g, st) -> g.title + (st.actions.firstOrNull()?.let { " · $it" } ?: "") } ?: place)
            }))
            .put("possible", JSONArray(possible(s, today).map { (i, st) ->
                JSONObject().put("goal", i).put("step", s.goals[i].steps.indexOf(st)).put("title", st.text).put("time", st.time)
                    .put("sub", s.goals[i].title + (st.actions.firstOrNull()?.let { " · $it" } ?: ""))
            }))
            .put("water", log.water).put("waterGoal", Plan2027.WATER_GOAL).put("meals", log.meals).put("sleep", log.sleep)
            .put("move", log.move).put("mood", log.mood).put("energy", log.energy)
            .put("habits", JSONArray(listOf(
                habit(s, today, "Bouger 30 minutes") { it.move >= 30 || it.sport },
                habit(s, today, "Téléphone posé à 22 h") { it.phone },
                habit(s, today, "Préparer demain") { it.prep }
            )))
            .put("series", JSONArray(listOf(
                JSONObject().put("n", streak(s, today)).put("t", "jours d'affilée avec ma journée remplie"),
                JSONObject().put("n", Plan2027.sport(s, today).first).put("t", "séances faites cette semaine")
            )))
            .put("notes", JSONArray(s.notes.takeLast(3).reversed().map { JSONObject().put("date", it.date.takeLast(5)).put("text", it.text) }))
            .put("planB", if (Plan2027.missedWeek(s, today)) s.goals.filter { it.planB.isNotEmpty() }.joinToString(" · ") { "${it.title} : ${it.planB}" } else "")
    }

    private fun habit(s: Plan2027.State, today: LocalDate, title: String, ok: (Plan2027.Log) -> Boolean): JSONObject =
        JSONObject().put("t", title).put("done", ok(s.log(today)))
            .put("dots", (6L downTo 0L).joinToString("") { if (ok(s.log(today.minusDays(it)))) "●" else "○" })

    /** Jours remplis d'affilée ; aujourd'hui ne casse pas la série tant qu'il n'est pas fini. */
    fun streak(s: Plan2027.State, today: LocalDate): Int {
        var d = if (s.log(today).filled) today else today.minusDays(1)
        var n = 0
        while (s.log(d).filled) { n++; d = d.minusDays(1) }
        return n
    }

    private fun week(s: Plan2027.State, monday: LocalDate, today: LocalDate, rdv: List<AgendaBook.Rdv>, routines: List<Plan2027.Routine>): JSONObject {
        val days = (0L..6L).map { monday.plusDays(it) }
        fun label(d: LocalDate) = "${d.dayOfMonth} ${MONTHS[d.monthValue - 1]}"
        return JSONObject().put("label", "${label(days.first())} – ${label(days.last())}")
            .put("days", JSONArray(days.mapIndexed { i, d ->
                val blocks = s.blocksOn(d).map { b ->
                    JSONObject().put("i", s.blocks.indexOf(b)).put("t", b.title).put("m", Plan2027.minutes(b.time) ?: 0).put("dur", b.minutes)
                }
                val others = rdv.filter { it.date == d }.map { JSONObject().put("i", -1).put("t", it.title).put("m", it.start).put("dur", it.duration) }
                JSONObject().put("short", SHORT[i]).put("num", d.dayOfMonth).put("today", d == today).put("events", JSONArray(s.fitOn(d).map {
                    JSONObject().put("i", -1).put("t", (if (it.done) "✓ " else "") + it.name).put("m", Plan2027.minutes(it.time) ?: 0).put("dur", it.minutes)
                } + blocks + others + routines.filter { r -> d.dayOfWeek.value in r.days && (r.from == null || d >= r.from) }
                    // Écrit aussi de sa main au même moment : une seule fois.
                    .filter { r -> s.blocksOn(d).none { Plan2027Say.same(it.title, r.title) } }
                    .map { JSONObject().put("i", -2).put("t", it.title).put("m", it.minutes).put("dur", 30) }))
            }))
    }
}

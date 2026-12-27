package com.yanis.arc.data

import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject

/**
 * « Mon 2027 » : objectifs, semaine, suivi du jour, carnet et rappel. Aucun code Android ici.
 * Tout reste dans un seul texte JSON, gardé sur le téléphone par [Plan2027Store].
 */
object Plan2027 {
    const val WATER_GOAL = 8
    const val PAGES_GOAL = 20
    val DAYS = listOf("lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche")

    data class Step(val text: String, val done: Boolean = false)
    data class Goal(val title: String, val why: String = "", val steps: List<Step> = emptyList()) {
        val percent: Int get() = if (steps.isEmpty()) 0 else steps.count { it.done } * 100 / steps.size
    }
    /** [day] : 1 = lundi … 7 = dimanche. [time] : « HH:mm ». */
    data class Block(val day: Int, val time: String, val title: String)
    data class Log(val water: Int = 0, val pages: Int = 0, val sleep: String = "", val prep: Boolean = false, val sport: Boolean = false) {
        /** Eau, lecture et « préparer demain ». Le sommeil est noté, jamais jugé ; le sport se compte à la semaine. */
        val percent: Int get() = ((minOf(water, WATER_GOAL) * 100 / WATER_GOAL) + (minOf(pages, PAGES_GOAL) * 100 / PAGES_GOAL) + if (prep) 100 else 0) / 3
    }
    data class Note(val date: String, val text: String)
    data class Reminder(val on: Boolean = true, val minutes: Int = 19 * 60, val days: Set<Int> = (1..7).toSet(), val skip: String = "")
    data class State(
        val goals: List<Goal> = emptyList(), val blocks: List<Block> = emptyList(), val logs: Map<String, Log> = emptyMap(),
        val notes: List<Note> = emptyList(), val reminder: Reminder = Reminder(), val ideas: List<Note> = emptyList()
    ) {
        val started: Boolean get() = goals.isNotEmpty()
        fun log(date: LocalDate): Log = logs[date.toString()] ?: Log()
        fun blocksOf(day: Int): List<Block> = blocks.filter { it.day == day }.sortedBy { it.time }
    }

    // ---- lecture de ce que dit la voix ----

    private fun plain(s: String): String = java.text.Normalizer.normalize(s.trim().lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

    /** « samedi », « Sam », « demain » → 1..7, ou null. */
    fun day(text: String, today: LocalDate): Int? {
        val t = plain(text)
        if (t.isEmpty()) return null
        if (t.startsWith("aujourd")) return today.dayOfWeek.value
        if (t == "demain") return today.plusDays(1).dayOfWeek.value
        val i = DAYS.indexOfFirst { it == t || (t.length >= 3 && it.startsWith(t)) }
        return if (i >= 0) i + 1 else null
    }

    /** « 19h », « 19 h 30 », « 19:30 », « matin » → minutes depuis minuit, ou null. */
    fun minutes(text: String): Int? {
        val t = plain(text)
        Regex("^(\\d{1,2})\\s*(?:h|:|heures?)?\\s*(\\d{2})?$").find(t)?.let { m ->
            val h = m.groupValues[1].toInt()
            val min = m.groupValues[2].ifEmpty { "0" }.toInt()
            return if (h in 0..23 && min in 0..59) h * 60 + min else null
        }
        return when {
            "matin" in t -> 10 * 60
            "midi" in t && "apres" !in t -> 12 * 60
            "apres" in t -> 15 * 60
            "soir" in t -> 19 * 60
            else -> null
        }
    }

    fun clock(minutes: Int): String = "%02d:%02d".format(minutes / 60, minutes % 60)

    // ---- changements ----

    /** Objectifs donnés par la voix : [{"title","why","steps":[…]}]. Trois au plus. */
    fun goals(json: String): List<Goal> {
        val a = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { o ->
            Goal(o.optString("title").trim().take(60), o.optString("why").trim().take(200), steps(o.optJSONArray("steps")))
        }.filter { it.title.isNotEmpty() }.take(3)
    }

    private fun steps(a: JSONArray?): List<Step> = a?.let { s -> (0 until s.length()).map { s.optString(it).trim().take(100) } }
        .orEmpty().filter { it.isNotEmpty() }.take(6).map { Step(it) }

    /** Blocs donnés par la voix : [{"day":"lundi","time":"18h","title":"Sport"}]. Un bloc incomplet est ignoré. */
    fun blocks(json: String, today: LocalDate): List<Block> {
        val a = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.mapNotNull { o ->
            val d = day(o.optString("day"), today) ?: return@mapNotNull null
            val m = minutes(o.optString("time")) ?: return@mapNotNull null
            val title = o.optString("title").trim().take(40)
            if (title.isEmpty()) null else Block(d, clock(m), title)
        }.distinct().take(40)
    }

    /** Le bloc dont le titre ressemble à [title], le [day] donné (ou n'importe lequel s'il n'y en a qu'un). */
    fun find(s: State, title: String, day: Int?): Block? {
        val t = plain(title)
        val hits = s.blocks.filter { (day == null || it.day == day) && (t.isEmpty() || t in plain(it.title) || plain(it.title) in t) }
        return hits.singleOrNull() ?: if (day != null && t.isNotEmpty()) hits.firstOrNull() else null
    }

    fun goalIndex(s: State, title: String): Int {
        val t = plain(title)
        if (t.isEmpty()) return if (s.goals.size == 1) 0 else -1
        return s.goals.indexOfFirst { t in plain(it.title) || plain(it.title) in t }
    }

    fun stepIndex(g: Goal, text: String): Int {
        val t = plain(text)
        t.toIntOrNull()?.let { return if (it - 1 in g.steps.indices) it - 1 else -1 }
        return if (t.isEmpty()) g.steps.indexOfFirst { !it.done } else g.steps.indexOfFirst { t in plain(it.text) }
    }

    fun edit(s: State, date: LocalDate, change: (Log) -> Log): State =
        s.copy(logs = (s.logs + (date.toString() to change(s.log(date)))).entries.sortedBy { it.key }.takeLast(120).associate { it.key to it.value })

    fun note(s: State, date: LocalDate, text: String): State =
        s.copy(notes = (s.notes.filter { plain(it.text) != plain(text) } + Note(date.toString(), text.trim().take(240))).takeLast(60))

    /** Efface du carnet tout ce qui parle de [about]. */
    fun forget(s: State, about: String): Pair<State, Int> {
        val t = plain(about)
        if (t.length < 3) return s to 0
        val kept = s.notes.filterNot { t in plain(it.text) }
        return s.copy(notes = kept) to (s.notes.size - kept.size)
    }

    fun idea(s: State, date: LocalDate, text: String): State =
        s.copy(ideas = (s.ideas.filter { plain(it.text) != plain(text) } + Note(date.toString(), text.trim().take(240))).takeLast(60))

    /** Retire les idées qui parlent de [about]. */
    fun ideaDone(s: State, about: String): Pair<State, Int> {
        val t = plain(about)
        if (t.length < 3) return s to 0
        val kept = s.ideas.filterNot { t in plain(it.text) }
        return s.copy(ideas = kept) to (s.ideas.size - kept.size)
    }

    // ---- comptes ----

    fun weekDates(today: LocalDate): List<LocalDate> {
        val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
        return (0L..6L).map { monday.plusDays(it) }
    }

    /** Séances faites cette semaine sur séances prévues (blocs « sport » ou « séance »). */
    fun sport(s: State, today: LocalDate): Pair<Int, Int> =
        weekDates(today).count { s.log(it).sport } to s.blocks.count { plain(it.title).let { t -> "sport" in t || "seance" in t } }

    /** Ce qui n'a pas encore été dit aujourd'hui : le rappel du soir ne demande que ça. */
    fun missing(log: Log): List<String> = listOfNotNull(
        "l'eau".takeIf { log.water == 0 }, "la lecture".takeIf { log.pages == 0 }, "le sommeil".takeIf { log.sleep.isEmpty() }
    )

    fun reminderDue(s: State, today: LocalDate): Boolean = (s.started || today.dayOfWeek.value == 7 && s.ideas.isNotEmpty()) && s.reminder.on && today.dayOfWeek.value in s.reminder.days &&
        s.reminder.skip != today.toString() && (today.dayOfWeek.value == 7 || missing(s.log(today)).isNotEmpty())

    /** Résumé lu par la voix (et donné à Gemini au début de la conversation). */
    fun summary(s: State, today: LocalDate): String {
        if (!s.started) return "Mon 2027 n'est pas encore rempli."
        val log = s.log(today)
        val (done, planned) = sport(s, today)
        val goals = s.goals.joinToString(" ; ") { g ->
            g.title + (if (g.why.isNotEmpty()) " (pourquoi : ${g.why})" else "") + ", ${g.percent} %" +
                (if (g.steps.isNotEmpty()) " [" + g.steps.joinToString(", ") { it.text + if (it.done) " : fait" else "" } + "]" else "")
        }
        val week = (1..7).joinToString(" ; ") { d -> DAYS[d - 1] + " : " + s.blocksOf(d).joinToString(", ") { "${it.time} ${it.title}" }.ifEmpty { "libre" } }
        return "Objectifs : $goals. Semaine : $week. Aujourd'hui ($today) : ${log.water} verres sur $WATER_GOAL, ${log.pages} pages sur $PAGES_GOAL, " +
            "sommeil ${log.sleep.ifEmpty { "non dit" }}, demain ${if (log.prep) "préparé" else "pas préparé"}, ${log.percent} %. " +
            "Séances cette semaine : $done sur $planned."
    }

    fun history(s: State, today: LocalDate): String = (1L..14L).map { today.minusDays(it) }.filter { s.logs.containsKey(it.toString()) }
        .joinToString(" ; ") { d -> s.log(d).let { "$d : ${it.water} verres, ${it.pages} pages${if (it.sport) ", séance faite" else ""}" } }

    // ---- JSON ----

    fun toJson(s: State): String = JSONObject()
        .put("goals", JSONArray(s.goals.map { g ->
            JSONObject().put("title", g.title).put("why", g.why)
                .put("steps", JSONArray(g.steps.map { JSONObject().put("text", it.text).put("done", it.done) }))
        }))
        .put("blocks", JSONArray(s.blocks.map { JSONObject().put("day", it.day).put("time", it.time).put("title", it.title) }))
        .put("logs", JSONObject().also { o ->
            s.logs.forEach { (k, l) -> o.put(k, JSONObject().put("water", l.water).put("pages", l.pages).put("sleep", l.sleep).put("prep", l.prep).put("sport", l.sport)) }
        })
        .put("notes", JSONArray(s.notes.map { JSONObject().put("date", it.date).put("text", it.text) }))
        .put("ideas", JSONArray(s.ideas.map { JSONObject().put("date", it.date).put("text", it.text) }))
        .put("reminder", JSONObject().put("on", s.reminder.on).put("minutes", s.reminder.minutes)
            .put("days", JSONArray(s.reminder.days.sorted())).put("skip", s.reminder.skip))
        .toString()

    private fun JSONArray?.objects(): List<JSONObject> = this?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()

    fun fromJson(text: String?): State {
        val o = runCatching { JSONObject(text.orEmpty()) }.getOrNull() ?: return State()
        val logs = o.optJSONObject("logs")
        val r = o.optJSONObject("reminder")
        return State(
            goals = o.optJSONArray("goals").objects().map { g ->
                Goal(g.optString("title"), g.optString("why"), g.optJSONArray("steps").objects().map { Step(it.optString("text"), it.optBoolean("done")) })
            },
            blocks = o.optJSONArray("blocks").objects().map { Block(it.optInt("day"), it.optString("time"), it.optString("title")) },
            logs = logs?.keys()?.asSequence()?.map { it.toString() }?.toList().orEmpty().sorted().associateWith { k ->
                val l = logs!!.optJSONObject(k) ?: JSONObject()
                Log(l.optInt("water"), l.optInt("pages"), l.optString("sleep"), l.optBoolean("prep"), l.optBoolean("sport"))
            },
            notes = o.optJSONArray("notes").objects().map { Note(it.optString("date"), it.optString("text")) },
            ideas = o.optJSONArray("ideas").objects().map { Note(it.optString("date"), it.optString("text")) },
            reminder = if (r == null) Reminder() else Reminder(
                r.optBoolean("on", true), r.optInt("minutes", 19 * 60),
                r.optJSONArray("days")?.let { a -> (0 until a.length()).map { a.optInt(it) }.toSet() } ?: (1..7).toSet(), r.optString("skip")
            )
        )
    }
}

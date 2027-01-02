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
    const val MAX_GOALS = 10
    const val MAX_STEPS = 8
    const val MAX_ACTIONS = 8
    /** Le check de chaque jour : 17 h 30, modifiable à la voix. */
    const val DEFAULT_CHECK = 17 * 60 + 30
    val DAYS = listOf("lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche")

    /** Un sous-objectif : ce qu'il contient ([actions]) et le rythme proposé. */
    data class Step(val text: String, val done: Boolean = false, val actions: List<String> = emptyList(), val perWeek: Int = 1, val time: String = "18:00",
        /** Étape du vrai programme de Fitness, avec ses dates : elle suit Fitness et ne se modifie pas ici. */
        val fit: Boolean = false, val from: String = "", val to: String = "",
        /** Les actions déjà faites. */
        val doneActions: List<String> = emptyList()) {
        /** Pour une petite bulle : sans les dates. */
        val short: String get() = if (fit) text.substringBefore(", du ") else text
    }
    /** Une phase du programme, telle que Fitness la donne. */
    data class Phase(val name: String, val what: String, val from: String, val to: String, val needsYes: Boolean = false)
    data class Goal(
        val title: String, val why: String = "", val steps: List<Step> = emptyList(),
        val planB: String = "", val due: String = "", val tips: List<String> = emptyList(),
        val sport: Boolean = false,
        /** L'objectif partagé avec Fitness, qui donne ses étapes, ses séances et ses progrès. Un seul ; les autres restent libres. */
        val fit: Boolean = false,
        /** Petite étiquette fixe, dictée par lui. */
        val label: String = ""
    ) {
        val percent: Int get() = if (steps.isEmpty()) 0 else steps.count { it.done } * 100 / steps.size
    }
    /** [day] : 1 = lundi … 7 = dimanche. [time] : « HH:mm ». [date] vide : chaque semaine ; sinon ce jour-là seulement. */
    data class Block(val day: Int, val time: String, val title: String, val date: String = "", val minutes: Int = 60,
        /** Séance ajoutée exprès par lui, alors que Fitness donne déjà les siennes : elle se voit les jours sans séance de Fitness. */
        val own: Boolean = false)
    /** Un moment que YANIS tient lui-même : briefing, check, bilan. */
    data class Routine(val title: String, val minutes: Int, val days: Set<Int>, val from: LocalDate? = null)
    data class Log(
        val water: Int = 0, val sleep: String = "", val prep: Boolean = false, val sport: Boolean = false,
        /** Bits : matin, midi, collation, soir. */
        val meals: Int = 0, val move: Int = 0, val mood: Int = 0, val energy: Int = 0, val phone: Boolean = false,
        /** Ce qui est coché dans la journée, sous la forme « HH:mm|titre ». */
        val done: List<String> = emptyList()
    ) {
        val mealCount: Int get() = Integer.bitCount(meals and 15)
        /** Eau, repas et « préparer demain ». Le sommeil est noté, jamais jugé ; le sport se compte à la semaine. */
        val percent: Int get() = ((minOf(water, WATER_GOAL) * 100 / WATER_GOAL) + mealCount * 25 + if (prep) 100 else 0) / 3
        val filled: Boolean get() = this != Log()
    }
    /** Une vraie séance de Fitness. [status] : planned, completed, partial ou missed. */
    data class Fit(val date: String, val time: String, val name: String, val status: String, val minutes: Int = 60) {
        val done: Boolean get() = status == "completed" || status == "partial"
    }
    data class Note(val date: String, val text: String)
    data class Reminder(val on: Boolean = true, val minutes: Int = DEFAULT_CHECK, val days: Set<Int> = (1..7).toSet(), val skip: String = "")
    data class State(
        val goals: List<Goal> = emptyList(), val blocks: List<Block> = emptyList(), val logs: Map<String, Log> = emptyMap(),
        val notes: List<Note> = emptyList(), val reminder: Reminder = Reminder(), val ideas: List<Note> = emptyList(),
        val color: String = "orange",
        /** Ce que Fitness a donné : séances, progrès en une ligne, dernier objectif lu. */
        val fit: List<Fit> = emptyList(), val fitInfo: String = "", val fitGoal: String = "",
        /** Objectif de Fitness qu'il a retiré d'ici : ne pas le remettre tant qu'il n'a pas changé. */
        val fitHidden: String = "",
        /** Briefing, check et bilan visibles dans le semainier. */
        val routines: Boolean = true
    ) {
        val started: Boolean get() = goals.isNotEmpty()
        fun log(date: LocalDate): Log = logs[date.toString()] ?: Log()
        /** Les blocs qui reviennent chaque semaine ce jour-là. */
        fun blocksOf(day: Int): List<Block> = blocks.filter { it.date.isEmpty() && it.day == day }.sortedBy { it.time }
        /** Tout ce qui est prévu à cette date : blocs de la semaine et blocs de ce jour précis. */
        fun blocksOn(date: LocalDate): List<Block> =
            blocks.filter { if (it.date.isEmpty()) it.day == date.dayOfWeek.value else it.date == date.toString() }
                // Fitness donne ses vraies séances pour ces jours-là : un bloc « Sport » de plus ferait doublon.
                .filterNot { it.date.isEmpty() && isSession(it.title) && fitKnows(date) && (!it.own || fitOn(date).isNotEmpty()) }.sortedBy { it.time }
        fun fitKnows(date: LocalDate): Boolean = fit.isNotEmpty() && date.toString() >= fit.first().date && date.toString() <= fit.last().date
        fun fitOn(date: LocalDate): List<Fit> = fit.filter { it.date == date.toString() }.sortedBy { it.time }
    }

    /** Une séance à lui ; l'entraînement des jeunes qu'il encadre n'en est pas une. */
    fun isSession(title: String) = !Regex("handisport|\\bjeunes?\\b|\\bclub\\b|\\bequipe\\b|\\bcoach").containsMatchIn(plain(title)) && Regex("\\b(sport|seance|seances|muscu|musculation|entrainement|salle)\\b").containsMatchIn(plain(title))
    fun looksSport(title: String): Boolean = Regex("muscl|muscu|\\bsport|\\bforce\\b|squat|developpe (couche|incline|decline|militaire|halteres?)|souleve|traction|pompe|abdo|biceps|silhouette|physique|\\bseche\\b|\\bmasse\\b|maigrir|mincir|\\bpoids\\b|\\bkilos?\\b|\\bcourir|\\bcourse a pied|marathon|\\bnager|natation|cardio|fitness|1 ?rm").containsMatchIn(plain(title))

    private val MONTH_NAMES = listOf("janvier", "fevrier", "mars", "avril", "mai", "juin", "juillet", "aout", "septembre", "octobre", "novembre", "decembre")
    /** « juin », « fin juin », « 15 mai 2027 », « 2027-06-30 » → une date à venir, ou null. */
    fun dueDate(text: String, today: LocalDate): LocalDate? {
        val t = plain(text)
        runCatching { LocalDate.parse(t) }.getOrNull()?.let { return it.takeIf { d -> d.isAfter(today) } }
        val m = MONTH_NAMES.indexOfFirst { Regex("\\b$it\\b").containsMatchIn(t) }.takeIf { it >= 0 }?.plus(1) ?: return null
        val year = Regex("\\b(20\\d\\d)\\b").find(t)?.value?.toInt()
        val d = Regex("\\b(\\d{1,2})(er)?\\s+[a-z]").find(t)?.groupValues?.get(1)?.toIntOrNull()
        fun at(y: Int): LocalDate { val last = java.time.YearMonth.of(y, m).lengthOfMonth(); return LocalDate.of(y, m, (d ?: if ("debut" in t) 5 else if ("mi" in t.split(Regex("[ -]"))) 15 else last).coerceIn(1, last)) }
        return (year?.let { at(it) } ?: at(today.year).let { if (it.isAfter(today)) it else at(today.year + 1) }).takeIf { it.isAfter(today) }
    }

    /** L'objectif lié à Fitness suit Fitness ; sinon il s'ajoute. Les autres objectifs, sportifs ou non, ne bougent jamais. */
    fun followFitness(s: State, text: String, date: LocalDate?): State {
        val title = shortGoal(text)
        if (title.length < 5) return s
        val due = date?.let { "${it.dayOfMonth} ${MONTH_NAMES[it.monthValue - 1].replace("fevrier", "février").replace("aout", "août").replace("decembre", "décembre")} ${it.year}" }
        val i = linked(s).takeIf { it >= 0 } ?: s.goals.indexOfFirst { plain(it.title) == plain(title) }
        val goals = if (i >= 0) s.goals.mapIndexed { k, g -> if (k == i) g.copy(title = title, due = due ?: g.due, sport = true, fit = true) else g }
            else if (s.goals.size < MAX_GOALS) s.goals + Goal(title, due = due.orEmpty(), sport = true, fit = true) else s.goals
        return s.copy(goals = goals)
    }
    /** L'objectif partagé avec Fitness ; -1 s'il n'y en a pas. */
    fun linked(s: State): Int = s.goals.indexOfFirst { it.fit }

    /** Ajoute plusieurs objectifs d'un coup. Rend aussi ceux qui n'ont pas trouvé de place. */
    fun addGoals(s: State, more: List<Goal>): Pair<State, List<Goal>> {
        val new = more.distinctBy { plain(it.title) }.filter { g -> s.goals.none { plain(it.title) == plain(g.title) } }
        val room = (MAX_GOALS - s.goals.size).coerceAtLeast(0)
        return s.copy(goals = s.goals + new.take(room)) to new.drop(room)
    }

    /** Un titre court, coupé à une virgule ou à un mot. */
    fun shortGoal(text: String): String {
        val t = text.trim().trimEnd('.')
        if (t.length <= 60) return t
        val cut = t.take(61)
        return cut.substringBeforeLast(',', "").ifEmpty { cut.substringBeforeLast(' ') }.trim()
    }
    /** Le but écrit d'office par Fitness quand il n'en a pas dicté : il ne remplace jamais ses mots. */
    private const val DEFAULT_GOAL = "Plus musclé et dessiné, abdos et biceps en priorité"

    /**
     * L'objectif de Fitness prend sa place à côté des siens, sans en remplacer aucun. S'il en a déjà un qui dit la même chose
     * (« Être plus musclé »), c'est celui-là qui est lié, avec ses mots à lui. [before] : ce que Fitness donnait la dernière fois.
     */
    private fun linkGoal(s: State, goal: String, before: String, date: LocalDate?, today: LocalDate): State {
        val title = shortGoal(goal)
        if (title.length < 5) return s
        val auto = goal.startsWith(DEFAULT_GOAL)
        val mine = s.goals.getOrNull(linked(s))
        if (mine != null) {
            if (plain(mine.title) == plain(title)) return followFitness(s, goal, date)
            if (auto || before.isEmpty() || shortGoal(before) == title) return s
            return note(followFitness(s, goal, date), today, "Objectif changé dans Fitness ; avant : ${mine.title}")
        }
        fun stems(t: String) = plain(t).split(Regex("[^a-z0-9]+")).filter { it.length >= 5 }.map { it.take(6) }.toSet()
        val same = s.goals.indexOfFirst { looksSport(it.title) && plain(it.title) == plain(title) }.takeIf { it >= 0 }
            ?: s.goals.indexOfFirst { looksSport(it.title) && stems(it.title).any { w -> w in stems(title) } }.takeIf { it >= 0 }
            ?: if (auto) s.goals.indexOfFirst { looksSport(it.title) } else -1
        if (same >= 0) return s.copy(goals = s.goals.mapIndexed { k, g -> if (k != same) g else g.copy(sport = true, fit = true,
            due = g.due.ifEmpty { followFitness(State(), goal, date).goals.firstOrNull()?.due.orEmpty() }) })
        if (plain(s.fitHidden) == plain(title) || s.goals.any { plain(it.title) == plain(title) }) return s
        return followFitness(s, goal, date)
    }

    private fun shortDate(iso: String) = runCatching { LocalDate.parse(iso).let { "${it.dayOfMonth}/${it.monthValue}" } }.getOrDefault(iso)
    /** Les étapes de l'objectif sportif : les phases du programme. Celles qu'il a ajoutées lui-même restent. */
    private fun withPhases(from: State, phases: List<Phase>, today: LocalDate): State {
        // Une phase de sport n'a rien à faire sur un autre objectif.
        val s = if (from.goals.none { g -> !g.fit && g.steps.any { it.fit } }) from
            else from.copy(goals = from.goals.map { g -> if (g.fit) g else g.copy(steps = g.steps.filterNot { it.fit }) })
        val i = linked(s)
        if (i < 0 || phases.isEmpty()) return s
        val g = s.goals[i]
        val own = g.steps.filterNot { it.fit }
        val real = phases.map {
            Step("${it.name.take(34).trim()}, du ${shortDate(it.from)} au ${shortDate(it.to)}", it.to < today.toString(),
                listOfNotNull(it.what.trim().take(90).ifEmpty { null }, "Seulement avec votre accord".takeIf { _ -> it.needsYes }), fit = true, from = it.from, to = it.to)
        }
        val past = g.steps.filter { it.fit && it.to < today.toString() && real.none { r -> r.from <= it.to && r.to >= it.from } }.takeLast(2).map { it.copy(done = true) }
        val steps = (past + real).take((MAX_STEPS - own.size).coerceAtLeast(1)) + own
        return s.copy(goals = s.goals.mapIndexed { k, x -> if (k == i) x.copy(steps = steps) else x })
    }

    /** Range ce que Fitness vient de donner ; les séances faites cochent leur journée. */
    fun withFitness(s: State, fit: List<Fit>, info: String, goal: String, goalDate: LocalDate?, today: LocalDate, phases: List<Phase> = emptyList()): State {
        val rows = fit.sortedWith(compareBy({ it.date }, { it.time })).take(80)
        var next = s.copy(fit = rows, fitInfo = info.take(260), fitGoal = goal)
        next = withPhases(linkGoal(next, goal, s.fitGoal, goalDate, today), phases, today)
        if (s.started) for (d in rows.filter { it.done && it.date <= today.toString() }.map { it.date }.distinct())
            runCatching { LocalDate.parse(d) }.getOrNull()?.let { day -> if (!next.log(day).sport) next = edit(next, day) { it.copy(sport = true) } }
        return next
    }

    // ---- lecture de ce que dit la voix ----

    fun plain(s: String): String = java.text.Normalizer.normalize(s.trim().lowercase().replace("œ", "oe"), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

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
        Plan2027Say.clock(text)?.let { return it }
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

    /** Objectifs donnés par la voix : [{"title","why","plan_b","due","tips":[…],"steps":[…]}]. */
    fun goals(json: String): List<Goal> {
        val a = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { o ->
            Goal(o.optString("title").trim().take(60), o.optString("why").trim().take(200), steps(o.optJSONArray("steps")),
                o.optString("plan_b").trim().take(200), o.optString("due").trim().take(30), texts(o.optJSONArray("tips"), 4, 100),
                // C'est lui qui dit si un objectif est sportif, jamais un mot du titre.
                o.optBoolean("sport"))
        }.filter { it.title.isNotEmpty() }.take(MAX_GOALS)
    }

    fun texts(a: JSONArray?, max: Int, length: Int): List<String> =
        a?.let { s -> (0 until s.length()).map { s.optString(it).trim().take(length) } }.orEmpty().filter { it.isNotEmpty() }.take(max)

    /** Un sous-objectif : un simple texte, ou {"text","actions":[…],"per_week":2,"time":"18h"}. */
    fun step(value: Any?): Step? {
        if (value is String) return value.trim().take(60).takeIf { it.isNotEmpty() }?.let { Step(it) }
        val o = value as? JSONObject ?: return null
        val text = o.optString("text").trim().take(60)
        if (text.isEmpty()) return null
        return Step(text, actions = texts(o.optJSONArray("actions"), MAX_ACTIONS, 90), perWeek = o.optInt("per_week", 1).coerceIn(1, 7),
            time = minutes(o.optString("time"))?.let { clock(it) } ?: "18:00")
    }

    private fun steps(a: JSONArray?): List<Step> = a?.let { s -> (0 until s.length()).mapNotNull { step(s.opt(it)) } }.orEmpty().take(MAX_STEPS)

    /** Jours proposés pour un rythme : 1 à 7 fois par semaine. */
    fun spread(perWeek: Int): List<Int> = when (perWeek.coerceIn(1, 7)) {
        1 -> listOf(1); 2 -> listOf(2, 5); 3 -> listOf(1, 3, 5); 4 -> listOf(1, 2, 4, 6)
        else -> (1..perWeek.coerceIn(1, 7)).toList()
    }

    /** Met un sous-objectif dans la semaine, à son rythme. Remplace ses anciens créneaux. */
    fun schedule(s: State, step: Step): State {
        if (step.fit) return s
        val kept = s.blocks.filterNot { it.date.isEmpty() && plain(it.title) == plain(step.text) }
        return s.copy(blocks = (kept + spread(step.perWeek).map { Block(it, step.time, step.text) }).take(60))
    }

    /** Glisser un bloc dans le semainier : nouveau jour et nouvelle heure. */
    fun move(s: State, index: Int, date: LocalDate, minutes: Int): State {
        val b = s.blocks.getOrNull(index) ?: return s
        val next = b.copy(day = date.dayOfWeek.value, time = clock(minutes.coerceIn(0, 24 * 60 - 1)), date = if (b.date.isEmpty()) "" else date.toString())
        return s.copy(blocks = s.blocks.mapIndexed { i, old -> if (i == index) next else old })
    }

    fun key(time: String, title: String): String = "$time|$title"

    fun toggle(s: State, date: LocalDate, key: String): State =
        edit(s, date) { l -> l.copy(done = if (key in l.done) l.done - key else (l.done + key).takeLast(40)) }

    /** Vrai si la semaine précédente a été largement manquée : le plan B est alors rappelé. */
    fun missedWeek(s: State, today: LocalDate): Boolean {
        val monday = weekDates(today).first()
        val last = weekDates(monday.minusDays(7))
        val planned = last.sumOf { s.blocksOn(it).size }
        // seulement s'il suivait déjà sa semaine dès ses premiers jours
        if (planned == 0 || s.logs.keys.none { it <= last[2].toString() }) return false
        return last.sumOf { s.log(it).done.size } * 2 < planned && last.count { s.log(it).sport } < 2
    }

    /** Le pourquoi à rappeler aujourd'hui, un objectif à la fois. */
    fun whyOf(s: State, today: LocalDate): Goal? = s.goals.filter { it.why.isNotEmpty() }.let { g -> if (g.isEmpty()) null else g[(today.toEpochDay() % g.size).toInt()] }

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

    /** Ces mots viennent-ils de lui ? La moitié au moins des mots importants doit avoir été dite. */
    fun saidByHim(text: String, said: String): Boolean {
        fun words(x: String) = plain(x).split(Regex("[^a-z0-9]+")).filter { it.length > 3 || it.any { c -> c.isDigit() } }.map { it.trimEnd('s', 'x') }
        val w = words(text); val heard = words(said).toSet()
        return w.isNotEmpty() && w.count { it in heard } * 2 >= w.size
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
    fun sport(s: State, today: LocalDate): Pair<Int, Int> {
        val week = weekDates(today).map { it.toString() }.toSet(); val real = s.fit.filter { it.date in week }
        return if (real.isNotEmpty()) real.count { it.done } to real.size else sportBlocks(s, today)
    }
    private fun sportBlocks(s: State, today: LocalDate): Pair<Int, Int> =
        weekDates(today).count { s.log(it).sport } to s.blocks.count { plain(it.title).let { t -> "sport" in t || "seance" in t } }

    /** Ce qui n'a pas encore été dit aujourd'hui. */
    fun missing(log: Log): List<String> = listOfNotNull(
        "l'eau".takeIf { log.water == 0 }, "les repas".takeIf { log.meals == 0 }, "le sommeil".takeIf { log.sleep.isEmpty() }
    )

    /** Le check se fait chaque jour choisi, même si une partie est déjà notée. */
    fun reminderDue(s: State, today: LocalDate): Boolean = (s.started || today.dayOfWeek.value == 7 && s.ideas.isNotEmpty()) && s.reminder.on &&
        today.dayOfWeek.value in s.reminder.days && s.reminder.skip != today.toString()

    /** Le texte du check : ce qui manque, le pourquoi, et le plan B après une semaine manquée. */
    fun checkText(s: State, today: LocalDate): String {
        val missing = missing(s.log(today))
        val why = whyOf(s, today)
        val planB = if (missedWeek(s, today)) s.goals.firstOrNull { it.planB.isNotEmpty() } else null
        return "Check Mon 2027 : venez compléter votre journée." +
            (if (missing.isEmpty()) "" else " Il manque : ${missing.joinToString(", ")}.") +
            (why?.let { " Rappel, ${it.title} : ${it.why}." } ?: "") +
            (planB?.let { " Semaine dernière difficile, plan B : ${it.planB}." } ?: "")
    }

    /** Résumé lu par la voix (et donné à Gemini au début de la conversation). */
    fun summary(s: State, today: LocalDate): String {
        if (!s.started) return "Mon 2027 n'est pas encore rempli."
        val log = s.log(today)
        val (done, planned) = sport(s, today)
        val goals = s.goals.joinToString(" ; ") { g ->
            g.title + (if (g.fit) " (lié à Fitness)" else "") + (if (g.due.isNotEmpty()) " (pour ${g.due})" else "") + (if (g.label.isNotEmpty()) " (étiquette : ${g.label})" else "") + (if (g.why.isNotEmpty()) " (pourquoi : ${g.why})" else "") +
                (if (g.planB.isNotEmpty()) " (plan B : ${g.planB})" else "") + ", ${g.percent} %" +
                (if (g.steps.isNotEmpty()) " [" + g.steps.joinToString(", ") { it.text + (if (it.fit) " (étape de Fitness)" else if (g.fit) " (pas dans Fitness)" else "") + if (it.done) " : fait" else "" } + "]" else "")
        }
        val week = (1..7).joinToString(" ; ") { d -> DAYS[d - 1] + " : " + s.blocksOf(d).joinToString(", ") { "${it.time} ${it.title}" }.ifEmpty { "libre" } }
        val dayList = (s.blocksOn(today).map { "${it.time} ${it.title}" + if (key(it.time, it.title) in log.done) " : fait" else "" } +
            s.fitOn(today).map { "${it.time} ${it.name} (séance de Fitness)" + if (it.done) " : fait" else "" }).joinToString(", ").ifEmpty { "rien" }
        return "${count(s)} Détail : $goals. Semaine : $week. Aujourd'hui ($today) : prévu $dayList ; ${log.water} verres sur $WATER_GOAL, ${log.mealCount} repas sur 4, " +
            "${log.move} minutes d'activité, sommeil ${log.sleep.ifEmpty { "non dit" }}, demain ${if (log.prep) "préparé" else "pas préparé"}. " +
            "Séances cette semaine : $done sur $planned." + (if (s.fitInfo.isEmpty()) "" else " D'après Fitness : ${s.fitInfo}")
    }

    /** Les actions (les bulles) de chaque sous-objectif : la voix doit les connaître pour ne rien créer en double. */
    fun actionsText(s: State): String = s.goals.flatMap { g -> g.steps.filter { !it.fit && it.actions.isNotEmpty() }.map { st ->
        "« ${st.text} » (${g.title}) : " + st.actions.joinToString(", ") { it + if (it in st.doneActions) " (fait)" else "" } } }
        .let { if (it.isEmpty()) "Aucune action dans les sous-objectifs pour l'instant." else "Actions déjà dans les sous-objectifs : " + it.joinToString(" ; ") + "." }

    /** Les rendez-vous d'un seul jour, à venir. */
    fun datedText(s: State, today: LocalDate): String = s.blocks.filter { it.date >= today.toString() && it.date.isNotEmpty() }.sortedWith(compareBy({ it.date }, { it.time })).take(15)
        .let { if (it.isEmpty()) "" else "Prévu un seul jour : " + it.joinToString(" ; ") { b -> "${LocalDate.parse(b.date).let { d -> DAYS[d.dayOfWeek.value - 1] + " ${d.dayOfMonth}/${d.monthValue}" }} ${b.time} ${b.title}" } + "." }

    /** Tous ses objectifs en une ligne, et la place qui reste : YANIS n'a aucune limite à deviner. */
    fun count(s: State): String = "${s.goals.size} objectif${if (s.goals.size > 1) "s" else ""} : ${s.goals.joinToString(", ") { it.title }}." +
        (MAX_GOALS - s.goals.size).let { if (it > 0) " Il peut encore en ajouter $it, sportifs ou non." else " C'est plein : en retirer un pour en ajouter." }

    fun history(s: State, today: LocalDate): String = (1L..14L).map { today.minusDays(it) }.filter { s.logs.containsKey(it.toString()) }
        .joinToString(" ; ") { d -> s.log(d).let { "$d : ${it.water} verres, ${it.mealCount} repas${if (it.sport) ", séance faite" else ""}" } }

    // ---- JSON ----

    fun toJson(s: State): String = JSONObject()
        .put("v", 3)
        .put("color", s.color)
        .put("goals", JSONArray(s.goals.map { g ->
            JSONObject().put("title", g.title).put("why", g.why).put("plan_b", g.planB).put("due", g.due).put("tips", JSONArray(g.tips)).put("sport", g.sport).put("fit", g.fit).put("label", g.label)
                .put("steps", JSONArray(g.steps.map {
                    JSONObject().put("text", it.text).put("done", it.done).put("actions", JSONArray(it.actions)).put("per_week", it.perWeek).put("time", it.time)
                        .also { o -> if (it.doneActions.isNotEmpty()) o.put("done_actions", JSONArray(it.doneActions)); if (it.fit) o.put("fit", true).put("from", it.from).put("to", it.to) }
                }))
        }))
        .put("blocks", JSONArray(s.blocks.map { JSONObject().put("day", it.day).put("time", it.time).put("title", it.title).put("date", it.date).put("minutes", it.minutes).also { o -> if (it.own) o.put("own", true) } }))
        .put("routines", s.routines)
        .put("logs", JSONObject().also { o ->
            s.logs.forEach { (k, l) ->
                o.put(k, JSONObject().put("water", l.water).put("sleep", l.sleep).put("prep", l.prep).put("sport", l.sport).put("meals", l.meals)
                    .put("move", l.move).put("mood", l.mood).put("energy", l.energy).put("phone", l.phone).put("done", JSONArray(l.done)))
            }
        })
        .put("notes", JSONArray(s.notes.map { JSONObject().put("date", it.date).put("text", it.text) }))
        .put("ideas", JSONArray(s.ideas.map { JSONObject().put("date", it.date).put("text", it.text) }))
        .put("fit", JSONArray(s.fit.map { JSONObject().put("date", it.date).put("time", it.time).put("name", it.name).put("status", it.status).put("minutes", it.minutes) }))
        .put("fit_info", s.fitInfo).put("fit_goal", s.fitGoal).put("fit_hidden", s.fitHidden)
        .put("reminder", JSONObject().put("on", s.reminder.on).put("minutes", s.reminder.minutes)
            .put("days", JSONArray(s.reminder.days.sorted())).put("skip", s.reminder.skip))
        .toString()

    private fun JSONArray?.objects(): List<JSONObject> = this?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()

    fun fromJson(text: String?): State {
        val o = runCatching { JSONObject(text.orEmpty()) }.getOrNull() ?: return State()
        val logs = o.optJSONObject("logs")
        val r = o.optJSONObject("reminder")
        val read = State(
            goals = o.optJSONArray("goals").objects().map { g ->
                Goal(g.optString("title"), g.optString("why"), g.optJSONArray("steps").objects().map {
                    Step(it.optString("text"), it.optBoolean("done"), texts(it.optJSONArray("actions"), MAX_ACTIONS, 90), it.optInt("per_week", 1), it.optString("time", "18:00"),
                        it.optBoolean("fit"), it.optString("from"), it.optString("to"), texts(it.optJSONArray("done_actions"), MAX_ACTIONS, 90))
                }, g.optString("plan_b"), g.optString("due"), texts(g.optJSONArray("tips"), 4, 100),
                    // Avant la version 3, « Développer mes compétences » était pris pour un développé couché.
                    (if (g.has("sport")) g.optBoolean("sport") else true) && (o.optInt("v") >= 3 || g.optBoolean("fit") || looksSport(g.optString("title"))),
                    g.optBoolean("fit"), g.optString("label"))
            },
            blocks = o.optJSONArray("blocks").objects().map { Block(it.optInt("day"), it.optString("time"), it.optString("title"), it.optString("date"), it.optInt("minutes", 60), it.optBoolean("own")) },
            routines = o.optBoolean("routines", true),
            logs = logs?.keys()?.asSequence()?.map { it.toString() }?.toList().orEmpty().sorted().associateWith { k ->
                val l = logs!!.optJSONObject(k) ?: JSONObject()
                Log(l.optInt("water"), l.optString("sleep"), l.optBoolean("prep"), l.optBoolean("sport"), l.optInt("meals"), l.optInt("move"),
                    l.optInt("mood"), l.optInt("energy"), l.optBoolean("phone"), texts(l.optJSONArray("done"), 40, 120))
            },
            notes = o.optJSONArray("notes").objects().map { Note(it.optString("date"), it.optString("text")) },
            ideas = o.optJSONArray("ideas").objects().map { Note(it.optString("date"), it.optString("text")) },
            fit = o.optJSONArray("fit").objects().map { Fit(it.optString("date"), it.optString("time"), it.optString("name"), it.optString("status"), it.optInt("minutes", 60)) },
            fitInfo = o.optString("fit_info"), fitGoal = o.optString("fit_goal"), fitHidden = o.optString("fit_hidden"),
            color = o.optString("color").ifEmpty { "orange" },
            // l'ancien horaire par défaut (19 h) devient 17 h 30, une seule fois
            reminder = if (r == null) Reminder() else Reminder(
                r.optBoolean("on", true), r.optInt("minutes", DEFAULT_CHECK).let { if (!o.has("v") && it == 19 * 60) DEFAULT_CHECK else it },
                r.optJSONArray("days")?.let { a -> (0 until a.length()).map { a.optInt(it) }.toSet() } ?: (1..7).toSet(), r.optString("skip")
            )
        )
        return if (o.optInt("v") >= 3) read else repair(read)
    }

    /** La version 96 a pu donner à un objectif non sportif le titre de l'objectif de Fitness : il revient avec son contenu. */
    private fun repair(s: State): State {
        val mark = "Objectif sportif repris de Fitness ; avant, ici : "
        val n = s.notes.lastOrNull { it.text.startsWith(mark) } ?: return s
        val title = n.text.removePrefix(mark).trim()
        val i = s.goals.indexOfFirst { g -> g.sport && g.steps.any { it.fit } }.takeIf { it >= 0 } ?: s.goals.indexOfFirst { it.sport }
        if (looksSport(title) || title.isEmpty() || i < 0 || s.goals.any { plain(it.title) == plain(title) }) return s
        val g = s.goals[i]
        val back = Goal(title, g.why, g.steps.filterNot { it.fit }, g.planB, tips = g.tips)
        return s.copy(goals = (s.goals.mapIndexed { k, x -> if (k == i) Goal(g.title, steps = g.steps.filter { it.fit }, due = g.due, sport = true) else x } + back).take(MAX_GOALS))
    }
}

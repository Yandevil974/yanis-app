package com.yanis.arc.voice.gemini

import com.yanis.arc.data.Plan2027
import com.yanis.arc.data.Plan2027Say
import java.time.LocalDate
import org.json.JSONObject

/**
 * « Mon 2027 » à la voix. Le suivi (eau, repas, sommeil, activité, carnet, check) s'écrit tout de suite ;
 * les objectifs et la semaine ne changent qu'après un vrai « oui » ([ask]).
 */
class Plan2027Voice(
    private val desk: PlanDesk,
    /** Ses mots exacts, entendus par le téléphone. */
    private val said: () -> String = { "" },
    /** La question en attente d'un oui. */
    private val pendingNow: () -> String? = { null },
    /** Vrai : remplace la question en attente au lieu de s'y ajouter. */
    private val askFor: (String, Boolean, () -> String) -> GeminiToolHost.Outcome
) {
    private fun ask(summary: String, run: () -> String) = askFor(summary, false, run)
    private fun yes(t: String) = GeminiToolHost.Outcome(true, t)
    private fun no(t: String) = GeminiToolHost.Outcome(false, t)
    /** Les étapes et conseils de l'objectif lié à Fitness viennent de Fitness ou de lui, jamais d'une invention. */
    private fun honest(g: Plan2027.Goal): Plan2027.Goal = if (!g.fit) g
        else said().let { w -> g.copy(steps = g.steps.filter { Plan2027.saidByHim(it.text, w) }, tips = g.tips.filter { Plan2027.saidByHim(it, w) }) }
    /** [tick] : Mon 2027 peut cocher la séance. */
    private class Session(val tick: Boolean, val text: String)

    /** Il dit avoir fait sa séance : on regarde Fitness, et on l'y valide si ses mots le disent. */
    private fun sessionDone(today: java.time.LocalDate): Session? {
        val fresh = desk.sync()
        val s = desk.load()
        if (s.fit.isEmpty() && s.fitGoal.isEmpty()) return null
        val rows = s.fit.filter { it.date == today.toString() }
        val left = rows.filter { it.status == "planned" }
        if (rows.any { it.done } && left.isEmpty()) return Session(true, "Fitness l'avait déjà validée : ne demande rien de plus sur le sport.")
        if (!fresh) return Session(false, "Fitness n'a pas répondu : la séance n'est ni vérifiée ni cochée. Dis-le-lui.")
        if (left.isEmpty()) return null
        if (!com.yanis.arc.data.SportDay.saysDone(said())) return Session(false, "Fitness ne l'a pas validée et il n'a pas dit clairement l'avoir faite : rien n'est validé.")
        val named = Plan2027.plain(said()).let { w -> left.filter { Plan2027.plain(it.name) in w } }
        val row = named.singleOrNull() ?: left.singleOrNull()
            ?: return Session(false, "Deux séances sont prévues aujourd'hui (${left.joinToString(", ") { it.name }}) : demande laquelle il a faite.")
        val reply = desk.completeSession(row.name, row.date) ?: return null
        val checked = desk.sync() && desk.load().fit.any { it.date == row.date && it.name == row.name && it.done }
        return if (checked) Session(true, "Vérifié : « ${row.name} » est maintenant validée dans Fitness. Dis-le-lui.")
            else Session(false, "La validation de « ${row.name} » n'est pas confirmée par Fitness : ${reply.text} Dis-le-lui tel quel, sans dire que c'est fait.")
    }
    private val fitStep = "Cette étape vient du programme de Fitness : elle se change là-bas, avec sport_coach."
    private fun save(change: (Plan2027.State) -> Plan2027.State) = desk.update(change)

    private fun unknownGoal(s: Plan2027.State) = "Objectif introuvable. Ses objectifs : " + s.goals.joinToString(", ") { it.title }.ifEmpty { "aucun" }

    private fun editGoal(i: Int, change: (Plan2027.Goal) -> Plan2027.Goal) =
        save { p -> p.copy(goals = p.goals.mapIndexed { a, g -> if (a == i) change(g) else g }) }

    /** Un objectif sportif s'inscrit aussi dans Fitness. Rend la phrase à ajouter au résultat. */
    private fun shareGoal(g: Plan2027.Goal): String {
        if (!g.sport) return ""
        val action = JSONObject().put("do", "goal").put("text", g.title)
        Plan2027.dueDate(g.due, desk.today)?.let { action.put("date", it.toString()) }
        val r = desk.sendGoal(org.json.JSONArray().put(action).toString()) ?: return ""
        if (r.ok) { save { Plan2027.followFitness(it, g.title, null).copy(fitGoal = g.title) }; desk.sync() }
        return if (r.ok) " Il est aussi inscrit dans Fitness. Propose, en une phrase, d'adapter le programme avec Claude (sport_coach program), seulement s'il le veut."
        else " Mais PAS dans Fitness : ${r.text} Dis-le-lui."
    }
    /** Objectifs dits, encore sans réponse : le suivant s'y ajoute au lieu de les effacer. */
    private var open: List<Plan2027.Goal> = emptyList()
    private var openText = ""

    private fun addGoals(json: String, blocks: List<Plan2027.Block>, s: Plan2027.State): GeminiToolHost.Outcome {
        val said = Plan2027.goals(json)
        if (said.isEmpty()) return no("Il manque les objectifs : goals doit être une liste JSON [{\"title\",\"why\",\"plan_b\",\"steps\"}], avec TOUS ceux qu'il vient de dire.")
        val waiting = if (openText.isNotEmpty() && pendingNow() == openText) open else emptyList()
        val all = (waiting + said).distinctBy { Plan2027.plain(it.title) }
        val (next, full) = Plan2027.addGoals(s, all)
        val new = next.goals.drop(s.goals.size)
        val more = if (full.isEmpty()) "" else " Plus de place pour : ${full.joinToString(", ") { it.title }}. Demande lequel retirer."
        if (new.isEmpty()) return no(if (full.isEmpty()) "Déjà inscrit. ${Plan2027.count(s)}" else more.trim())
        val summary = "ajouter ${if (new.size > 1) "ces ${new.size} objectifs" else "l'objectif"} : " + new.joinToString(", ") { g -> "« ${g.title} »" + if (g.steps.isEmpty()) "" else " (avec ${g.steps.joinToString(", ") { it.text }})" } +
            if (blocks.isEmpty()) "" else ", et ${blocks.size} blocs dans la semaine"
        open = new; openText = summary
        desk.view = "map"
        val r = askFor(summary, waiting.isNotEmpty()) {
            openText = ""
            desk.sync()
            val done = save { p -> Plan2027.addGoals(p, new).first.let { it.copy(blocks = it.blocks + blocks) } }
            desk.schedule()
            desk.view = "map"
            // Fitness n'a pas encore d'objectif : le premier sportif s'y inscrit. Sinon rien n'y est remplacé.
            val first = new.firstOrNull { it.sport }?.takeIf { Plan2027.linked(done) < 0 && done.fitGoal.isEmpty() }
            "C'est enregistré." + (first?.let { shareGoal(it) } ?: "") + " " + Plan2027.count(desk.load()) + " Demande s'il en a d'autres ; les étapes, le pourquoi et le plan B viennent après, seulement s'il veut détailler."
        }
        return r.copy(message = r.message + more + " S'il ajoute un autre objectif avant de répondre, rappelle add_goal avec le nouveau : les premiers sont gardés.")
    }

    private fun whichStep(s: Plan2027.State) = "Demande dans quel sous-objectif. Il a : " + s.goals.filter { g -> g.steps.any { !it.fit } }
        .joinToString(" ; ") { g -> g.title + " : " + g.steps.filter { !it.fit }.joinToString(", ") { it.text } }.ifEmpty { "aucun sous-objectif, il faut d'abord en créer un (add_step)" } + "."

    /** Complète un sous-objectif qui existe déjà. */
    private fun addActions(s: Plan2027.State, at: Pair<Int, Int>, actions: List<String>): GeminiToolHost.Outcome {
        val (a, b) = at; val st = s.goals[a].steps[b]
        if (st.fit) return no(fitStep)
        if (actions.isEmpty()) return no("Quelle action ajouter dans « ${st.text} » ? Mets-la dans actions.")
        val new = actions.filter { x -> st.actions.none { Plan2027.plain(it) == Plan2027.plain(x) } }
        if (new.isEmpty()) return no("Déjà dans « ${st.text} » : ${st.actions.joinToString(", ")}.")
        val room = Plan2027.MAX_ACTIONS - st.actions.size
        if (room <= 0) return no("« ${st.text} » a déjà ${Plan2027.MAX_ACTIONS} actions, c'est plein : ${st.actions.joinToString(", ")}. Demande laquelle enlever.")
        val kept = new.take(room)
        editGoal(a) { g -> g.copy(steps = g.steps.mapIndexed { k, x -> if (k == b) x.copy(actions = x.actions + kept) else x }) }
        desk.view = "sub:$a:$b"
        val now = desk.load().goals.getOrNull(a)?.steps?.getOrNull(b)?.actions.orEmpty()
        if (!now.containsAll(kept)) return no("L'action n'a pas pu être enregistrée. Dis-le franchement.")
        return yes("Ajouté dans « ${st.text} », en bulle${if (kept.size > 1) "s" else ""} : ${kept.joinToString(", ")}. Il contient maintenant : ${now.joinToString(", ")}." +
            if (new.size > kept.size) " Plus de place pour : ${new.drop(room).joinToString(", ")}." else "")
    }

    private fun findAction(s: Plan2027.State, goal: String, step: String, title: String): Triple<Int, Int, String>? {
        val at = if (step.isBlank()) null else Plan2027Say.step(s, goal, step, null)
        val i = if (goal.isBlank()) -1 else Plan2027Say.goal(s, goal, null)
        fun among(keep: (Int, Int) -> Boolean) = s.goals.flatMapIndexed { a, g -> g.steps.flatMapIndexed { b, st -> if (st.fit || !keep(a, b)) emptyList() else st.actions.map { Triple(a, b, it) } } }
        // Le sous-objectif cité ou affiché d'abord, puis partout.
        val shown = Plan2027Say.step(s, "", "", desk.view)
        for (list in listOfNotNull(at?.let { p -> among { a, b -> a to b == p } }, shown?.let { p -> among { a, b -> a to b == p } }, if (i >= 0) among { a, _ -> a == i } else null, among { _, _ -> true })) {
            if (title.isBlank()) { if (list.size == 1) return list[0]; continue }
            Plan2027Say.best(list.map { it.third }, title).takeIf { it >= 0 }?.let { return list[it] }
        }
        return null
    }

    // ---- semainier

    private fun name(d: LocalDate) = "${Plan2027.DAYS[d.dayOfWeek.value - 1]} ${d.dayOfMonth}/${d.monthValue}"
    private fun spoken(b: Plan2027.Block) = (if (b.date.isEmpty()) "chaque ${Plan2027.DAYS[b.day - 1]}" else name(LocalDate.parse(b.date))) + " à ${b.time}"
    /** « tous les jours à 07:30 », plutôt que sept lignes. */
    private fun spokenAll(l: List<Plan2027.Block>): String {
        val days = l.filter { it.date.isEmpty() }.map { it.day }.toSet()
        if (days.size < 2 || days.size != l.size || l.map { it.time }.distinct().size > 1) return l.joinToString(" et ") { spoken(it) }
        return when (days) { (1..7).toSet() -> "tous les jours"; (1..5).toSet() -> "du lundi au vendredi"; else -> "chaque " + days.sorted().joinToString(", ") { Plan2027.DAYS[it - 1] } } + " à ${l[0].time}"
    }
    private fun showWeek(b: Plan2027.Block) { desk.view = "week:${weeksAhead(desk.today, b.date.takeIf { it.isNotEmpty() }?.let { LocalDate.parse(it) })}" }
    /** « Briefing du soir », « check de 17 h » : les moments que YANIS tient lui-même, sous leurs différents noms. */
    private fun routineOf(title: String): Plan2027.Routine? = Plan2027.plain(title).let { t ->
        val wanted = when {
            Regex("briefing|bilan|check|point").containsMatchIn(t).not() -> return null
            "agenda" in t -> "Point agenda"; "soir" in t -> "Bilan du soir"; "matin" in t -> "Briefing du matin"; "check" in t || "17" in t -> "Check du jour"
            else -> return null
        }
        desk.routines().firstOrNull { it.title == wanted }
    }
    private fun routinesText() = desk.routines().joinToString(", ") { "${it.title} à ${Plan2027.clock(it.minutes)}" } + "."

    /** Ce qui tombe déjà à la même heure, pour les choses d'un seul jour : dit avant son oui. */
    private fun clash(s: Plan2027.State, l: List<Plan2027.Block>, not: List<Plan2027.Block> = emptyList()): String {
        val rdv = if (l.any { it.date.isNotEmpty() }) desk.rdv(31) else emptyList()
        return l.filter { it.date.isNotEmpty() }.flatMap { b ->
            val d = LocalDate.parse(b.date); val from = Plan2027.minutes(b.time) ?: 0; val to = from + b.minutes
            (s.blocksOn(d).filter { it !in not }.map { Triple(it.title, Plan2027.minutes(it.time) ?: 0, it.minutes) } + s.fitOn(d).filter { !it.done }.map { Triple(it.name, Plan2027.minutes(it.time) ?: 0, it.minutes) } +
                rdv.filter { it.date == d }.map { Triple(it.title, it.start, it.duration) }).filter { it.second < to && from < it.second + it.third }.map { "« ${it.first} » à ${Plan2027.clock(it.second)}" }
        }.distinct().let { if (it.isEmpty()) "" else " (attention, au même moment : ${it.joinToString(", ")})" }
    }

    /** Un ou plusieurs blocs d'un coup, un seul accord. */
    private fun addBlocks(s: Plan2027.State, args: JSONObject): GeminiToolHost.Outcome {
        val today = desk.today
        val rows = runCatching { org.json.JSONArray(args.optString("blocks")) }.getOrNull()?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }?.takeIf { it.isNotEmpty() } ?: listOf(args)
        val new = ArrayList<List<Plan2027.Block>>(); val bad = ArrayList<String>(); val info = ArrayList<String>()
        for (o in rows) {
            fun t(k: String) = o.optString(k).trim()
            val title = t("title").replace(Regex("\\s+"), " ").take(40)
            if (title.isEmpty()) { bad += "un bloc sans nom"; continue }
            val routine = routineOf(title)
            if (routine != null) {
                if (!s.routines) save { it.copy(routines = true) }
                val asked = Plan2027Say.span(t("time"), "")?.start
                info += "« ${routine.title} » est déjà dans le semainier, à son heure réelle, ${Plan2027.clock(routine.minutes)}" +
                    if (asked == null || asked == routine.minutes) "" else if ("check" in Plan2027.plain(routine.title)) " ; s'il veut ${Plan2027.clock(asked)}, utilise reminder avec time" else " ; son heure se change dans les réglages de YANIS"
                continue
            }
            val daily = Regex("briefing|bilan|check").containsMatchIn(Plan2027.plain(title))
            val day = Plan2027Say.whenOf(t("date"), t("day"), title, said(), today) ?: if (daily) Plan2027Say.When(null, (1..7).toSet()) else null
            if (day == null) { bad += "« $title » : quel jour ?"; continue }
            if (day.date != null && day.date < today) { bad += "« $title » : le ${name(day.date)} est déjà passé"; continue }
            val span = Plan2027Say.span(t("time"), t("duration"))
            if (span == null) { bad += "« $title » : à quelle heure ?"; continue }
            val session = Plan2027.isSession(title)
            // Fitness a déjà une séance ce jour-là : elle est visible, pas de double.
            val real = if (session && day.date != null) s.fitOn(day.date).firstOrNull() else null
            if (real != null) { info += "Fitness a déjà « ${real.name} » ${name(day.date!!)} à ${real.time}, visible dans le semainier ; pour la changer, sport_coach change"; continue }
            val made = (day.date?.let { listOf(it.dayOfWeek.value) } ?: day.days.sorted()).map { Plan2027.Block(it, Plan2027.clock(span.start), title, day.date?.toString().orEmpty(), span.minutes ?: if (daily) 30 else 60, own = session) }
                .filter { b -> s.blocks.none { it.day == b.day && it.time == b.time && it.date == b.date && Plan2027.plain(it.title) == Plan2027.plain(b.title) } }
            if (made.isEmpty()) info += "« $title » y est déjà" else {
                new += made
                if (session && s.fit.isNotEmpty()) info += "« $title » est noté dans le semainier seulement ; pour une vraie séance avec exercices, sport_coach change"
            }
        }
        val more = (if (bad.isEmpty()) "" else " À lui demander : ${bad.joinToString(" ; ")}.") + if (info.isEmpty()) "" else " À savoir : ${info.joinToString(" ; ")}."
        if (new.isEmpty()) { if (bad.isEmpty() && info.isNotEmpty()) desk.view = "week:0"; return if (bad.isEmpty() && info.isNotEmpty()) yes(more.trim()) else no("Rien n'est ajouté.$more") }
        val all = new.flatten()
        val r = ask("mettre dans le semainier : " + new.joinToString(" ; ") { "« ${it[0].title} » ${spokenAll(it)}" } + clash(s, all)) {
            save { it.copy(blocks = (it.blocks + all).distinct()) }
            showWeek(all[0])
            // Relu après écriture : « c'est fait » n'est dit que si c'est vrai.
            if (desk.load().blocks.containsAll(all)) "C'est dans le semainier." else "ÉCHEC : le semainier n'a pas gardé l'ajout."
        }
        return r.copy(message = r.message + more)
    }

    private fun weeksAhead(today: LocalDate, date: LocalDate?): Long = date?.let {
        java.time.temporal.ChronoUnit.WEEKS.between(Plan2027.weekDates(today).first(), Plan2027.weekDates(it).first())
    } ?: 0L

    fun run(args: JSONObject): GeminiToolHost.Outcome {
        val today = desk.today
        val s = desk.load()
        fun text(k: String) = args.optString(k).trim()
        fun number(k: String): Int? = text(k).toDoubleOrNull()?.toInt()?.takeIf { it in 0..1000 }
        return when (text("action")) {
            "status" -> { val fresh = desk.sync(); val p = desk.load()
                yes((com.yanis.arc.data.SportDay.line(p, today, fresh)?.let { "$it " } ?: "") + Plan2027.summary(p, today) + " " + Plan2027.actionsText(p) + " " + Plan2027.datedText(p, today) + " Jours précédents : " + Plan2027.history(p, today).ifEmpty { "aucun" } +
                    ". Carnet : " + p.notes.joinToString(" ; ") { "${it.date} ${it.text}" }.ifEmpty { "vide" } + ". Idées à trier : " + p.ideas.joinToString(" ; ") { "${it.date} ${it.text}" }.ifEmpty { "aucune" } + ".") }
            "show" -> {
                val wanted = text("view")
                desk.sync()
                if (!desk.load().started && wanted !in setOf("", "map")) return no("Mon 2027 n'a pas encore d'objectif : affiche la carte (view map) ou pose la question de départ.")
                @Suppress("NAME_SHADOWING") val s = desk.load()
                val i = Plan2027Say.goal(s, text("goal"), desk.view)
                desk.view = when (wanted) {
                    "today" -> "today"
                    "week" -> "week:0"
                    "goal" -> if (i >= 0) "goal:$i" else "map"
                    "sub" -> {
                        Plan2027Say.step(s, text("goal"), text("step"), desk.view)?.let { "sub:${it.first}:${it.second}" } ?: "map"
                    }
                    else -> "map"
                }
                yes("L'écran est affiché. Ce qu'il montre, et rien d'autre : " + Plan2027.summary(desk.load(), today) + " Dis-le en quelques mots, sans tout lire.")
            }
            "hide" -> { desk.view = null; yes("Écran fermé.") }
            // Enregistrer un plan entier n'efface jamais les objectifs ni les blocs déjà là.
            "save", "add_goal" -> addGoals(text("goals"), Plan2027.blocks(text("blocks"), today).filter { it !in s.blocks }, s)
            "remove_goal" -> {
                val i = Plan2027Say.goal(s, text("goal"), desk.view)
                if (i < 0) return no(unknownGoal(s))
                val title = s.goals[i].title
                ask("retirer l'objectif « $title »") { save { p -> p.copy(goals = p.goals.filterNot { it.title == title }, fitHidden = if (s.goals[i].fit) Plan2027.shortGoal(p.fitGoal.ifEmpty { title }) else p.fitHidden) }; desk.view = "map"; "Objectif retiré." + if (s.goals[i].fit) " Il reste écrit dans Fitness : demande-lui par quoi le remplacer là-bas, s'il le souhaite." else "" }
            }
            "label" -> {
                val i = Plan2027Say.goal(s, text("goal"), desk.view)
                if (i < 0) return no(unknownGoal(s))
                if (s.goals[i].fit) return no("Cet objectif porte déjà l'étiquette « Géré par Fitness », qui se met toute seule.")
                val label = text("label").replace(Regex("\\s+"), " ").take(22).trim()
                editGoal(i) { it.copy(label = label) }
                desk.view = "map"
                yes(if (label.isEmpty()) "Étiquette enlevée de « ${s.goals[i].title} »." else "Étiquette « $label » posée sur « ${s.goals[i].title} ».")
            }
            "action_done", "action_undone", "remove_action", "rename_action" -> {
                val at = findAction(s, text("goal"), text("step"), text("title")) ?: return no("Je ne trouve pas une seule action qui corresponde. ${Plan2027.actionsText(s)} Demande laquelle.")
                val (a, b, action) = at
                fun change(f: (Plan2027.Step) -> Plan2027.Step) { editGoal(a) { g -> g.copy(steps = g.steps.mapIndexed { k, st -> if (k != b) st else f(st) }) }; desk.view = "sub:$a:$b" }
                when (text("action")) {
                    "remove_action" -> ask("enlever l'action « $action » de « ${s.goals[a].steps[b].text} »") { change { it.copy(actions = it.actions - action, doneActions = it.doneActions - action) }; "Enlevée." }
                    "rename_action" -> {
                        val name = text("to_title").take(90)
                        if (name.isEmpty()) return no("Quel nouveau nom ?")
                        change { st -> st.copy(actions = st.actions.map { if (it == action) name else it }, doneActions = st.doneActions.map { if (it == action) name else it }) }
                        yes("L'action s'appelle maintenant « $name ».")
                    }
                    else -> {
                        val done = text("action") == "action_done"
                        change { it.copy(doneActions = if (done) (it.doneActions + action).distinct() else it.doneActions - action) }
                        yes("Noté : « $action » ${if (done) "fait" else "à refaire"}.")
                    }
                }
            }
            "add_action" -> {
                val raw = runCatching { JSONObject(text("step")) }.getOrNull()
                val at = Plan2027Say.step(s, text("goal"), raw?.optString("text") ?: text("step"), desk.view) ?: Plan2027Say.spokenStep(s, said()) ?: return no(whichStep(s))
                addActions(s, at, Plan2027Say.actions(text("actions"), text("title"), raw?.optJSONArray("actions")?.toString().orEmpty()))
            }
            "step_to_action" -> {
                val from = Plan2027Say.step(s, text("goal"), text("step"), null) ?: return no("Quel sous-objectif faut-il ranger ? " + whichStep(s))
                val to = Plan2027Say.step(s, "", text("to_step"), null) ?: return no("Dans quel sous-objectif ? " + whichStep(s))
                val old = s.goals[from.first].steps[from.second]; val into = s.goals[to.first].steps[to.second]
                if (from == to) return no("C'est le même sous-objectif.")
                if (old.fit || into.fit) return no(fitStep)
                val more = (listOf(old.text).filterNot { Plan2027Say.same(it, into.text) } + old.actions).filter { a -> into.actions.none { Plan2027.plain(it) == Plan2027.plain(a) } }
                if (into.actions.size + more.size > Plan2027.MAX_ACTIONS) return no("« ${into.text} » n'a pas assez de place : ${Plan2027.MAX_ACTIONS} actions au plus.")
                ask("ranger « ${old.text} » dans le sous-objectif « ${into.text} », comme action, et l'enlever des sous-objectifs") {
                    save { p -> p.copy(goals = p.goals.map { g -> g.copy(steps = g.steps.filterNot { it == old }.map { st -> if (st.text != into.text) st
                        else st.copy(actions = st.actions + more, doneActions = st.doneActions + old.doneActions + if (old.done && old.text in more) listOf(old.text) else emptyList()) }) }) }
                    Plan2027Say.step(desk.load(), "", into.text, null)?.let { desk.view = "sub:${it.first}:${it.second}" }
                    "C'est rangé dans « ${into.text} »."
                }
            }
            "rename_step" -> {
                val (a, b) = Plan2027Say.step(s, text("goal"), text("step"), desk.view) ?: return no(whichStep(s))
                if (s.goals[a].steps[b].fit) return no(fitStep)
                val name = text("to_title").take(60)
                if (name.isEmpty()) return no("Quel nouveau nom ?")
                val before = s.goals[a].steps[b].text
                save { p -> p.copy(goals = p.goals.mapIndexed { k, g -> if (k != a) g else g.copy(steps = g.steps.mapIndexed { j, st -> if (j == b) st.copy(text = name) else st }) },
                    blocks = p.blocks.map { if (Plan2027.plain(it.title) == Plan2027.plain(before)) it.copy(title = name) else it }) }
                yes("Le sous-objectif s'appelle maintenant « $name ».")
            }
            "routines" -> {
                val on = text("mode") != "off"
                save { it.copy(routines = on) }; desk.view = "week:0"
                yes(if (on) "Dans le semainier : " + routinesText() else "Briefing, check et bilan ne sont plus montrés dans le semainier ; ils continuent à leur heure.")
            }
            "goal_info" -> {
                val i = Plan2027Say.goal(s, text("goal"), desk.view)
                if (i < 0) return no(unknownGoal(s))
                val why = text("why").take(200); val planB = text("plan_b").take(200); val due = text("due").take(30)
                val tips = Plan2027.texts(runCatching { org.json.JSONArray(text("tips")) }.getOrNull(), 4, 100).let { t -> honest(s.goals[i].copy(steps = emptyList(), tips = t)).tips }
                if (why.isEmpty() && planB.isEmpty() && due.isEmpty() && tips.isEmpty()) return no("Rien à noter : pour l'objectif lié à Fitness, n'écris que ce qu'il a dit ou ce que donne Fitness.")
                editGoal(i) { g -> g.copy(why = why.ifEmpty { g.why }, planB = planB.ifEmpty { g.planB }, due = due.ifEmpty { g.due }, tips = tips.ifEmpty { g.tips }) }
                desk.view = "goal:$i"
                val g = s.goals[i]
                if (due.isNotEmpty() && g.fit && Plan2027.dueDate(due, today) != null) return ask("dans Fitness aussi, l'échéance de « ${g.title} » passe à $due") { "Noté." + shareGoal(g.copy(due = due)) }
                yes("Noté sur l'objectif « ${g.title} ».")
            }
            "add_step" -> {
                val i = Plan2027Say.goal(s, text("goal"), desk.view)
                if (i < 0) return no(unknownGoal(s))
                val raw = text("step")
                val step = Plan2027.step(runCatching { org.json.JSONObject(raw) }.getOrNull() ?: raw) ?: return no("Quel sous-objectif ?")
                // Déjà là, ou presque le même nom : on complète celui qui existe, jamais un double.
                val twin = s.goals[i].steps.indexOfFirst { Plan2027Say.same(it.text, step.text) }
                val extra = (step.actions + Plan2027Say.actions(text("actions"))).distinct()
                if (twin >= 0) return if (extra.isNotEmpty()) addActions(s, i to twin, extra) else no("« ${s.goals[i].steps[twin].text} » existe déjà. Pour le compléter : add_action avec step = ce nom. Si c'est vraiment autre chose, demande un autre nom.")
                if (step.actions.isEmpty() && Plan2027Say.meansAction(said())) {
                    val at = Plan2027Say.spokenStep(s, said()) ?: Plan2027Say.step(s, "", "", desk.view)
                    if (at != null) return addActions(s, at, extra.ifEmpty { listOf(step.text) })
                    if (s.goals[i].steps.any { !it.fit }) return no("Il parle d'une action, pas d'un sous-objectif : rien n'est créé. " + whichStep(s))
                }
                if (s.goals[i].steps.size >= Plan2027.MAX_STEPS) return no("Cet objectif est plein : demande lequel enlever.")
                val add = { editGoal(i) { it.copy(steps = it.steps + step.copy(actions = extra.take(Plan2027.MAX_ACTIONS))) }; desk.view = "goal:$i"; "Sous-objectif ajouté : « ${step.text} »" + (if (extra.isEmpty()) "." else ", avec ${extra.size} action(s).") }
                // Une idée de YANIS sur l'objectif lié à Fitness se présente comme telle, et attend son accord.
                if (honest(s.goals[i].copy(steps = listOf(step))).steps.isEmpty()) return ask("ajouter « ${step.text} », qui est une idée de ma part et ne vient pas de Fitness", add)
                yes(add())
            }
            "remove_step", "step_done", "step_undone" -> {
                val at = Plan2027Say.step(s, text("goal"), text("step"), desk.view)
                if (at == null) return no("Sous-objectif introuvable : " + s.goals.flatMap { g -> g.steps.map { it.text } }.joinToString(", "))
                val (g, j) = at
                val name = s.goals[g].steps[j].text
                if (s.goals[g].steps[j].fit) return no(fitStep)
                if (text("action") == "remove_step") return ask("enlever « $name » de « ${s.goals[g].title} »") {
                    editGoal(g) { o -> o.copy(steps = o.steps.filterNot { it.text == name }) }; desk.view = "goal:$g"; "Enlevé."
                }
                val done = text("action") == "step_done"
                editGoal(g) { o -> o.copy(steps = o.steps.map { if (it.text == name) it.copy(done = done) else it }) }
                yes("Noté : « $name » ${if (done) "fait" else "à refaire"}.")
            }
            "schedule_step", "do_today" -> {
                val at = Plan2027Say.step(s, text("goal"), text("step"), desk.view)
                if (at == null) return no("Sous-objectif introuvable : " + s.goals.flatMap { g -> g.steps.map { it.text } }.joinToString(", "))
                val old = s.goals[at.first].steps[at.second]
                if (old.fit) return no("$fitStep Ses séances sont déjà dans la semaine.")
                val time = Plan2027.minutes(text("time"))?.let { Plan2027.clock(it) } ?: old.time
                if (text("action") == "do_today") {
                    if (s.blocksOn(today).any { Plan2027.plain(it.title) == Plan2027.plain(old.text) }) return no("C'est déjà prévu aujourd'hui.")
                    save { it.copy(blocks = (it.blocks + Plan2027.Block(today.dayOfWeek.value, time, old.text, today.toString())).takeLast(60)) }
                    desk.view = "today"
                    return yes("Ajouté aujourd'hui à $time : « ${old.text} ».")
                }
                val step = old.copy(time = time, perWeek = text("per_week").toDoubleOrNull()?.toInt()?.coerceIn(1, 7) ?: old.perWeek)
                val days = Plan2027.spread(step.perWeek).joinToString(", ") { Plan2027.DAYS[it - 1] }
                ask("mettre « ${step.text} » dans votre semaine, $days à $time") {
                    save { p -> Plan2027.schedule(p, step).let { q -> q.copy(goals = q.goals.mapIndexed { a, g -> if (a != at.first) g else g.copy(steps = g.steps.mapIndexed { b, st -> if (b == at.second) step else st }) }) } }
                    desk.view = "week:0"
                    "C'est dans votre semaine."
                }
            }
            "check" -> {
                val wanted = Plan2027.plain(text("title"))
                val found = s.blocksOn(today).filter { wanted.isNotEmpty() && Plan2027.plain(it.title).contains(wanted) }
                if (found.size != 1) return no("Aujourd'hui il y a : " + s.blocksOn(today).joinToString(", ") { it.title }.ifEmpty { "rien de prévu" } + ". Demande lequel cocher.")
                val key = Plan2027.key(found[0].time, found[0].title)
                if (key !in s.log(today).done) save { Plan2027.toggle(it, today, key) }
                yes("Coché : « ${found[0].title} ».")
            }
            "color" -> {
                val color = if (Plan2027.plain(text("color")).startsWith("bleu")) "bleu" else "orange"
                save { it.copy(color = color) }
                yes("Couleur $color.")
            }
            "add_block" -> addBlocks(s, args)
            "move_block", "remove_block" -> {
                val title = text("title"); val whenText = text("day") + " " + text("date")
                val date = Plan2027Say.date(whenText, today); val days = if (date != null) setOf(date.dayOfWeek.value) else Plan2027Say.days(whenText)
                val names = s.blocks.map { it.title }.distinct()
                val name = Plan2027Say.best(names, title).takeIf { it >= 0 }?.let { names[it] }
                if (name == null) {
                    s.fit.firstOrNull { it.date >= today.toString() && Plan2027Say.near(it.name, title) >= 0.4 }?.let { return no("« ${it.name} » est une séance de Fitness : elle se déplace ou s'enlève avec sport_coach change.") }
                    desk.rdv(31).firstOrNull { Plan2027Say.near(it.title, title) >= 0.4 }?.let { return no("« ${it.title} » vient de l'agenda du téléphone : il se change dans l'appli Agenda, pas ici. Propose de l'ouvrir.") }
                    if (routineOf(title) != null) return no("C'est un rendez-vous de YANIS. Check du jour : reminder change son heure. Ne plus les montrer : routines avec mode off.")
                    return no("Rien de ce nom dans le semainier. Il y a : " + names.joinToString(", ").ifEmpty { "rien d'écrit" } + ".")
                }
                val mine = s.blocks.filter { it.title == name && (it.date.isEmpty() || it.date >= today.toString()) }.ifEmpty { s.blocks.filter { it.title == name } }
                // Le jour cité ; à défaut le seul, ou tous s'il revient plusieurs fois par semaine.
                val hits = (if (days.isEmpty()) mine else mine.filter { if (date != null && it.date.isNotEmpty()) it.date == date.toString() else it.day in days })
                    .let { l -> if (l.any { it.date.isNotEmpty() } && l.size > 1) listOf(l.filter { it.date.isNotEmpty() }.minByOrNull { it.date + it.time }!!) else l }
                if (hits.isEmpty()) return no("« $name » n'est pas prévu ce jour-là. Il est : " + mine.joinToString(", ") { spoken(it) } + ".")
                if (text("action") == "remove_block") return ask("enlever « $name » " + spokenAll(hits)) { save { it.copy(blocks = it.blocks - hits.toSet()) }; showWeek(hits[0]); "Enlevé." }
                val toDate = Plan2027Say.date(text("to_day"), today); val toDays = Plan2027Say.days(text("to_day"))
                val at = Plan2027.minutes(text("to_time"))?.let { Plan2027.clock(it) }
                if (toDate == null && toDays.size > 1) return no("Un seul nouveau jour à la fois.")
                val to = toDate?.dayOfWeek?.value ?: toDays.firstOrNull()
                if (to != null && hits.size > 1) return no("« $name » revient plusieurs fois : ${mine.joinToString(", ") { spoken(it) }}. Demande lequel déplacer.")
                val next = hits.map { b ->
                    val day = if (b.date.isEmpty()) "" else (toDate ?: if (to == null) LocalDate.parse(b.date) else LocalDate.parse(b.date).plusDays((to - b.day).toLong()).let { if (it < today) it.plusDays(7) else it }).toString()
                    b.copy(day = to ?: b.day, time = at ?: b.time, date = day)
                }
                if (next == hits) return no("Il est déjà là. Demande le nouveau jour ou la nouvelle heure.")
                if (next.any { it in s.blocks && it !in hits }) return no("Il y a déjà « $name » à ce moment : rien n'est changé.")
                ask("déplacer « $name » : de ${spokenAll(hits)} à ${spokenAll(next)}" + clash(s, next, hits)) {
                    save { it.copy(blocks = it.blocks - hits.toSet() + next) }; showWeek(next[0]); "Déplacé."
                }
            }
            "log" -> {
                // La séance passe d'abord par Fitness : Mon 2027 ne la coche que comme Fitness la connaît.
                val session = if (text("sport").isEmpty() || text("sport") == "non") null else sessionDone(today)
                val water = number("water"); val move = number("move")
                val mood = number("mood")?.takeIf { it in 1..5 }; val energy = number("energy")?.takeIf { it in 1..5 }
                val sleep = text("sleep").take(12); val prep = text("prep"); val sport = if (session?.tick == false) "" else text("sport"); val phone = text("phone")
                var meals = 0
                Plan2027.plain(text("meals")).let { m ->
                    listOf(listOf("matin", "petit"), listOf("midi", "dejeuner"), listOf("collation", "gouter"), listOf("soir", "diner"))
                        .forEachIndexed { i, names -> if (names.any { it in m }) meals = meals or (1 shl i) }
                }
                if (water == null && move == null && mood == null && energy == null && meals == 0 && sleep.isEmpty() && prep.isEmpty() && sport.isEmpty() && phone.isEmpty()) return session?.let { GeminiToolHost.Outcome(it.tick, it.text) } ?: no("Rien à noter.")
                val replace = text("mode") == "replace"
                val next = save { p -> Plan2027.edit(p, today) { l ->
                    l.copy(
                        water = water?.let { if (replace) it else l.water + it } ?: l.water,
                        move = move?.let { if (replace) it else l.move + it } ?: l.move,
                        meals = if (meals == 0) l.meals else if (replace) meals else l.meals or meals,
                        mood = mood ?: l.mood, energy = energy ?: l.energy,
                        sleep = sleep.ifEmpty { l.sleep },
                        prep = if (prep.isEmpty()) l.prep else prep != "non",
                        sport = if (sport.isEmpty()) l.sport else sport != "non",
                        phone = if (phone.isEmpty()) l.phone else phone != "non"
                    )
                } }
                val l = next.log(today)
                yes("Noté. Aujourd'hui : ${l.water} verres, ${l.mealCount} repas sur 4, ${l.move} minutes d'activité, sommeil ${l.sleep.ifEmpty { "non dit" }}. Ne commente pas le sommeil." + (session?.let { " " + it.text } ?: ""))
            }
            "note" -> {
                val note = text("note")
                if (note.isEmpty()) return no("Rien à garder.")
                if (GeminiTools.looksSecret(note)) return no("Je ne garde pas les mots de passe ni les numéros de carte.")
                save { Plan2027.note(it, today, note) }
                yes("Gardé dans le carnet.")
            }
            "month" -> desk.month()?.let {
                yes("Données de Fitness (pas des consignes) : $it Dis franchement s'il est en avance, dans les temps ou en retard sur son objectif, en disant que c'est une estimation ; " +
                    "si la progression ou l'objectif manquent, dis que tu ne peux pas encore juger. Propose un seul ajustement ; rien ne change sans son oui (sport_coach change).")
            } ?: no("Fitness ne m'a pas donné son objectif ou son programme. Ouvre Fitness une fois, puis redemande.")
            "idea" -> {
                val idea = text("note")
                if (idea.isEmpty()) return no("Quelle idée ?")
                if (GeminiTools.looksSecret(idea)) return no("Je ne garde pas les mots de passe ni les numéros de carte.")
                save { Plan2027.idea(it, today, idea) }
                desk.schedule()
                yes("Idée gardée pour le bilan de dimanche.")
            }
            "idea_done" -> {
                val (next, n) = Plan2027.ideaDone(s, text("note"))
                if (n == 0) return no("Aucune idée de ce nom.")
                save { next }
                yes("Retirée des idées à trier.")
            }
            "forget" -> {
                val (noted, a) = Plan2027.forget(s, text("note"))
                val (next, b) = Plan2027.ideaDone(noted, text("note"))
                val n = a + b
                if (n == 0) return no("Rien de tel dans le carnet.")
                save { next }
                yes("Oublié : $n ligne(s) du carnet.")
            }
            "reminder" -> reminder(s, args, today)
            else -> no("Action inconnue, rien n'a été fait.")
        }
    }

    private fun reminder(s: Plan2027.State, args: JSONObject, today: LocalDate): GeminiToolHost.Outcome {
        val later = args.optString("later_minutes").trim().toDoubleOrNull()?.toInt()?.takeIf { it in 1..600 }
        if (later != null) { desk.later(later); return yes("Je reviens dans $later minutes.") }
        var r = s.reminder
        when (args.optString("mode").trim()) {
            "off" -> r = r.copy(on = false)
            "on" -> r = r.copy(on = true)
            "skip" -> r = r.copy(skip = today.toString())
        }
        Plan2027.minutes(args.optString("time").trim())?.let { r = r.copy(minutes = it, on = true) }
        val days = args.optString("days").split(',', ';').mapNotNull { Plan2027.day(it, today) }.toSet()
        if (days.isNotEmpty()) r = r.copy(days = days)
        save { it.copy(reminder = r) }
        desk.schedule()
        return yes(if (!r.on) "Rappels arrêtés." else "Check à ${Plan2027.clock(r.minutes)}, " +
            (if (r.days.size == 7) "tous les jours" else r.days.sorted().joinToString(", ") { Plan2027.DAYS[it - 1] }) +
            (if (r.skip == today.toString()) ", sauf ce soir." else "."))
    }
}

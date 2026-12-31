package com.yanis.arc.data

import java.time.LocalDate

/**
 * Comprendre ce que la voix donne pour « Mon 2027 » : jours, dates, heures, durées, et de quel objectif ou sous-objectif il parle.
 * Tout est pur : chaque façon de parler rencontrée est un test. Rien n'est deviné : ce qui n'est pas clair rend null, et on demande.
 */
object Plan2027Say {
    /** [date] : ce jour-là seulement ; sinon [days], chaque semaine. */
    data class When(val date: LocalDate?, val days: Set<Int>)
    data class Span(val start: Int, val minutes: Int?)

    private val MONTHS = listOf("janvier", "fevrier", "mars", "avril", "mai", "juin", "juillet", "aout", "septembre", "octobre", "novembre", "decembre")
    private fun flat(s: String) = Plan2027.plain(s).replace('’', '\'').replace(Regex("\\s+"), " ")

    // ---- quand

    fun date(text: String, today: LocalDate): LocalDate? {
        val t = flat(text)
        fun near(d: Int, m: Int, y: Int?): LocalDate? = runCatching { LocalDate.of(y ?: today.year, m, d).let { if (y == null && it < today) it.plusYears(1) else it } }.getOrNull()
        Regex("(20\\d\\d)-(\\d{1,2})-(\\d{1,2})").find(t)?.destructured?.let { (y, m, d) -> return runCatching { LocalDate.of(y.toInt(), m.toInt(), d.toInt()) }.getOrNull() }
        Regex("\\b(\\d{1,2})[/.](\\d{1,2})(?:[/.](20\\d\\d|\\d\\d))?\\b").find(t)?.destructured?.let { (d, m, y) -> return near(d.toInt(), m.toInt(), y.toIntOrNull()?.let { if (it < 100) 2000 + it else it }) }
        Regex("\\b(\\d{1,2})(?:er)? (${MONTHS.joinToString("|")})(?: (20\\d\\d))?").find(t)?.destructured?.let { (d, m, y) -> return near(d.toInt(), MONTHS.indexOf(m) + 1, y.toIntOrNull()) }
        if (Regex("apres[- ]demain").containsMatchIn(t)) return today.plusDays(2)
        if (Regex("\\bdemain\\b").containsMatchIn(t)) return today.plusDays(1)
        if (Regex("aujourd|\\bce soir\\b|\\bce matin\\b|\\bce midi\\b|\\bcet apres|\\btout a l'heure\\b").containsMatchIn(t)) return today
        Regex("\\bdans (\\d{1,2}) jours?\\b").find(t)?.let { return today.plusDays(it.groupValues[1].toLong()) }
        for ((i, name) in Plan2027.DAYS.withIndex()) if (Regex("\\b(ce|cette) $name\\b|\\b$name (prochain|qui vient|en huit)").containsMatchIn(t))
            return next(i + 1, today, if ("en huit" in t) 7 else 0)
        Regex("^le (\\d{1,2})$").find(t)?.let { m -> val d = m.groupValues[1].toInt()
            return (0L..2L).firstNotNullOfOrNull { k -> runCatching { today.plusMonths(k).withDayOfMonth(d) }.getOrNull()?.takeIf { it >= today } } }
        return null
    }

    /** Le prochain jour de ce nom, aujourd'hui compris. */
    fun next(day: Int, today: LocalDate, more: Int = 0): LocalDate = today.plusDays(((day - today.dayOfWeek.value + 7) % 7 + more).toLong())

    fun days(text: String): Set<Int> {
        val t = flat(text)
        val out = t.substringAfter("sauf", "").let { if (it.isEmpty()) emptySet() else names(it) }
        val on = t.substringBefore("sauf")
        Regex("\\bdu (${Plan2027.DAYS.joinToString("|")}) au (${Plan2027.DAYS.joinToString("|")})").find(on)?.destructured?.let { (a, b) ->
            val x = Plan2027.DAYS.indexOf(a) + 1; val y = Plan2027.DAYS.indexOf(b) + 1
            return (if (x <= y) (x..y).toSet() else ((x..7) + (1..y)).toSet()) - out }
        val base = when {
            Regex("tou(s|t) les (jours|matins|soirs|midis)|chaque (jour|matin|soir|midi)|quotidien|toute la semaine|7 jours|every ?day|tlj").containsMatchIn(on) -> (1..7).toSet()
            Regex("(en|de|la|jours? de) semaine|ouvres?|ouvrables?").containsMatchIn(on) && names(on).isEmpty() -> (1..5).toSet()
            Regex("week[- ]?ends?").containsMatchIn(on) -> setOf(6, 7) + names(on)
            else -> names(on)
        }
        return base - out
    }

    private fun names(t: String): Set<Int> = Plan2027.DAYS.withIndex().filter { (_, n) -> Regex("\\b($n|${n}s|${n.take(3)})\\b").containsMatchIn(t) }.map { it.index + 1 }.toSet()

    private val ONCE = Regex("\\brdv\\b|rendez|dentiste|medecin|docteur|reunion|coiffeur|garage|entretien|visite|notaire|banque|kine|ophtalmo|anniversaire|invitation|restau")

    /** Le jour voulu. Un jour nommé sans « chaque », « tous les » ou « le » est CE jour qui vient, pas toutes les semaines. */
    fun whenOf(dateText: String, dayText: String, title: String, said: String, today: LocalDate): When? {
        (date(dateText, today) ?: date(dayText, today))?.let { return When(it, emptySet()) }
        val d = days("$dayText $dateText")
        if (d.isEmpty()) return null
        if (d.size > 1) return When(null, d)
        val name = Plan2027.DAYS[d.first() - 1]; val words = flat("$dayText $dateText"); val heard = flat(said)
        val weekly = Regex("chaque|tou(s|tes) les|\\b${name}s\\b|hebdo")
        if (weekly.containsMatchIn(words)) return When(null, d)
        if (Regex("(chaque|tou(s|tes) les|\\ble) ${name}s?\\b(?! \\d)|\\b${name}s\\b").containsMatchIn(heard) && !ONCE.containsMatchIn(flat(title))) return When(null, d)
        if (Regex("\\b$name\\b").containsMatchIn(heard) || ONCE.containsMatchIn(flat(title))) return When(next(d.first(), today), emptySet())
        return When(null, d)
    }

    // ---- heure et durée

    private val CLOCK = Regex("\\b(\\d{1,2})\\s*(?:heures?|h|:)(?:\\s*(\\d{2})(?!\\d))?(\\s*et demie?|\\s*et quart|\\s*moins le quart|\\s*moins quart)?")
    private fun clocks(t: String): List<Int> = CLOCK.findAll(t).mapNotNull { m ->
        val h = m.groupValues[1].toInt(); val min = m.groupValues[2].ifEmpty { "0" }.toInt()
        if (h > 23 || min > 59) return@mapNotNull null
        var v = h * 60 + min + m.groupValues[3].let { if ("demi" in it) 30 else if ("moins" in it) -15 else if ("quart" in it) 15 else 0 }
        // « 8 heures du soir », « 3 h de l'après-midi »
        if (h in 1..11 && (Regex("\\bsoir\\b").containsMatchIn(t) && h >= 5 || "apres" in t && h <= 7)) v += 12 * 60
        v.coerceIn(0, 24 * 60 - 1)
    }.toList()

    fun clock(text: String): Int? = flat(text).let { t -> clocks(t).firstOrNull() ?: if (Regex("midi et demi").containsMatchIn(t)) 750 else null }

    /** « 1 h 30 », « 45 min », « 90 », « une heure ». */
    fun length(text: String): Int? {
        val t = flat(text).replace("une heure", "1 h").replace("deux heures", "2 h").replace("une demi-heure", "30").replace("demi-heure", "30")
        Regex("^(\\d{1,2})\\s*(?:heures?|h|:)(?:\\s*(\\d{1,2}))?(\\s*et demie?)?").find(t)?.let { m -> return (m.groupValues[1].toInt() * 60 + (m.groupValues[2].toIntOrNull() ?: 0) + if (m.groupValues[3].isEmpty()) 0 else 30).takeIf { it in 5..1_440 } }
        return Regex("^(\\d{1,3})(\\.0)?\\s*(min|mn|$)").find(t)?.groupValues?.get(1)?.toInt()?.takeIf { it in 5..720 }
    }

    /** Heure de début, et durée si « de 14 h à 15 h 30 » ou une durée est donnée. */
    fun span(time: String, duration: String): Span? {
        val all = clocks(flat(time))
        val start = all.firstOrNull() ?: Plan2027.minutes(time) ?: return null
        return Span(start, length(duration) ?: all.getOrNull(1)?.let { it - start }?.takeIf { it in 5..720 })
    }

    // ---- de quoi il parle

    private val SMALL = setOf("avec", "dans", "pour", "plus", "mon", "mes", "une", "des", "les", "faire", "chaque", "tous", "jour", "jours")
    private fun roots(s: String): Set<String> = Plan2027.plain(s).split(Regex("[^a-z0-9]+")).filter { (it.length >= 3 || it.any(Char::isDigit)) && it !in SMALL }.map { it.take(5) }.toSet()

    /** De 0 à 1 : à quel point deux noms disent la même chose. */
    fun near(a: String, b: String): Double {
        val x = Plan2027.plain(a); val y = Plan2027.plain(b)
        if (x.isEmpty() || y.isEmpty()) return 0.0
        if (x == y) return 1.0
        val r = roots(a); val q = roots(b)
        if (r.isEmpty() || q.isEmpty()) return 0.0
        return (r intersect q).size.toDouble() / maxOf(r.size, q.size)
    }
    fun same(a: String, b: String) = near(a, b) >= 0.75

    /** Le seul qui corresponde : le nom exact, puis un nom contenu dans l'autre, puis le plus proche s'il se détache. */
    fun best(names: List<String>, wanted: String): Int {
        val w = Plan2027.plain(wanted)
        if (w.isEmpty()) return -1
        names.indexOfFirst { Plan2027.plain(it) == w }.takeIf { it >= 0 }?.let { return it }
        if (w.length >= 3) names.indices.filter { w in Plan2027.plain(names[it]) || Plan2027.plain(names[it]).let { n -> n.length >= 4 && n in w } }.let { if (it.size == 1) return it[0] }
        val scores = names.map { near(it, wanted) }
        val top = scores.maxOrNull() ?: return -1
        return if (top >= 0.4 && scores.count { it >= top - 0.01 } == 1) scores.indexOf(top) else -1
    }

    /** L'objectif cité ; sans nom : celui qui est à l'écran, ou le seul. */
    fun goal(s: Plan2027.State, text: String, view: String?): Int {
        if (text.isBlank()) return shown(s, view)?.first ?: if (s.goals.size == 1) 0 else -1
        return best(s.goals.map { it.title }, text)
    }

    private fun shown(s: Plan2027.State, view: String?): Pair<Int, Int>? {
        val p = view.orEmpty().split(':')
        val i = p.getOrNull(1)?.toIntOrNull()?.takeIf { (p[0] == "goal" || p[0] == "sub") && it in s.goals.indices } ?: return null
        return i to (p.getOrNull(2)?.toIntOrNull()?.takeIf { p[0] == "sub" && it in s.goals[i].steps.indices } ?: -1)
    }

    /** Le sous-objectif cité (nom ou numéro) ; sans nom : celui qui est à l'écran. */
    fun step(s: Plan2027.State, goal: String, step: String, view: String?): Pair<Int, Int>? {
        if (step.isBlank()) return shown(s, view)?.takeIf { it.second >= 0 && (goal.isBlank() || it.first == best(s.goals.map { g -> g.title }, goal)) }
        val i = goal(s, goal, view)
        step.trim().toIntOrNull()?.let { n -> return if (i >= 0 && n - 1 in s.goals[i].steps.indices) i to n - 1 else null }
        if (i >= 0) best(s.goals[i].steps.map { it.text }, step).takeIf { it >= 0 }?.let { return i to it }
        // Le nom de l'objectif manque, ou n'est pas le bon : le sous-objectif seul peut suffire.
        val all = s.goals.flatMapIndexed { a, g -> g.steps.indices.map { b -> a to b } }
        return best(all.map { (a, b) -> s.goals[a].steps[b].text }, step).takeIf { it >= 0 }?.let { all[it] }
    }

    /** Un sous-objectif dont il vient de dire le nom. */
    fun spokenStep(s: Plan2027.State, said: String): Pair<Int, Int>? {
        val heard = roots(said)
        val hits = s.goals.flatMapIndexed { a, g -> g.steps.withIndex().filter { (_, st) -> !st.fit && roots(st.text).let { it.isNotEmpty() && heard.containsAll(it) } }.map { (b, _) -> a to b } }
        return hits.maxByOrNull { (a, b) -> roots(s.goals[a].steps[b].text).size }?.takeIf { top -> hits.count { (a, b) -> roots(s.goals[a].steps[b].text).size == roots(s.goals[top.first].steps[top.second].text).size } == 1 }
    }

    /** Il a parlé d'une action ou d'une bulle, pas d'un nouveau sous-objectif. */
    fun meansAction(said: String): Boolean = flat(said).let { t ->
        Regex("\\bactions?\\b|\\bbulles?\\b").containsMatchIn(t) &&
            !Regex("(nouve\\w*|autres?|(r?ajout\\w*|cree\\w*|mets?|mettre) (moi )?(un|une|des|deux|trois|le|comme)?) ?(nouve\\w* )?sous[- ]objectifs?").containsMatchIn(t) }

    /** Les actions données : liste JSON, ou texte séparé par des points-virgules ou des retours à la ligne. */
    fun actions(vararg texts: String): List<String> = texts.flatMap { t ->
        runCatching { Plan2027.texts(org.json.JSONArray(t.trim()), 12, 90) }.getOrNull() ?: t.split(';', '\n').map { it.trim().take(90) }.filter { it.isNotEmpty() }
    }.distinctBy { Plan2027.plain(it) }
}

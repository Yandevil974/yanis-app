package com.yanis.arc.data

import android.content.Context
import com.yanis.arc.voice.gemini.GeminiTools
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject

/**
 * Le portrait : ce qu'il a DIT de lui, ce que YANIS a REMARQUÉ et qu'il a confirmé, et ce qui n'est encore que SUPPOSÉ.
 * Une supposition ne devient jamais un fait sans son oui ; refusée, elle ne revient pas.
 * Tout peut y entrer, sauf banque et codes ; l'intime (santé, argent, religion, politique) seulement s'il le dit lui-même, jamais deviné. Rangé sur le téléphone. Logique pure testable, sauf la fin.
 */
object Portrait {
    enum class Kind(val word: String) { HABIT("Ses habitudes"), TASTE("Ses goûts"), MATTERS("Ce qui compte pour lui"), WAY("Sa façon de faire"), PEOPLE("Ses proches"), CHARACTER("Son caractère") }
    /** [key] : d'où vient une remarque du téléphone, vide si c'est lui qui l'a dit. */
    data class Trait(val kind: Kind, val text: String, val date: String, val key: String = "")
    data class Guess(val key: String, val kind: Kind, val text: String, val proof: String, val asked: Int = 0)
    data class State(
        val traits: List<Trait> = emptyList(), val guesses: List<Guess> = emptyList(),
        /** Suppositions refusées et sujets déjà abordés : plus jamais redemandés. */
        val refused: Set<String> = emptySet(), val themes: Map<String, Int> = emptyMap(),
        val askedAt: Long = 0L, val quiet: Boolean = false,
        /** Séances déjà vues, date → état ; et jours d'où une séance a été déplacée. */
        val seen: Map<String, String> = emptyMap(), val moved: List<String> = emptyList(),
        /** Sujet de la dernière question, tant qu'elle peut encore recevoir sa réponse. */
        val open: String = ""
    )

    private const val MAX_TRAITS = 120
    private const val MAX_GUESSES = 12
    const val PAUSE_MS = 8 * 3_600_000L
    private const val TRIES = 2
    private const val THEME_TRIES = 3
    private const val ANSWERED = 9
    private const val ANSWER_MS = 10 * 60_000L

    fun kind(s: String): Kind = when (Plan2027.plain(s).trim()) {
        "habit", "habitude", "habitudes" -> Kind.HABIT
        "taste", "gout", "gouts" -> Kind.TASTE
        "people", "proche", "proches" -> Kind.PEOPLE
        "way", "facon" -> Kind.WAY
        "character", "caractere", "personnalite" -> Kind.CHARACTER
        else -> Kind.MATTERS
    }

    private val INTIMATE = Regex("\\b(sante|malad\\w*|medic\\w*|medec\\w*|traitement|douleurs?|mal (au|aux|a la)|bless\\w*|genoux?|sommeil|dorm\\w*|dors|dort|insomni\\w*|fatigu\\w*|deprim\\w*|depress\\w*|allergi\\w*|handicap\\w*|handisport|religi\\w*|politiq\\w*|salaires?|dettes?)\\b")
    private val OFF = Regex("\\b((compte|carte|code|identifiants?|coordonnees) bancaires?|carte bleue|codes? (d acces|de (la |ma )?(carte|porte|alarme|telephone)))\\b")
    /** Intime, ou remis à plus tard (Handisport, appli à part) : retenu s'il le dit, mais jamais deviné par le téléphone, ni point de départ d'une proposition. */
    fun intimate(text: String): Boolean = INTIMATE.containsMatchIn(Plan2027.plain(text))
    /** Banque et codes n'entrent jamais dans le portrait. */
    fun offLimits(text: String): Boolean = OFF.containsMatchIn(Plan2027.plain(text).replace(Regex("[^a-z0-9]+"), " ")) || GeminiTools.looksSecret(text)

    private fun clean(s: String, max: Int = 160) = s.replace(Regex("[\\[\\]«»\\s]+"), " ").trim().take(max)
    private val EMPTY = setOf("avec", "dans", "pour", "plus", "tres", "tout", "toute", "tous", "mais", "elle", "elles", "leur", "sont", "etre", "avoir", "fait", "faire", "aussi", "bien", "comme", "quand",
        "monsieur", "yanis", "prefere", "aime", "souvent", "toujours", "jamais", "vous", "votre", "vos")
    private fun roots(s: String): Set<String> = Plan2027.plain(s).split(Regex("[^a-z0-9]+")).filter { it.length >= 4 && it !in EMPTY || it.any(Char::isDigit) }.map { it.take(5) }.toSet()
    private fun same(a: String, b: String): Boolean {
        val x = roots(a); val y = roots(b)
        if (x.isEmpty() || y.isEmpty()) return Plan2027.plain(a) == Plan2027.plain(b)
        return (x intersect y).size * 10 >= maxOf(x.size, y.size) * 7
    }

    /** Vrai si la phrase notée s'appuie sur ce qu'il vient vraiment de dire, d'après la transcription du téléphone. */
    fun grounded(text: String, heard: String): Boolean {
        val r = roots(text); if (r.isEmpty()) return false
        val n = (r intersect roots(heard)).size
        // Un seul mot en commun ne prouve rien sur une phrase longue : « le matin » ne dit pas ce qu'il fait le matin.
        return n * 3 >= r.size
    }

    /** Il dit maintenant l'inverse : « n'aime plus le café » remplace « aime le café », au lieu de vivre à côté. */
    private val NOT = Regex("\\b(n|ne|pas|plus|jamais|deteste\\w*|horreur|supporte pas|evite\\w*)\\b")
    private fun opposite(a: String, b: String): Boolean {
        fun core(t: String) = roots(Plan2027.plain(t).replace(Regex("\\b(deteste\\w*|adore\\w*|aime\\w*|horreur|supporte\\w*|evite\\w*|il a dit)\\b"), " "))
        val x = core(a); val y = core(b)
        return x.isNotEmpty() && x == y && NOT.containsMatchIn(Plan2027.plain(a)) != NOT.containsMatchIn(Plan2027.plain(b))
    }

    /** Les sujets de sa vie, pour rapprocher ce qu'il dit de ce qu'on sait, même sans mot commun. */
    private val TOPICS = listOf(
        "mang\\w*|repas|diner\\w*|dejeun\\w*|restau\\w*|resto|cuisin\\w*|recette\\w*|plat\\w*|cafe|the|dessert\\w*|viande|poisson|legume\\w*|faim",
        "musique\\w*|chanson\\w*|ecout\\w*|playlist\\w*|concert\\w*|album\\w*|rap|rock|jazz|spotify",
        "film\\w*|serie tele|series|cinema|netflix|jeux?|console|regarder",
        "voyag\\w*|vacances|partir|avion|hotel|plage|destination\\w*|sejour\\w*",
        "travail\\w*|boulot|collegue\\w*|reunion\\w*|metier|client\\w*|patron",
        "projets?|appli|application\\w*|creer|coder|developp\\w*|idee\\w*|lancer",
        "famille|femme|mari|mere|pere|parents|soeur|frere|fils|fille|enfants?|cousin\\w*|compagne|compagnon",
        "amis?|amies?|copains?|potes?|soiree\\w*|inviter",
        "entrain\\w*|sport\\w*|muscu\\w*|seance\\w*|courir|course|velo|piscine|nager",
        "week ?end\\w*|samedi|dimanche|temps libre|loisir\\w*|sortie\\w*|sortir",
        "achet\\w*|achat\\w*|cadeau\\w*|prix|comparer|choisir|decid\\w*|hesit\\w*",
        "organis\\w*|planning|agenda|semaine|rappel\\w*|rendez ?vous").map { Regex("\\b($it)\\b") }
    private fun topics(t: String): Set<Int> = Plan2027.plain(t).replace(Regex("[^a-z0-9]+"), " ").let { p -> TOPICS.indices.filter { TOPICS[it].containsMatchIn(p) }.toSet() }

    /** Ses traits qui touchent à ce dont il parle, les plus proches d'abord, puis les plus récents. */
    fun relevant(s: State, words: String, max: Int = 4): List<Trait> {
        val r = roots(words); val t = topics(words)
        if (r.isEmpty() && t.isEmpty()) return emptyList()
        return s.traits.withIndex().map { (i, x) -> Triple(x, (roots(x.text) intersect r).size * 2 + (topics(x.text) intersect t).size, i) }
            .filter { it.second > 0 }.sortedWith(compareBy({ -it.second }, { -it.third })).take(max).map { it.first }
    }

    fun add(s: State, t: Trait): State {
        val text = clean(t.text)
        if (text.isEmpty() || offLimits(t.text)) return s
        return s.copy(traits = (s.traits.filterNot { same(it.text, text) || opposite(it.text, text) } + t.copy(text = text)).takeLast(MAX_TRAITS),
            guesses = s.guesses.filterNot { same(it.text, text) })
    }

    /** Noté juste après une question : ce sujet a sa réponse, il ne sera plus redemandé. */
    fun answered(s: State, now: Long): State = if (s.open.isEmpty() || now - s.askedAt > ANSWER_MS) s else s.copy(themes = s.themes + (s.open to ANSWERED), open = "")

    fun suppose(s: State, g: Guess): State {
        val text = clean(g.text)
        if (text.isEmpty() || offLimits(g.text) || offLimits(g.proof) || intimate(g.text) || intimate(g.proof) || g.key in s.refused || s.traits.any { it.key == g.key && g.key.isNotEmpty() || same(it.text, text) }) return s
        if (s.guesses.any { it.key == g.key || same(it.text, text) } || s.guesses.size >= MAX_GUESSES) return s
        return s.copy(guesses = s.guesses + g.copy(text = text, proof = clean(g.proof)))
    }

    private fun find(s: State, which: String): Guess? = s.guesses.firstOrNull { it.key == which.trim() } ?: s.guesses.filter { it.asked > 0 }.let { a ->
        a.firstOrNull { same(it.text, which) } ?: a.singleOrNull() }

    /** Son oui : la supposition devient un trait. Seulement si elle lui a été posée. */
    fun confirm(s: State, which: String, today: String): Pair<State, String?> {
        val g = find(s, which)?.takeIf { it.asked > 0 } ?: return s to null
        return add(s.copy(guesses = s.guesses - g), Trait(g.kind, g.text, today, g.key)) to g.text
    }

    fun refuse(s: State, which: String): Pair<State, String?> {
        val g = find(s, which) ?: return s to null
        return s.copy(guesses = s.guesses - g, refused = s.refused + g.key) to g.text
    }

    /** « Oublie ça », « c'est faux » : tout ce qui parle du sujet part, et la remarque du téléphone ne revient pas. */
    fun forget(s: State, topic: String): Pair<State, List<String>> {
        val needle = Plan2027.plain(topic).trim(); val r = roots(topic)
        if (needle.length < 3) return s to emptyList()
        fun hit(text: String) = needle in Plan2027.plain(text) || r.isNotEmpty() && roots(text).containsAll(r) || same(text, topic)
        val t = s.traits.filter { hit(it.text) }; val g = s.guesses.filter { hit(it.text) }
        return s.copy(traits = s.traits - t.toSet(), guesses = s.guesses - g.toSet(),
            refused = s.refused + t.map { it.key }.filter { it.isNotEmpty() } + g.map { it.key }) to (t.map { it.text } + g.map { it.text })
    }

    // ---- ce que le téléphone remarque seul

    /** Compare les séances de Fitness à celles déjà vues : états, et une séance passée d'un jour à l'autre. */
    fun watch(s: State, fit: List<Plan2027.Fit>, today: LocalDate): State {
        val real = fit.filter { !offLimits(it.name) && !intimate(it.name) }
        val now = real.associate { it.date to "${it.status}|${it.name}" }
        // Une seule séance qui change de jour : c'est un déplacement. Plusieurs à la fois : c'est un nouveau programme.
        // Au-delà de la dernière date déjà connue, une séance est seulement nouvelle.
        val horizon = s.seen.keys.maxOrNull().orEmpty()
        val gone = s.seen.filter { (d, v) -> v.startsWith("planned|") && d !in now && d >= today.minusDays(1).toString() }
        val fresh = now.filter { (d, _) -> d !in s.seen && d >= today.toString() && d <= horizon }
        val from = gone.entries.singleOrNull()?.takeIf { g -> fresh.any { it.value.substringAfter('|') == g.value.substringAfter('|') } && fresh.size == 1 }?.key
        val limit = today.minusDays(60).toString()
        return s.copy(seen = (s.seen.filterKeys { it < today.toString() } + now).filterKeys { it >= limit },
            moved = (s.moved + listOfNotNull(from)).filter { it >= limit }.takeLast(40))
    }

    private fun weekday(date: String): Int? = runCatching { LocalDate.parse(date).dayOfWeek.value }.getOrNull()

    /** Remarques assez solides pour être posées en question ; jamais retenues sans son oui. */
    fun remarks(s: State, asks: Map<String, List<Pair<String, Int>>>, repeated: Map<String, Int>, today: LocalDate): List<Guess> {
        val out = ArrayList<Guess>()
        val past = s.seen.filterKeys { it < today.toString() }
        for (d in 1..7) {
            val of = past.filterKeys { weekday(it) == d }.values
            val missed = of.count { it.startsWith("missed|") || it.startsWith("planned|") }
            val day = Plan2027.DAYS[d - 1]
            if (missed >= 3 && missed * 2 > of.size) out += Guess("miss-$d", Kind.HABIT, "Le $day n'est pas un bon jour pour s'entraîner", "$missed séances du $day non faites sur ${of.size}")
            val done = of.count { it.startsWith("completed|") || it.startsWith("partial|") }
            if (done >= 4 && done * 10 >= of.size * 9) out += Guess("good-$d", Kind.HABIT, "Le $day est son jour d'entraînement le plus sûr", "$done séances du $day faites sur ${of.size}")
            val moves = s.moved.count { weekday(it) == d }
            if (moves >= 3) out += Guess("move-$d", Kind.HABIT, "La séance du $day est souvent à déplacer", "déplacée $moves fois")
        }
        for ((label, hits) in asks) {
            if (label.isBlank() || offLimits(label) || intimate(label)) continue
            // Le créneau de deux heures où il le demande le plus, sur des jours différents.
            val best = hits.map { it.second }.distinct().map { m -> hits.filter { it.second in m..m + 120 } }.maxByOrNull { w -> w.map { it.first }.distinct().size } ?: continue
            val days = best.map { it.first }.distinct().size
            if (days >= 5 && days * 3 >= hits.map { it.first }.distinct().size * 2) {
                val from = best.minOf { it.second } / 60; val to = best.maxOf { it.second } / 60 + 1
                out += Guess("hour-$label", Kind.HABIT, "D'habitude, entre $from h et $to h : $label", "demandé $days jours différents à ces heures")
            }
        }
        for ((text, n) in repeated) if (n >= 4 && !offLimits(text) && !intimate(text)) out += Guess("again-$text", Kind.WAY, "Repousse souvent ceci : $text", "rappel posé $n fois en deux semaines")
        return out
    }

    // ---- une question de temps en temps

    /** Sujets à découvrir, deux par jour au plus. Le sens seulement : les mots sont ceux de la voix. */
    val THEMES = linkedMapOf(
        "moment" to "à quel moment de la journée il préfère qu'on lui propose des choses, et quand il faut le laisser tranquille",
        "important" to "ce qui compte le plus pour lui en ce moment, en dehors du sport",
        "franchise" to "comment il aime qu'on lui dise qu'il se trompe : direct ou en douceur",
        "motivation" to "ce qui le fait vraiment avancer : un défi, un résultat visible, quelqu'un qui le pousse, ou qu'on le laisse faire",
        "humour" to "ce qui le fait rire, et s'il aime qu'on le taquine",
        "soutien" to "ce qui l'aide quand quelque chose ne marche pas : des solutions, de l'écoute ou du calme",
        "valeurs" to "ce qu'il ne supporte pas chez les autres, et ce qu'il respecte le plus",
        "journee" to "à quoi ressemble pour lui une bonne journée",
        "proches" to "qui sont les personnes à ne jamais faire attendre",
        "corvee" to "ce qu'il a tendance à remettre à plus tard et sur quoi il aimerait être poussé",
        "plaisir" to "ce qu'il aime faire quand il a une heure devant lui",
        "decision" to "comment il décide : vite, ou en ayant tout comparé",
        "travail" to "ce qu'il aime et ce qui lui pèse dans son travail",
        "projets" to "le projet personnel qui lui tient le plus à cœur en ce moment, et pourquoi",
        "voyages" to "ses voyages : où il aime aller et ce qui lui complique la vie quand il part",
        "famille" to "qui compte dans sa famille et les dates qu'il ne veut pas oublier",
        "amis" to "avec qui il aime passer du temps, et ce qu'ils font",
        "musique" to "ce qu'il écoute, et selon quels moments",
        "table" to "ce qu'il aime manger et ce qu'il ne veut pas voir dans son assiette",
        "ecrans" to "les films, séries ou jeux qui lui plaisent",
        "apprendre" to "ce qu'il aimerait apprendre un jour",
        "weekend" to "à quoi ressemble un week-end réussi pour lui",
        "matins" to "comment il aime démarrer sa journée",
        "agacement" to "ce qui l'agace le plus au quotidien",
        "fierte" to "ce dont il est le plus fier récemment",
        "organisation" to "comment il s'organise : de tête, sur papier ou avec des rappels"
    )

    data class Question(val state: State, val say: String)

    fun question(s: State, now: Long): Question? {
        if (s.quiet || now - s.askedAt < PAUSE_MS) return null
        val head = "[SYSTÈME] Moment calme, pour mieux le connaître. UNE seule question courte, avec tes propres mots, sans annoncer que c'est une question ; s'il parle d'autre chose, suis-le et n'insiste pas. "
        s.guesses.filter { it.asked < TRIES }.minByOrNull { it.asked }?.let { g ->
            return Question(s.copy(askedAt = now, guesses = s.guesses.map { if (it == g) it.copy(asked = it.asked + 1) else it }),
                head + "Tu as remarqué : ${g.text} (${g.proof}). Dis-lui ce que tu as remarqué et demande si c'est bien ça, de façon qu'un oui veuille dire que tu as raison. Il confirme = portrait confirm, il dément = portrait refuse, avec which = ${g.key} ; il nuance = portrait refuse puis add avec ses mots.")
        }
        // Les sujets jamais abordés d'abord ; un sujet resté sans réponse revient après tous les autres, trois fois au plus.
        val (id, about) = THEMES.entries.filter { (s.themes[it.key] ?: 0) < THEME_TRIES }.minByOrNull { s.themes[it.key] ?: 0 } ?: return null
        return Question(s.copy(askedAt = now, themes = s.themes + (id to (s.themes[id] ?: 0) + 1), open = id), head + "Tu aimerais savoir $about. S'il répond = portrait add, avec ses mots.")
    }

    // ---- textes

    private fun lines(s: State): String = Kind.values().mapNotNull { k ->
        s.traits.filter { it.kind == k }.takeIf { it.isNotEmpty() }?.let { "${k.word} : " + it.joinToString(" ; ") { t -> t.text + if (t.key.isEmpty()) "" else " (remarqué, confirmé par lui)" } } }.joinToString(". ")

    /** Pour la consigne : par morceaux courts, les suppositions à part. */
    fun notes(s: State): List<String> {
        val out = ArrayList<String>()
        Kind.values().forEach { k -> recent(s, k, 1_700).takeIf { it.isNotEmpty() }?.let { l -> out += "Portrait, ${k.word.lowercase()}, le plus récent d'abord : " + l.joinToString(" ; ") } }
        s.guesses.takeLast(5).takeIf { it.isNotEmpty() }?.let { g -> out += "Portrait, seulement SUPPOSÉ, à ne jamais affirmer : " + g.joinToString(" ; ") { "${it.text} (which = ${it.key})" } }
        return out
    }

    /** Les derniers traits d'un genre qui tiennent dans [max] lettres : ce qu'il vient d'apprendre ne tombe jamais. */
    private fun recent(s: State, k: Kind, max: Int): List<String> { var left = max; return s.traits.filter { it.kind == k }.asReversed().takeWhile { left -= it.text.length + 3; left >= 0 }.map { it.text } }

    /** En court, pour le secours : les derniers traits de chaque genre, sans que l'un prenne la place des autres. */
    fun brief(s: State, perKind: Int = 220): String = Kind.values().mapNotNull { k ->
        recent(s, k, perKind).takeIf { it.isNotEmpty() }?.let { l -> "${k.word} : " + l.joinToString(" ; ") }
    }.joinToString(". ")

    /** Ses traits utiles au moment de répondre, selon l'outil qui vient d'être lu : s'adapter ne dépend plus de la seule mémoire du modèle. */
    fun hint(s: State, tool: String, words: String = ""): String? {
        val near = relevant(s, words)
        val kinds = when (tool) {
            GeminiTools.MEAL_PLAN -> setOf(Kind.TASTE)
            GeminiTools.SITUATION, GeminiTools.AGENDA_FREE, GeminiTools.INITIATIVE, GeminiTools.MORNING_BRIEF -> setOf(Kind.HABIT, Kind.WAY, Kind.MATTERS, Kind.CHARACTER)
            GeminiTools.THINK_HARD -> setOf(Kind.WAY, Kind.MATTERS, Kind.TASTE, Kind.CHARACTER)
            else -> emptySet()
        }
        return (near + s.traits.filter { it.kind in kinds }.takeLast(6)).distinct().take(6).takeIf { it.isNotEmpty() }?.joinToString(" ; ") { it.text }?.take(700)
    }

    fun read(s: State, remembered: List<String>): String {
        val sure = lines(s)
        return listOfNotNull(
            if (sure.isEmpty()) "Portrait : encore vide, il se remplit en parlant." else "Portrait, sûr : $sure.",
            s.guesses.takeIf { it.isNotEmpty() }?.let { g -> "Seulement supposé, à dire comme tel : " + g.joinToString(" ; ") { "${it.text} (${it.proof})" } + "." },
            remembered.takeIf { it.isNotEmpty() }?.let { "Ce qu'il a demandé de retenir : ${it.joinToString(" ; ")}." },
            "Raconte-le simplement, sans tout réciter, et propose de corriger ce qui est faux."
        ).joinToString(" ")
    }

    // ---- sauvegarde
    fun toJson(s: State): String = JSONObject()
        .put("traits", JSONArray(s.traits.map { JSONObject().put("k", it.kind.name).put("t", it.text).put("d", it.date).put("y", it.key) }))
        .put("guesses", JSONArray(s.guesses.map { JSONObject().put("y", it.key).put("k", it.kind.name).put("t", it.text).put("p", it.proof).put("n", it.asked) }))
        .put("refused", JSONArray(s.refused.toList())).put("themes", JSONObject().also { j -> s.themes.forEach { (k, v) -> j.put(k, v) } })
        .put("askedAt", s.askedAt).put("open", s.open).put("quiet", s.quiet).put("moved", JSONArray(s.moved))
        .put("seen", JSONObject().also { j -> s.seen.forEach { (k, v) -> j.put(k, v) } }).toString()

    private fun rows(a: JSONArray?) = (0 until (a?.length() ?: 0)).mapNotNull { a?.optJSONObject(it) }
    private fun words(a: JSONArray?) = (0 until (a?.length() ?: 0)).mapNotNull { a?.optString(it) }
    private fun kindOf(s: String) = Kind.values().firstOrNull { it.name == s } ?: Kind.MATTERS

    fun parse(json: String?): State = runCatching {
        val o = JSONObject(json ?: "{}")
        val themes = o.optJSONObject("themes") ?: JSONObject(); val seen = o.optJSONObject("seen") ?: JSONObject()
        State(rows(o.optJSONArray("traits")).map { Trait(kindOf(it.optString("k")), it.optString("t"), it.optString("d"), it.optString("y")) },
            rows(o.optJSONArray("guesses")).map { Guess(it.optString("y"), kindOf(it.optString("k")), it.optString("t"), it.optString("p"), it.optInt("n")) },
            words(o.optJSONArray("refused")).toSet(), themes.keys().asSequence().associateWith { themes.optInt(it) },
            o.optLong("askedAt"), o.optBoolean("quiet"), seen.keys().asSequence().associateWith { seen.optString(it) }, words(o.optJSONArray("moved")), o.optString("open"))
    }.getOrDefault(State())

    // ---- téléphone
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("yanis_portrait", Context.MODE_PRIVATE)
    @Synchronized fun load(ctx: Context): State = parse(prefs(ctx).getString("state", null))
    @Synchronized fun <T> update(ctx: Context, change: (State) -> Pair<State, T>): T {
        val (next, result) = change(load(ctx))
        prefs(ctx).edit().putString("state", toJson(next)).apply()
        return result
    }
    @Synchronized fun clear(ctx: Context) { prefs(ctx).edit().clear().apply() }

    /** Regarde ce que Fitness et ses demandes montrent. Jamais sur le fil principal. */
    fun observe(ctx: Context) {
        val today = LocalDate.now(); val fit = Plan2027Store.load(ctx).fit
        val asks = HabitRoutines.asks(ctx); val repeated = HabitRoutines.repeated(ctx)
        update(ctx) { s -> val w = if (fit.isEmpty()) s else watch(s, fit, today); remarks(w, asks, repeated, today).fold(w) { a, g -> suppose(a, g) } to Unit }
    }

    fun next(ctx: Context): String? = update(ctx) { s -> question(s, System.currentTimeMillis())?.let { it.state to it.say } ?: (s to null) }
}

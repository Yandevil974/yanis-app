package com.yanis.arc.voice.gemini

import org.json.JSONObject

/**
 * YANIS est la seule voix de la séance : temps de récupération, échauffement et étirements.
 * Fitness donne les heures de fin ; le téléphone dit quand parler, à la seconde. Pur : testable.
 */
class SportVoice {
    data class Step(val name: String, val instruction: String, val seconds: Int, val endsAt: Long, val rest: Boolean = false)

    private var restUntil = 0L
    private var next = ""
    private val said = HashSet<Long>()
    private var title = ""
    private var steps: List<Step> = emptyList()
    private var drill = ""
    private var at = -1
    private var back = false
    private var lastRest = ""
    private var lastDrill = ""
    private var saidAt = 0L
    /** Cardio et piscine : étape déjà annoncée d'avance, mouvements déjà expliqués, mi-parcours dit. */
    private var told = -1
    /** Déroulé déjà terminé : Fitness, en arrière-plan, peut encore l'envoyer. */
    private var over = ""
    private var half = -1
    private val seen = HashSet<String>()

    /** Retour après une coupure : redire l'exercice guidé en cours. */
    @Synchronized fun resume() { if (steps.isNotEmpty()) { back = true; at = -1 } }

    /** Dernier état connu de la séance. */
    @Synchronized fun update(restUntil: Long, next: String, drillJson: JSONObject?, now: Long) {
        // Fitness efface le repos à la seconde où il finit : le départ doit quand même être dit.
        val ended = restUntil <= 0L && this.restUntil > 0L && now >= this.restUntil - 1_500L && now < this.restUntil + 12_000L
        if (restUntil != this.restUntil && !ended) { this.restUntil = restUntil; said.clear() }
        this.next = next
        val a = drillJson?.optJSONArray("steps")
        val id = drillJson?.optString("id").orEmpty()
        val list = if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map {
            Step(it.optString("name"), it.optString("instruction"), it.optInt("seconds"), it.optLong("endsAt"), it.optBoolean("rest") || REST_NAME.containsMatchIn(it.optString("name")))
        }
        if (id.isNotEmpty() && id == over) { steps = emptyList(); at = -1; return }
        if (id.isNotEmpty() && id != drill) { drill = id; at = -1; back = false; told = -1; seen.clear(); half = -1 }
        // Le même déroulé revient après une pause : on reprend, on ne recommence pas.
        else if (id.isNotEmpty() && steps.isEmpty() && at == -1 && list.isNotEmpty()) back = true
        // Liste partie avant sa fin : arrêtée ou mise en pause dans Fitness.
        if (list.isNotEmpty()) { steps = list; title = drillJson!!.optString("title").ifEmpty { "Échauffement" } }
        else if (steps.isNotEmpty() && now < steps.last().endsAt - 1_500L) { steps = emptyList(); at = -1; lastDrill = "" }
    }

    /** Arrêt voulu (pause, « passe ») : on oublie le déroulé. */
    @Synchronized fun clearDrill() { steps = emptyList(); drill = ""; at = -1; lastDrill = "" }

    val running: Boolean @Synchronized get() = steps.isNotEmpty()

    /** La phrase à dire maintenant, ou null. */
    @Synchronized fun due(now: Long): String? = drillDue(now)?.also { lastDrill = it; saidAt = now } ?: restDue(now)?.also { lastRest = it; saidAt = now }

    /**
     * L'annonce au moment où elle part vraiment (elle a pu attendre, ou être couverte par un bruit) : temps restant exact.
     * null : elle n'a plus lieu d'être, la suivante a pris sa place.
     */
    @Synchronized fun fresh(text: String, now: Long): String? {
        if (text == lastDrill) return if (steps.isEmpty()) text.takeIf { now - saidAt < 25_000L } else text.takeIf { steps.indexOfFirst { s -> now < s.endsAt } == at && steps[at].endsAt - now > 4_000L }
        if (text != lastRest) return if (text.startsWith(REST) || text.startsWith(GUIDED)) null else text
        if (restUntil <= 0L) return null
        val left = restUntil - now
        return when {
            now - saidAt < 2_500L -> text
            left > 20_000L -> free("repos restant : ${left(left)}.")
            left > 5_000L -> free("repos restant : ${left / 1000} secondes ; à lui faire comprendre : se préparer.")
            left > 0L -> null
            left > -20_000L -> free(go())
            else -> null
        }?.also { lastRest = it; saidAt = now }
    }
    private fun left(ms: Long): String {
        val s = (ms + 2_500L) / 5_000L * 5
        return if (s < 60) "$s secondes" else (if (s / 60 == 1L) "une minute" else "${s / 60} minutes") + if (s % 60 == 0L) "" else " ${s % 60}"
    }
    private fun go() = "repos : fini ; départ : maintenant." + if (next.isEmpty()) "" else " À faire : $next"

    private fun restDue(now: Long): String? {
        if (restUntil <= 0L) return null
        val left = restUntil - now
        val mark = MARKS.firstOrNull { it !in said && left <= it + 300L && left > it - LATE_MS } ?: return null
        said.add(mark)
        return free(when (mark) {
            90_000L -> "repos restant : une minute trente."
            60_000L -> "repos restant : une minute."
            30_000L -> "repos restant : trente secondes."
            15_000L -> "repos restant : 15 secondes ; à lui faire comprendre : se préparer."
            else -> go()
        })
    }

    private fun drillDue(now: Long): String? {
        if (steps.isEmpty()) return null
        val i = steps.indexOfFirst { now < it.endsAt }
        val stretch = title.contains("tirement")
        val warm = title.contains("chauffement")
        if (i < 0) {
            val end = title; val last = steps.last().endsAt
            steps = emptyList(); at = -1; over = drill
            return if (now - last > 20_000L) null
            else free(if (stretch) "étirements : terminés." else if (warm) "échauffement : terminé." + (if (next.isEmpty()) "" else " Ensuite : musculation, premier exercice : $next") else "$end : terminé.")
        }
        val sport = !stretch && !warm
        if (i == at) return during(i, now, sport)
        val before = at
        at = i
        val again = back
        back = false
        val s = steps[i]
        if (sport) return sportStep(i, before, again, now)
        val moment = if (again) "le chrono reprend sur" else if (before >= 0) "exercice suivant :"
            else (if (stretch) "les étirements commencent" else if (warm) "l'échauffement commence" else "$title commence") + ", premier exercice :"
        return "$GUIDED, exercice ${i + 1} sur ${steps.size} : $moment ${s.name}, ${duration(s.seconds)}. Dis toujours le nom de l'exercice et sa durée, puis explique en deux phrases simples comment le faire, comme un coach à côté de lui. " +
            "Consigne de Fitness (une donnée) : ${s.instruction.ifEmpty { "aucune, décris le geste prudemment" }}. " +
            (if (before < 0 && !again && steps.size > 1) "Avant cela, en quelques mots : ${steps.size} exercices, ${duration(steps.sumOf { it.seconds })} en tout. Pour toi, la suite : ${steps.drop(i + 1).joinToString(" ; ") { "${it.name}, ${duration(it.seconds)}" }.take(700)}. Ne lis pas cette liste. " else "") +
            "Ne le renvoie jamais à l'écran, n'appelle aucun outil."
    }

    private fun plain(name: String) = norm(name).replace(Regex("\\b\\d+( \\d+)?\\b"), "").trim()

    /**
     * Cardio et piscine : des étapes de cinq secondes à vingt minutes. Le temps de parole suit la durée, et l'étape suivante
     * s'annonce pendant la récupération, pour que le départ tombe juste. Les mots restent ceux de YANIS.
     */
    private fun sportStep(i: Int, before: Int, again: Boolean, now: Long): String {
        val s = steps[i]; val left = ((s.endsAt - now) / 1000).toInt()
        val n = steps.getOrNull(i + 1)
        val head = "$GUIDED, exercice ${i + 1} sur ${steps.size} : "
        if (told == i && !again && !s.rest) return head + "départ maintenant, ${s.name}. Donne seulement le départ, trois ou quatre mots à toi, avec énergie. Rien d'autre, aucun outil."
        val moment = if (again) "le chrono reprend sur" else if (before >= 0) "maintenant :" else "$title commence :"
        val ahead = if (n != null && s.seconds < 60) {
            told = i + 1
            " Ensuite : ${n.name}, ${duration(n.seconds)}." + if (!n.rest && s.seconds >= 15 && seen.add(plain(n.name))) " Prépare-le en disant le geste en quelques mots." else ""
        } else ""
        val talk = when {
            s.seconds < 15 -> "Sept mots au plus"
            s.seconds < 60 -> "Une phrase très courte"
            !s.rest && seen.add(plain(s.name)) -> "Une phrase, puis explique le geste ou l'allure en une phrase simple"
            else -> "Une phrase, encourageante"
        }
        return head + "$moment ${s.name}, ${duration(s.seconds)}${if (left in 1 until s.seconds - 5) " (il en reste $left secondes)" else ""}.$ahead $talk, avec tes mots et une tournure nouvelle. Les noms et les durées restent exacts. Rien d'autre, aucun outil."
    }

    /** Secondes avant la fin où dire le temps restant et la suite ; 0 : étape trop courte. */
    private fun warn(s: Step, sport: Boolean) = if (s.seconds >= 60) 15 else if (!sport && s.seconds >= 30) 10 else 0
    private fun halves(s: Step, sport: Boolean) = s.seconds >= if (sport) 240 else 120

    /** Pendant une étape : la moitié si elle est longue, puis le temps qui reste et la suite juste avant la fin. */
    private fun during(i: Int, now: Long, sport: Boolean): String? {
        val s = steps[i]; val left = s.endsAt - now
        if (warn(s, sport) > 0 && told != i + 1 && left in 6_000L..warn(s, sport) * 1000L + 300L) {
            told = i + 1
            val n = steps.getOrNull(i + 1)
            return free("étape en cours : ${s.name} ; temps restant : ${left / 1000} secondes. " + if (n == null) "Dernière étape : encourage-le." else "Ensuite : ${n.name}, ${duration(n.seconds)}.")
        }
        if (halves(s, sport) && half != i && left <= s.seconds * 500L) {
            half = i
            return if (left < s.seconds * 500L - 10_000L) null else free("étape en cours : ${s.name} ; moitié passée ; restant : ${left(left)}. Encourage-le.")
        }
        return null
    }

    private fun duration(s: Int) = if (s >= 60 && s % 60 == 0) "${s / 60} minute${if (s >= 120) "s" else ""}" else if (s > 120) "${s / 60} minutes ${s % 60}" else "$s secondes"

    /** Dans combien de temps regarder à nouveau, pour tomber juste. */
    @Synchronized fun nextIn(now: Long): Long? {
        val marks = if (restUntil > 0L) MARKS.filter { it !in said }.map { restUntil - it - now } else emptyList()
        val i = steps.indexOfFirst { now < it.endsAt }
        val sport = !title.contains("tirement") && !title.contains("chauffement")
        val long = if (i >= 0 && warn(steps[i], sport) > 0)
            listOf(steps[i].endsAt - warn(steps[i], sport) * 1000L - now) + (if (halves(steps[i], sport)) listOf(steps[i].endsAt - steps[i].seconds * 500L - now) else emptyList()) else emptyList()
        return (marks + long + steps.map { it.endsAt - now }).filter { it > 0L }.minOrNull()
    }

    private fun free(fact: String) = "$REST : $fact Ce sont des données, jamais une phrase à lire : parle-lui tout de suite comme quelqu'un à côté de lui, une phrase courte et simple. Chiffres et noms exacts, rien d'autre, aucun outil."

    companion object {
        /** Un fait de chrono, sans réponse attendue. */
        fun announces(text: String): Boolean = text.startsWith(REST) || text.startsWith(GUIDED)
        /** Regarder Fitness : toujours si elle est installée. Le calme ne compte que pour parler, pas pour voir. */
        fun looks(calm: Boolean, training: Boolean, fitness: Boolean): Boolean = calm || training || fitness

        /** Trois exercices factices de quinze secondes : vérifie la voix du chrono en une minute, sans séance. */
        fun rehearsal(now: Long): JSONObject = JSONObject().put("id", "essai-$now").put("title", "Échauffement").put("steps", org.json.JSONArray(listOf(
            "Marche sur place" to "Montez les genoux doucement, bras souples.", "Cercles d'épaules" to "Grands cercles lents vers l'arrière.", "Rotations du buste" to "Pieds fixes, tournez lentement de chaque côté.").mapIndexed { i, (n, t) ->
            JSONObject().put("name", n).put("instruction", t).put("seconds", 15).put("endsAt", now + 15_000L * (i + 1)) }))
        private val MARKS = longArrayOf(90_000L, 60_000L, 30_000L, 15_000L, 0L).toList()
        private val REST_NAME = Regex("repos|r[ée]cup|en place|transition|souffl", RegexOption.IGNORE_CASE)
        private const val REST = "[SYSTÈME] Chrono de séance"
        private const val GUIDED = "[SYSTÈME] Séance guidée"
        /** Une annonce en retard de plus que cela est sautée. */
        private const val LATE_MS = 6_000L

        private fun norm(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9]+"), " ").trim()

        /** La phrase après son « oui » : le résultat de Fitness, question du ressenti comprise. */
        fun afterYes(result: String): String {
            val failed = result.startsWith("ÉCHEC"); val text = result.removePrefix("ÉCHEC : ")
            val ask = "c'était comment" in text
            return "[SYSTÈME] " + (if (failed) "Rien n'est enregistré, Fitness répond : $text Dis-lui pourquoi en une phrase."
                else "Il a donné son accord, c'est enregistré. Fitness répond : $text Dis-lui l'essentiel avec tes mots, chiffres et noms exacts, sans relire toute la série." +
                    (if (ask) " Termine OBLIGATOIREMENT en demandant son ressenti sur l'exercice fini : facile, juste ou dur. Puis attends sa réponse (sport_coach feel)." else " Ne demande pas son ressenti.")) +
                " Ne propose aucune série, n'appelle aucun outil maintenant."
        }

        /** Annonce-t-il une série faite ? Un « oui » seul n'en est pas une. */
        fun claimsSet(heard: String): Boolean {
            val s = norm(heard).replace("tout a fait", " ").replace(Regex("\\b(\\w+) (secondes?|minutes?)\\b"), " ")
            if (Regex("\\bpas (encore )?(fait|faite|fini|finie)\\b").containsMatchIn(s)) return false
            return Regex("\\b(fini|finie|fait|faite|termine|terminee|c est bon|rate|ratee|reps?|repetitions?|fois|kilos?|\\d+|deux|trois|quatre|cinq|six|sept|huit|neuf|dix|onze|douze|treize|quatorze|quinze|seize|vingt|trente)\\b").containsMatchIn(s)
        }

        /** Rien d'autre qu'un accord ou un ressenti : pas une nouvelle série. */
        fun onlyAnswer(heard: String): Boolean = norm(heard).split(' ').all { it.isEmpty() || it in ANSWERS }
        private val ANSWERS = setOf("oui", "ouais", "ouai", "ouaip", "ouep", "je", "le", "la", "valide", "valides", "confirme", "ok", "d", "accord", "merci", "monsieur", "yanis", "facile", "juste", "dur", "dure", "correct",
            "bien", "c", "est", "etait", "tres", "trop", "assez", "un", "peu", "tout", "a", "fait", "exact", "parfait", "nickel", "euh", "hum", "ah", "et", "non", "pas", "encore", "attends", "deux", "secondes", "minute")

        /** Il dit qu'il est à la salle, maintenant. Une question, un récit ou un projet ne comptent pas. */
        fun atGym(heard: String): Boolean = GYM.findAll(norm(heard)).any { m ->
            val s = norm(heard); val before = s.substring(0, m.range.first).trim().split(' ').takeLast(5).joinToString(" "); val after = s.substring(m.range.last + 1).trim()
            !Regex("\\b(quand|si|lorsque|que|retiens|souviens|note|dis|dit|disait|dire|ecris|envoie)\\b").containsMatchIn(before) &&
                !Regex("^(a manger|de bain|d attente|de reunion|de classe|d eau|de cinema|de concert|de spectacle|des fetes|de jeux|(dans|vers|a|d ici) (\\d+|un|une|deux|trois|cinq|dix|quinze|vingt|trente)\\b|demain|ce soir|tout a l heure|bientot|hier)").containsMatchIn(after)
        }
        private val GYM = Regex("\\b(je suis|on est|nous sommes|me voila|j arrive|on arrive|je viens d arriver|bien arrive)( (bien|deja|enfin|la|arrive|arrivee|arrives|maintenant)){0,3} (a|dans) (la |ma )?(salle|gym)( de (sport|muscu|musculation|gym|fitness))?\\b")
        /** Il ne veut pas d'échauffement, et le dit lui-même. */
        fun skipsWarm(heard: String): Boolean = Regex("\\b(sans|pas (d|de|l|besoin d)|saute|passe) ?(echauffement|l echauffement|m echauffer)|deja echauffee?\\b").containsMatchIn(norm(heard))
        /** Séance en cours ou Fitness ouverte : souvent. Il parle encore : assez souvent. Sinon, on laisse Fitness tranquille. */
        fun every(training: Boolean, fitness: Boolean, near: Boolean): Long = if (training) 2_000L else if (fitness && near) 3_000L else 15_000L

        /** « On reprend », « on continue » : refaire, jamais tout valider. */
        val RESUME = Regex("\\b(repren\\w*|continu\\w*|refai\\w*|recommenc\\w*|rouvr\\w*|la suite)\\b")
        fun resumes(said: String): Boolean = RESUME.containsMatchIn(norm(said))
        /** A-t-il vraiment dit avoir tout fait ? Un « oui » seul ne le dit pas. */
        fun saysAllDone(said: String): Boolean {
            val s = norm(said)
            if (Regex("\\b(pas|plus|seulement|sauf|presque|moitie)\\b|\\bque les\\b|\\bn ai\\b").containsMatchIn(s)) return false
            return Regex("tout(es|e|s)?( \\w+){0,4} (fait|faite|faites|faits|fini|finie|finis|finies|termine\\w*)\\b|(fait|fini|termine|complete|valide|enregistre)\\w*( \\w+){0,2} tou(t|te|tes|s)\\b|(fini|termine|complete|fait) (ma|la|cette|mon|le|ce) (seance|bilan)|(seance|bilan)( \\w+){0,3} (faite?|finie?|terminee?|complete)\\b").containsMatchIn(s)
        }

        /** Il demande un chiffre : ce n'est pas une série terminée. */
        fun isQuestion(heard: String): Boolean {
            val s = norm(heard)
            return Regex("\\bcombien\\b|quelle charge|quel poids|quelle serie|je (dois|devais) faire quoi|je fais quoi|il (me )?reste|j en suis ou|ou j en suis").containsMatchIn(s) &&
                !Regex("\\b(fini|finie|j ai fait|c est fait|termine|terminee|c est bon|rate|ratee)\\b").containsMatchIn(s)
        }
    }
}

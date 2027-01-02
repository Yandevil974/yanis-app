package com.yanis.arc.voice.gemini

/**
 * La présence, en direct : ce que Yanis ne voit pas de lui-même pendant qu'il parle. Le téléphone remarque une ouverture,
 * une fin ou une phrase qui revient, l'état de Yanis d'après ses mots, et l'endroit où il a été coupé, puis le souffle à Gemini.
 * Rien n'est gardé après la conversation, et l'état du moment n'entre jamais dans le portrait. Pur : testable, l'heure est fournie.
 */
class Presence {
    enum class Mood { RUSHED, LOW, ANNOYED, GLAD }

    private data class Said(val open: String, val close: String, val lines: List<Set<String>>, val words: Int, val sir: Boolean, val asks: Boolean)
    private val said = ArrayDeque<Said>()
    private var mood: Mood? = null
    private var moodAt = 0L
    private var cuts = 0
    private var lastRemark = ""

    @Synchronized fun reset() { said.clear(); mood = null; moodAt = 0L; cuts = 0; lastRemark = "" }

    /** Il a coupé la parole : au-delà d'une réponse de quelques mots, on retient où. */
    @Synchronized fun cut(reply: String, unheardMs: Long = 0L): String? {
        cuts++
        // Le texte arrive plus vite que la voix : ce qui attendait encore dans le haut-parleur n'a pas été entendu.
        val w = clean(reply).let { it.take((it.length - unheardMs * CHARS / 1_000L).toInt().coerceAtLeast(0)) }.split(' ').filter { it.isNotEmpty() }
        if (w.size < 10) return null
        return "il t'a coupé vers « ${w.takeLast(8).joinToString(" ")} » : suis-le ; ne reprends ce point que s'il y revient ou si c'est important, à cet endroit et jamais depuis le début" +
            if (cuts >= 2) " ; il t'a déjà coupé plusieurs fois, fais bien plus court" else ""
    }

    /** Un échange terminé. Rend ce qu'il faut changer dès la prochaine phrase, ou null. */
    @Synchronized fun turn(user: String, reply: String, now: Long): String? {
        val out = ArrayList<String>()
        read(user)?.let { m -> if (m != mood || now - moodAt > MOOD_MS) out += advice(m); mood = m; moodAt = now }
        val text = clean(reply)
        if (text.isNotEmpty()) {
            val me = measure(text); val before = said.takeLast(6)
            if (!again(user)) {
                if (me.open.isNotEmpty() && before.any { it.open == me.open }) out += "tu viens encore de commencer par « ${me.open} », commence autrement ou entre directement dans le sujet"
                if (me.close.isNotEmpty() && before.any { it.close == me.close }) out += "tu viens encore de finir par « ${me.close} », laisse tomber cette fin"
                if (me.lines.any { l -> before.any { b -> b.lines.any { near(l, it) } } }) out += "tu viens de redire une chose déjà dite, il l'a entendue"
            }
            if (me.sir && before.takeLast(3).count { it.sir } >= 2) out += "trop de « Monsieur », laisse-le de côté un moment"
            if (me.asks && before.takeLast(2).let { l -> l.size == 2 && l.all { it.asks } }) out += "tu finis toujours par une question, termine sans rien demander"
            val w = norm(user).split(' ').filter { it.isNotEmpty() }.size
            if (w in 1..7 && me.words > 45 && before.lastOrNull()?.let { it.words > 45 } == true && !LONG.containsMatchIn(norm(user))) out += "il parle en quelques mots et toi en longues phrases, raccourcis nettement"
            said.addLast(me); while (said.size > KEEP) said.removeFirst()
            if (me.words > 0 && me.words < 25) cuts = 0
        }
        val remark = out.take(3).joinToString(" ; ")
        // La même remarque deux fois de suite deviendrait elle-même une redite.
        return remark.takeIf { it.isNotEmpty() && it != lastRemark }?.also { lastRemark = it }
    }

    private fun measure(t: String): Said {
        val parts = t.split(Regex("(?<=[.!?…])\\s+")).filter { it.isNotBlank() }
        val head = parts.first().split(Regex("[,;:.!?…]")).first().trim()
        val open = norm(head).split(' ').let { if (it.size <= 4) it else it.take(3) }.joinToString(" ")
        val last = parts.last()
        // Une fin n'est un tic que si elle s'ajoute à autre chose : une réponse d'une phrase n'en a pas.
        val close = if (parts.size < 2 || last.any(Char::isDigit) || norm(last).split(' ').size !in 2..9) "" else norm(last)
        return Said(if (open.any(Char::isDigit) || open in SMALL) "" else open, close,
            parts.filter { p -> p.none(Char::isDigit) }.map(::roots).filter { it.size >= 4 }, norm(t).split(' ').size,
            Regex("\\bmonsieur\\b").containsMatchIn(norm(t)), last.trimEnd().endsWith("?"))
    }

    companion object {
        private const val KEEP = 12
        /** Lettres dites en une seconde, à peu près. */
        private const val CHARS = 15L
        private const val MOOD_MS = 10 * 60_000L
        /** Un mot bref en tête n'est pas une formule. */
        private val SMALL = setOf("", "oui", "non", "et", "alors")
        private val LONG = Regex("\\b(expli\\w*|detail\\w*|raconte\\w*|developpe\\w*|pourquoi|comment|lis|resume\\w*|continue|liste)\\b")

        private fun clean(s: String) = s.replace(Regex("[\\[\\]«»\\s]+"), " ").trim()
        private fun norm(s: String) = SpeechStyle.norm(s)
        private fun roots(s: String) = norm(s).split(' ').filter { it.length >= 4 }.map { it.take(6) }.toSet()
        private fun near(a: Set<String>, b: Set<String>) = (a intersect b).size * 5 >= maxOf(a.size, b.size) * 4

        /** Il demande lui-même de répéter : redire est alors la bonne réponse. */
        fun again(user: String): Boolean = Regex("\\b(repete\\w*|redis|redire|tu disais|tu as dit|j ai pas (entendu|compris)|encore une fois|pardon)\\b").containsMatchIn(norm(user))

        /** Son état d'après ses mots seulement ; un doute, ou une phrase niée, ne dit rien. La voix, Gemini l'entend. */
        fun read(user: String): Mood? {
            val s = norm(user); if (s.isEmpty()) return null
            fun has(r: String) = Regex("\\b($r)\\b").findAll(s).any { m -> !Regex("\\b(pas|plus|jamais|rien de|sans etre)( \\w+)?$").containsMatchIn(s.substring(0, m.range.first).trim()) }
            return when {
                Heed.complains(user) || has("tu te repetes|tu repetes|tu radotes|t es lourd|ca m enerve|ca me saoule|ca m agace|n importe quoi|putain|toujours la meme (phrase|chose)|tu parles trop") -> Mood.ANNOYED
                has("je suis presse|suis a la bourre|suis en retard|depeche toi|fais vite|fais court|en bref|abrege|j ai pas le temps|je n ai pas le temps|va a l essentiel") ||
                    Regex("\\b(j ai pas|je n ai pas) le temps\\b").containsMatchIn(s) -> Mood.RUSHED
                has("je suis (trop |tres |vraiment |completement )?(creve|crevee|fatigue|fatiguee|epuise|epuisee|lessive|lessivee|mort de fatigue|triste|decu|decue|decourage|decouragee)|j en peux plus|j en ai marre|(dure|sale|longue|mauvaise) journee|ca va pas|je (n )?ai pas le moral") ||
                    Regex("\\bj (en|n en) peux plus\\b|\\bca (ne )?va pas( bien| fort| trop)?$|\\bpas le moral\\b").containsMatchIn(s) -> Mood.LOW
                has("j ai (enfin )?reussi|genial|trop bien|je suis (trop |tres |vraiment )?(content|contente|heureux|heureuse|fier|fiere)|excellente nouvelle|bonne nouvelle|j ai battu") -> Mood.GLAD
                else -> null
            }
        }

        private fun advice(m: Mood) = when (m) {
            Mood.RUSHED -> "il est pressé : le résultat seul, une phrase, aucune question ni proposition"
            Mood.LOW -> "il est à plat : ton plus doux et plus lent, peu de mots, aucune leçon ni conseil non demandé, ne nomme pas son état"
            Mood.ANNOYED -> "il est agacé : ni excuse ni justification, fais juste ce qu'il demande, plus court, avec d'autres mots"
            Mood.GLAD -> "il est content : réagis vraiment à ce qu'il vient de vivre avant de passer à autre chose, sans flatter"
        }
    }
}

/**
 * Les résultats du téléphone sont des notes, pas des répliques : lus tels quels, ils donnent des phrases plaquées.
 * Retire la formule de tête, sans toucher au reste. Pur : testable.
 */
object PlainNotes {
    private val HEADS = listOf(
        Regex("^(Bienvenue|Voilà|Très bien|Parfait|D'accord|Entendu|Bien sûr)( Monsieur)?[,.!:]\\s*") to "",
        Regex("^(C'est (noté|fait|bon)|Noté)(?=\\s*[:.,])\\s*[:.,]?\\s*") to "fait : ",
        Regex("^J'ouvre\\s+") to "ouverture : ", Regex("^Je lance\\s+") to "lancement : ", Regex("^Je mets\\s+") to "mis : ",
        Regex("^Rappel posé pour\\s+") to "rappel posé, ", Regex("^Vous avez\\s+") to "il a ", Regex("^Je n'ai rien\\s+") to "rien ",
        Regex("^Vous n'avez\\s+") to "il n'a ", Regex("^Il vous reste\\s+") to "reste ")

    /** La première phrase seulement : au-delà, le texte peut venir d'un message ou d'une page. */
    fun of(message: String): String = HEADS.fold(message) { a, (r, to) -> r.replaceFirst(a, to) }.trim()
}

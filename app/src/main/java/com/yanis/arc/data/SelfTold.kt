package com.yanis.arc.data

import com.yanis.arc.data.Portrait.Kind

/**
 * Ce qu'il dit de durable sur lui, repéré par le téléphone : filet quand Gemini oublie de le noter dans le portrait.
 * Prudent : une question, un ordre, un message dicté, une envie du moment ou la santé ne comptent jamais. Pur : testable.
 */
object SelfTold {
    /** [sure] : dit clairement. Sinon, simple supposition que le téléphone lui fera confirmer. */
    data class Found(val kind: Kind, val text: String, val sure: Boolean)

    private val OTHER = Regex("\\b(tu|toi|te|t|yanis|dis|dites|ecris|envoie|reponds|message|sms|mail|traduis\\w*|mets|joue|cherche|oubli\\w*|faux|si|imagine|blague|exemple)\\b")
    private val NOW = Regex("\\b(aujourd hui|ce soir|ce matin|cet apres midi|cette fois|cette (semaine|seance|serie)|demain|hier|maintenant|en ce moment|tout a l heure|tout de suite|la prochaine|celui|celle|plutot)\\b")
    private val PRIVATE = Regex("\\b(diabet\\w*|enceinte|asthm\\w*|cancer|oper\\w*|psy\\w*|therapie|alcool\\w*|drogue\\w*|poids|kilos?|regime|police|prison|tribunal|argent|gagne|credit|euros?|papiers|sexe\\w*|suicid\\w*|mourir|mort|morte|decede\\w*)\\b")
    private val END = Regex(",? \\b(mets|ouvre|lance|joue|donc|alors|du coup|est ce que|peux tu)\\b")

    private val SURE = listOf(
        Kind.CHARACTER to Regex("\\b(je suis (quelqu un|du genre|de nature|une personne|(tres |assez |trop |un peu )?(direct|directe|franc|franche|impatient|impatiente|perfectionniste|curieux|curieuse|timide|spontanee?|exigeante?|tetue?|reveur|reveuse|competiteur|competitrice|sensible|calme))\\b|ce qui (m agace|m enerve|me motive|me fait (rire|avancer)|me touche|me stresse|me plait)|ca (me motive|me fait avancer) (quand|de|d)|j ai besoin (qu on|de (defis?|calme|bouger|concret)))\\b.*"),
        Kind.PEOPLE to Regex("\\b(ma|mon|mes) (femme|mari|compagne|compagnon|copine|copain|fille|fils|enfants?|mere|pere|soeur|frere|parents|meilleure? amie?|neveu|niece|cousine?)\\b.{0,20}\\b(s appelle|aime|adore|deteste|habite|travaille)(nt)?\\b.+"),
        Kind.TASTE to Regex("\\b(j adore|je deteste|j ai horreur|je (ne )?supporte pas|je suis fan|je (n )?aime (pas|plus|beaucoup|bien)|j aime|mon \\w+ prefere|ma \\w+ preferee)\\b.+"),
        Kind.HABIT to Regex("\\b(j ai l habitude|j ai pris l habitude|d habitude,? je|en general,? je|tous les (jours|matins|soirs|midis|lundis|mardis|mercredis|jeudis|vendredis|samedis|dimanches|week ?ends),? je|je \\w+ (toujours|jamais))\\b.+"),
        Kind.MATTERS to Regex("\\b(ce qui compte (le plus )?pour moi|le plus important pour moi|mon (reve|grand projet)|je reve de|j ai toujours reve|j habite|je travaille (a|au|dans|comme|chez|pour)|mon metier|mon anniversaire)\\b.+"))
    private val MAYBE = Regex("\\bje prefere\\b.+")

    /** Lettre pour lettre, pour retrouver ses mots exacts aux mêmes places. */
    private fun fold(s: String): String = buildString(s.length) {
        for (c in s) { val b = java.text.Normalizer.normalize(c.lowercaseChar().toString(), java.text.Normalizer.Form.NFD)[0]; append(if (b.isLetterOrDigit() || b == ',') b else ' ') }
    }

    fun find(said: String): Found? {
        if (said.length > 1_200) return null
        val text = java.text.Normalizer.normalize(said, java.text.Normalizer.Form.NFC).replace(Regex("\\s+"), " ").replace("œ", "oe").trim()
        for (phrase in text.split(Regex("(?<=[.!?;])\\s+"))) {
            if (phrase.trimEnd().endsWith("?")) continue
            val f = fold(phrase)
            if (PRIVATE.containsMatchIn(f) || NOW.containsMatchIn(f) || Portrait.offLimits(phrase)) continue
            val hit = SURE.firstNotNullOfOrNull { (k, r) -> r.find(f)?.let { Triple(k, it, true) } } ?: MAYBE.find(f)?.let { Triple(Kind.TASTE, it, false) } ?: continue
            val from = hit.second.range.first
            val to = END.find(f, from)?.range?.first ?: f.length
            if (OTHER.containsMatchIn(f.substring(0, to))) continue
            val words = phrase.substring(from, to).trim().trimEnd('.', '!', ';', ',', ' ')
            if (words.length !in 10..150 || words.split(' ', '\'', '’').count { it.length >= 4 } < 2) continue
            return Found(hit.first, words, hit.third)
        }
        return null
    }

    fun keep(s: Portrait.State, f: Found, today: String, now: Long): Portrait.State {
        val text = "Il a dit : ${f.text}"
        return if (f.sure) Portrait.answered(Portrait.add(s, Portrait.Trait(f.kind, text, today)), now)
        else Portrait.suppose(s, Portrait.Guess("dit-" + Plan2027.plain(f.text).hashCode().toString(36), f.kind, text, "dit une fois dans une conversation"))
    }
}

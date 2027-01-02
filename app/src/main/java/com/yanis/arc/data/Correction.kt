package com.yanis.arc.data

/**
 * Il corrige la façon de faire ou de parler de YANIS, sans dire « note-le » : repéré par le téléphone, pour qu'une correction reste.
 * Prudent : une question, un message dicté, un réglage du moment ou un simple « stop » ne comptent jamais. Pur : testable.
 */
object Correction {
    /** [words] : sa phrase exacte. [again] : il dit lui-même qu'il se répète. */
    data class Found(val words: String, val again: Boolean)

    private const val SPEAK = "(dire|redire|parler|repondre|repeter|commencer|finir|terminer|demander|redemander|poser|proposer|t excuser|m appeler|conclure|resumer|feliciter|encourager|couper|reformuler|annoncer|reciter|detailler|expliquer)"
    private const val SPEAK_TU = "(dises?|redises?|parles?|reponds|repondes|repetes?|commences?|finisses?|termines?|demandes?|redemandes?|poses?|proposes?|t excuses|m appelles|resumes?|felicites?|encourages?|coupes?|reformules?|annonces?|recites?|detailles?|expliques?|ailles droit|sois)"
    private const val SPEAK_IMP = "(dis|redis|parle|reponds|repete|commence|finis|termine|demande|redemande|pose|propose|t excuse|m appelle|felicite|encourage|coupe|reformule|annonce|recite|detaille|explique)"

    private val AGAIN = Regex("\\bje (te |t )?(l )?ai (deja|pourtant) (dit|demande|explique|corrige|repete)\\b|\\bje (te |t )?(l )?ai dit (cent|mille|dix|plusieurs|combien de) fois\\b|\\bcombien de fois (je|il faut|dois)|\\btu (recommences|refais (ca|pareil|la meme)|continues a)\\b|\\bencore (la|les|cette|ces) memes? (erreur|phrase|chose|formule|mot)s?\\b|\\btoujours (la|les) memes? (erreur|phrase|formule|mot)s?\\b")
    private val RULE = Regex("\\b(non|pas|fais pas|parle pas|reponds pas)( [a-z]+)? pas comme ca\\b|^(non |mais non |yanis )*pas comme ca\\b|\\bc est pas comme ca (que|qu)\\b" +
        "|\\b(la prochaine fois|a partir de maintenant|a l avenir|desormais|dorenavant)\\b.*\\b(tu|ne|$SPEAK_IMP|fais|evite|arrete|plus|sois|va)\\b|\\b(tu|ne|$SPEAK_IMP|fais|evite|arrete|sois|va)\\b.*\\b(la prochaine fois|a partir de maintenant|a l avenir|desormais|dorenavant)\\b" +
        "|\\b(arrete|evite|cesse) de (me |m |te |toujours |tout |le |la |les )*$SPEAK .+" +
        "|\\b(ne |n )?(me |m )?$SPEAK_IMP (moi )?(plus|jamais|pas toujours|pas a chaque fois)\\b" +
        "|\\bne (me |m |le |la |les )?$SPEAK_IMP (plus|jamais)\\b" +
        "|\\bje (prefere|veux|voudrais|aimerais|prefererais) que tu (me |m |ne |le |la )*$SPEAK_TU\\b" +
        "|\\btu (parles|reponds|dis|repetes|expliques|detailles|t excuses|me coupes|felicites|poses) (toujours |beaucoup |encore )?(trop|la meme chose|les memes)\\b" +
        "|\\b(tes|ta) (reponses?|phrases?) (sont|est|sonne\\w*|font) (beaucoup |bien |vraiment )?(trop|toujours|toutes faites|robot\\w*)" +
        "|\\b(sois|reste) (plus|moins) (court|bref|direct|naturel|precis|simple|doux|franc|formel|bavard)\\b|\\bfais (plus court|des phrases plus)\\b" +
        "|\\b(ca|cela) se (dit|prononce)\\b|\\bon ne (dit|prononce) pas\\b|\\bon (dit|prononce) \\w+.* (et |mais )?pas \\w+")

    /** Un réglage du moment, un message à écrire, un autre que YANIS, ou une consigne de séance. */
    private val NOT = Regex("\\b(cette fois|pour l instant|pour le moment|juste la|ce soir|aujourd hui|tout de suite|dis lui|dis leur|ecris lui|ecris|reponds lui|reponds leur|envoie|message|sms|mail|traduis\\w*|traduction|raconte|imagine|blague|exemple|en anglais|en espagnol|series?|kilos?|repetitions?|volume|musique|claude)\\b")

    private fun fold(s: String) = java.text.Normalizer.normalize(s.lowercase().replace("œ", "oe"), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        .replace(Regex("[^a-z0-9]+"), " ").trim()

    fun spot(said: String): Found? {
        if (said.length > 700) return null
        val kept = said.trim().split(Regex("(?<=[.!?;])\\s+")).filter { p ->
            val f = fold(p)
            !p.trimEnd().endsWith("?") && !NOT.containsMatchIn(f) && (AGAIN.containsMatchIn(f) || RULE.containsMatchIn(f))
        }
        if (kept.isEmpty()) return null
        // « Non, pas comme ça. » ne veut rien dire seul : toute sa phrase est gardée.
        return Found(said.replace(Regex("\\s+"), " ").trim().take(300), kept.any { AGAIN.containsMatchIn(fold(it)) })
    }

    private val EMPTY = setOf("avec", "dans", "pour", "plus", "tout", "toute", "tous", "mais", "etre", "avoir", "fait", "faire", "aussi", "bien", "comme", "quand", "jamais", "toujours", "deja", "prochaine", "fois",
        "partir", "maintenant", "avenir", "desormais", "arrete", "evite", "prefere", "veux", "voudrais", "yanis", "monsieur", "reponse", "repondre", "reponds", "dire", "dises", "parle", "parler", "parles", "demande", "trop", "sans", "phrase", "phrases", "moins", "cette", "chose")
    private fun roots(s: String): Set<String> = fold(s).split(' ').filter { it.length >= 4 && it !in EMPTY }.map { it.take(5) }.toSet()

    /** La façon de faire déjà apprise que cette correction répète ; null si c'est nouveau ou s'il change d'avis. */
    fun repeated(s: Improve.State, f: Found): Improve.Method? {
        val r = roots(f.words); if (r.isEmpty()) return null
        val need = if (f.again) 1 else 2
        return s.methods.map { it to (roots(it.how) intersect r).size }.filter { it.second >= need }.maxByOrNull { it.second }?.first
    }

    /** Même sens, à quelques mots près : ce n'est pas un changement d'avis, c'est un oubli. */
    fun same(a: String, b: String): Boolean {
        val x = roots(a); val y = roots(b)
        return if (x.isEmpty() || y.isEmpty()) fold(a) == fold(b) else (x intersect y).size * 10 >= maxOf(x.size, y.size) * 6
    }
}

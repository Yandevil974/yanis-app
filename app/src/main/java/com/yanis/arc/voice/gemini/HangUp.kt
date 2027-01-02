package com.yanis.arc.voice.gemini

import com.yanis.arc.brain.FrenchNlu

/**
 * « Coupe la communication » : reconnu par le téléphone lui-même, sans dépendre de Gemini.
 * La phrase entière doit être un ordre de raccrocher : « dis à Paul de couper la communication » ne coupe rien. Pur : testable.
 */
object HangUp {
    private const val TALK = "(communication|conversation|discussion|connexion|micro|appel|com)"
    private val filler = "(?:(?:yanis|yannis|ok|bon|allez|euh|non|stop|merci|c'est bon|s'il te plait|tu peux|maintenant)[ ,.!]+)*"
    private val tail = "(?:[ ,.!]+(?:yanis|yannis|merci|maintenant|s'il te plait|tout de suite))*[ .!?]*"
    private val order = Regex("^$filler(?:" + listOf(
        "(coupe|couper|coupez|arrete|arreter|termine|ferme|stoppe|stop|quitte|fin de|fin)(?: (?:la|le|cette|notre))? $TALK",
        "raccroche[rz]?",
        "(mets[- ]toi|remets[- ]toi|passe|repasse|retourne|reviens) en (veille|pause)",
        "(arrete|arrete[- ]toi) d'ecouter|n'ecoute plus|arrete de m'ecouter",
        "(retourne|reviens|retour) a l'ecran (d'accueil |de )?(video|veille|d'accueil)",
        "va dormir|endors[- ]toi|tu peux (dormir|te reposer|t'endormir)",
        "au revoir|a plus tard|a plus yanis|bonne nuit yanis"
    ).joinToString("|") + ")$tail$")

    private val old = Regex("^$filler(?:reviens|retourne|repasse|remets)[- ]?(?:toi )?(?:a |sur |en )?(?:l')?ancien(?:ne)? (?:gemini|version|cerveau|voix)$tail$")
    private val stay = Regex("^$filler(?:ne |n')?(?:raccroche pas|coupe pas(?: la (?:communication|conversation))?|reste (?:en ligne|avec moi|a l'ecoute|la)|continue d'ecouter)$tail$")
    /** « Ne raccroche pas ». */
    fun wantsStay(heard: String): Boolean = stay.matches(FrenchNlu.normalize(heard).trim())

    /** « Reviens à l'ancien Gemini ». */
    fun wantsOldModel(heard: String): Boolean = old.matches(FrenchNlu.normalize(heard).trim())

    /** Il y a dans sa phrase de quoi arrêter : sans cela, Gemini ne peut pas raccrocher de sa propre initiative. */
    fun asksEnd(heard: String): Boolean = FrenchNlu.normalize(heard).trim().let { s -> !wantsStay(heard) && END.containsMatchIn(s) && !KEEP.containsMatchIn(s) }
    private val END = Regex("\\b(coup\\w*|raccroch\\w*|arret\\w*|stop\\w*|termin\\w*|ferme\\w*|quitt\\w*|veille|pause|dors|dormir|endors|repos\\w*|au revoir|bonne nuit|bonne journee|bonne soiree|a plus|a demain|a bientot|a tout a l'heure|ciao|tais|c'est tout|fini|ecoute plus)\\b")
    private val KEEP = Regex("\\b(raccroche|coupe|arrete|quitte|ferme|termine) pas\\b|\\bpas (raccrocher|couper|arreter|quitter|fermer|dormir)\\b")

    fun matches(heard: String): Boolean = order.matches(FrenchNlu.normalize(heard).trim())
}

/** Une demande sans réponse ne vaut une relance que si elle semble adressée à YANIS, pas une discussion ou un bruit. */
object Addressed {
    private val name = Regex("\\b(yanis|yannis)\\b")
    private val request = Regex("^(?:yanis[ ,]+|dis[ ,]+|euh[ ,]+|et )?(quel|quelle|quels|quelles|c'est quoi|qu'est[- ]ce|combien|comment|ou en|ou est|quand|pourquoi|" +
        "est[- ]ce|dis[- ]moi|donne|montre|ouvre|lance|mets|cherche|trouve|rappelle|lis|envoie|appelle|allume|eteins|regarde|resume|on parlait|tu peux|peux[- ]tu)\\b")

    fun byName(text: String) = name.containsMatchIn(FrenchNlu.normalize(text))
    /** Courte et formulée comme une demande, ou avec son nom. */
    fun likely(text: String): Boolean {
        val s = FrenchNlu.normalize(text).trim()
        return byName(s) || (s.split(" ").size <= 14 && request.containsMatchIn(s))
    }
}

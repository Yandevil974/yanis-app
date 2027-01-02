package com.yanis.arc.voice.gemini

import com.yanis.arc.brain.FrenchNlu

/**
 * « Tu peux couper la communication » : la seule phrase qui éteint YANIS à la voix, choisie par Yanis. Reconnue par le téléphone lui-même.
 * « Coupe », « au revoir » ou « va dormir » ne coupent rien ; une phrase dictée ou rapportée non plus. Pur : testable.
 */
object HangUp {
    private val filler = "(?:(?:yanis|yannis|ok|bon|allez|euh|non|stop|merci|c'est bon|s'il te plait|tu peux|maintenant)[ ,.!]+)*"
    private val tail = "(?:[ ,.!]+(?:yanis|yannis|merci|maintenant|s'il te plait|tout de suite))*[ .!?]*"
    private val order = Regex("^(.*?)\\btu peux couper (?:la|le) communication$tail$")
    /** Ce qui précède montre qu'il parle à quelqu'un d'autre, raconte ou pose une condition. */
    private val quoted = Regex("\\b(dis|dit|dire|dites|ecris|ecrire|message|envoie|reponds|lui|si|quand|phrase|ne|pas)\\b")

    private val old = Regex("^$filler(?:reviens|retourne|repasse|remets)[- ]?(?:toi )?(?:a |sur |en )?(?:l')?ancien(?:ne)? (?:gemini|version|cerveau|voix)$tail$")
    /** « Reviens à l'ancien Gemini ». */
    fun wantsOldModel(heard: String): Boolean = old.matches(FrenchNlu.normalize(heard).trim())

    fun matches(heard: String): Boolean = order.find(FrenchNlu.normalize(heard).trim())?.let { m ->
        !quoted.containsMatchIn(m.groupValues[1].split(Regex("[.!?]")).last()) } ?: false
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

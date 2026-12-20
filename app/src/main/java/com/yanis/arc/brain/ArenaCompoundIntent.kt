package com.yanis.arc.brain

/** Intentions explicites pour le site arena.ai. La demande explicite est ensuite préparée pour la page. */
object ArenaCompoundIntent {
    private const val PREFIX = "^(?:(?:dis|hey)\\s+)?(?:(?:yanis|yannis|yani)\\s*,?\\s+)?" +
        "(?:peux[- ]tu\\s+|tu peux\\s+)?(?:ouvre|ouvrir|lance|lancer)\\s+" +
        "(?:(?:le site|la page|le site internet|la page internet)\\s+)?arena(?:\\.ai|\\s+ai)?"
    private val compound = Regex(
        PREFIX + "\\s*[,;]?\\s+(?:et|puis|ensuite|pour)\\s+" +
            "(?:fais|faire|effectue|effectuer|lance|lancer|cherche|chercher|recherche|rechercher|trouve|trouver)\\b.*$"
    )
    private val open = Regex(PREFIX + "\\s*(?:s'il te plait|stp)?[?!.]*$")

    fun matches(text: String): Boolean = compound.matches(FrenchNlu.normalize(text).trim())
    fun isOpenRequest(text: String): Boolean = open.matches(FrenchNlu.normalize(text).trim())
}

package com.yanis.arc.brain

/** Extrait uniquement une recherche explicitement énoncée, sans transformer sa casse. */
object ArenaDraft {
    private val pattern = Regex(
        "^(?:(?:dis|hey)\\s+)?(?:(?:yanis|yannis|yani)\\s*,?\\s+)?" +
            "(?:peux[- ]tu\\s+|tu peux\\s+)?(?:ouvre|ouvrir|lance|lancer)\\s+" +
            "(?:(?:le site|la page|le site internet|la page internet)\\s+)?arena(?:\\.ai|\\s+ai)?" +
            "\\s*[,;]?\\s+(?:et|puis|ensuite|pour)\\s+" +
            "(?:(?:cherche|chercher|recherche|rechercher|trouve|trouver)\\s+(?:sur\\s+)?|(?:fais|faire|effectue|effectuer|lance|lancer)\\s+une\\s+recherche\\s+sur\\s+)(.+)$",
        RegexOption.IGNORE_CASE
    )

    fun query(text: String): String? {
        val query = pattern.matchEntire(text.trim())?.groupValues?.get(1)?.trim() ?: return null
        if (query.isBlank() || query.length > 2000 || query.lowercase() in setOf("une recherche", "la recherche")) return null
        return query
    }

    fun answer(text: String): Boolean? = when (FrenchNlu.normalize(text).trim(' ', '.', ',', '!', '?')) {
        "oui", "oui yanis", "d'accord", "ok", "confirme", "je confirme" -> true
        "non", "non yanis", "annule", "pas maintenant", "laisse tomber" -> false
        else -> null
    }
}

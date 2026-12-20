package com.yanis.arc.brain

/** Consultation explicite de la liste locale, sans déclencher un appel réseau. */
object MemoryIntent {
    private val requests = setOf(
        "que retiens tu de moi", "qu'as tu retenu", "qu'as tu retenu de moi",
        "que sais tu de moi", "que gardes tu en memoire",
        "quelles sont mes preferences", "lis mes preferences", "montre mes preferences",
        "qu'est ce que tu as memorise", "que m'as tu memorise"
    )

    fun isRecallRequest(text: String): Boolean {
        val normalized = FrenchNlu.normalize(text)
            .replace(Regex("^[\\s,]*(?:dis\\s+)?(?:yanis|yannis|yani)[\\s,]+"), "")
            .replace('-', ' ')
            .trim(' ', '?', '!', '.', ',')
            .replace(Regex("\\s+"), " ")
        return normalized in requests
    }
}

package com.yanis.arc.brain

/** Mise en voix des préférences existantes, sans les modifier. */
object MemorySpeech {
    private val simpleLike = Regex("^j['’]aime\\s+([\\p{L}\\p{N}'’ -]+)$", RegexOption.IGNORE_CASE)
    // Ces mots exigent une reformulation qu'on ne peut pas garantir à partir de simples règles.
    private val perspectiveWords = Regex("\\b(je|j|moi|me|mon|ma|mes|notre|nos|nous|tu|ton|ta|tes|vous|votre|vos)\\b", RegexOption.IGNORE_CASE)

    fun format(memories: Map<String, String>): String {
        if (memories.isEmpty()) return "Je n'ai rien mémorisé pour l'instant."
        if (memories.size == 1) {
            val (key, raw) = memories.entries.first()
            val value = raw.trim().trimEnd('.', '!', '?')
            val match = simpleLike.matchEntire(value)
            if (match != null && !perspectiveWords.containsMatchIn(match.groupValues[1])) {
                return "Je me souviens que vous aimez ${match.groupValues[1]}."
            }
            return "Vous m'avez demandé de retenir : ${describe(key, raw)}."
        }
        return "Voici ce que vous m'avez demandé de retenir : " +
            memories.entries.joinToString(" ; ") { describe(it.key, it.value) } + "."
    }

    private fun describe(key: String, raw: String): String {
        val value = raw.trim().trimEnd('.', '!', '?')
        val label = key.trim()
        // Les anciennes clés sont parfois les premiers mots de la phrase complète.
        return if (label.isBlank() || value.startsWith(label, ignoreCase = true)) value
        else "$label : $value"
    }
}

package com.yanis.arc.brain

/** Affichage de la mémoire dans les réglages : même règle que `memoryNotes` (pas de doublon étiquette + texte). */
object MemoryLabels {
    const val LIMIT = 100

    fun text(key: String, value: String): String = if (value.startsWith(key, ignoreCase = true)) value else value.ifBlank { key }

    /** Étiquette en petites capitales ; vide si le texte la répète déjà. */
    fun label(key: String, value: String): String = if (value.startsWith(key, ignoreCase = true)) "" else key.uppercase()
}

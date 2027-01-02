package com.yanis.arc.voice.gemini

/**
 * Conseils du téléphone pour la prochaine réponse : redite, ton, ce qu'on sait de lui. Joints au résultat d'un outil,
 * jamais envoyés seuls : un message sans réponse attendue peut laisser Gemini en attente et sourd. Pur : testable.
 */
class SideNotes {
    private var advice = ""

    /** Les plus anciens laissent la place. */
    @Synchronized fun advise(text: String) {
        val t = text.replace(Regex("[\\[\\]\\s]+"), " ").trim()
        if (t.isNotEmpty()) advice = (if (advice.isEmpty()) t else "$t ; $advice").take(900)
    }
    @Synchronized fun takeAdvice(): String? = advice.takeIf { it.isNotEmpty() }?.also { advice = "" }
    @Synchronized fun reset() { advice = "" }
}

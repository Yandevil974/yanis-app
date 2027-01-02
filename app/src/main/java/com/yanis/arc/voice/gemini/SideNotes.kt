package com.yanis.arc.voice.gemini

/**
 * Ce que l'autre ligne vient de dire, glissé dans la conversation ouverte sans demander de réponse : un seul Yanis, en direct.
 * Google coupe une réponse en cours quand un texte arrive : rien ne part tant que ce n'est pas calme.
 * Si Gemini reste muet juste après une note, les notes s'arrêtent pour cette conversation. Pur : testable.
 */
class SideNotes {
    private val waiting = ArrayDeque<String>()
    private var open = false
    private var off = false
    private var advice = ""

    @Synchronized fun add(said: String) {
        val t = said.replace(Regex("[\\[\\]«»\\s]+"), " ").trim().take(200)
        if (off || t.isEmpty() || GeminiTools.looksSecret(said)) return
        waiting.addLast(t); while (waiting.size > KEEP) waiting.removeFirst()
    }
    /** Un conseil pour la suite (redite, ton, ce qu'on sait de lui). Les plus anciens laissent la place. */
    @Synchronized fun advise(text: String) {
        val t = text.replace(Regex("[\\[\\]\\s]+"), " ").trim()
        if (t.isNotEmpty()) advice = (if (advice.isEmpty()) t else "$t ; $advice").take(900)
    }
    /** Joint au résultat d'un outil, jamais envoyé seul : un message de plus, sans réponse attendue, peut laisser Gemini en attente et sourd. */
    @Synchronized fun takeAdvice(): String? = advice.takeIf { it.isNotEmpty() }?.also { advice = "" }
    val pending: Boolean @Synchronized get() = waiting.isNotEmpty()

    /** Le texte à glisser maintenant, ou null. */
    @Synchronized fun take(calm: Boolean): String? {
        if (!calm || off || waiting.isEmpty()) return null
        val text = HEAD + waiting.joinToString(" ; ") { "« $it »" } + ". C'est bien toi qui l'as dit : tiens-en compte, ne le redis pas."
        waiting.clear(); open = true
        return text
    }
    /** Gemini parle : la note ne l'a pas gêné. */
    @Synchronized fun answered() { open = false }
    /** Il a fallu le relancer. Vrai si une note venait de partir : plus aucune ensuite. */
    @Synchronized fun silent(): Boolean = open.also { if (it) { off = true; open = false; waiting.clear() } }
    @Synchronized fun reset() { waiting.clear(); open = false; off = false; advice = "" }

    companion object {
        private const val KEEP = 4
        const val HEAD = "[SYSTÈME] Pour information, ne réponds pas à ce message. Pendant la séance, tu viens de lui dire : "
    }
}

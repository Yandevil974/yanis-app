package com.yanis.arc.voice.gemini

/**
 * Ce que l'autre ligne vient de dire, glissé dans la conversation ouverte sans demander de réponse : un seul Yanis, en direct.
 * Google coupe une réponse en cours quand un texte arrive : rien ne part tant que ce n'est pas calme.
 * Si Gemini reste muet juste après une note, les notes s'arrêtent pour cette conversation. Pur : testable.
 */
class SideNotes {
    private val waiting = ArrayDeque<String>()
    private var open = false
    private var aside = false
    private var off = false
    private var advice = ""
    private var adviceAt = -GAP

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
    /** Joint au résultat d'un outil : aucun message de plus. */
    @Synchronized fun takeAdvice(): String? = advice.takeIf { it.isNotEmpty() }?.also { advice = "" }
    private fun adviceReady(now: Long) = advice.isNotEmpty() && !off && !mute && now - adviceAt >= GAP
    val pending: Boolean @Synchronized get() = waiting.isNotEmpty()
    /** Reste-t-il quelque chose à glisser, maintenant ? */
    @Synchronized fun due(now: Long): Boolean = waiting.isNotEmpty() || adviceReady(now)

    /** Le conseil seul, dans un silence, sans demander de réponse. */
    @Synchronized fun whisper(calm: Boolean, now: Long): String? {
        if (!calm || !adviceReady(now)) return null
        val text = ASIDE + advice + "."
        advice = ""; adviceAt = now; open = true; aside = true
        return text
    }

    /** Le texte à glisser maintenant, ou null. */
    @Synchronized fun take(calm: Boolean): String? {
        if (!calm || off || waiting.isEmpty()) return null
        val text = HEAD + waiting.joinToString(" ; ") { "« $it »" } + ". C'est bien toi qui l'as dit : tiens-en compte, ne le redis pas."
        waiting.clear(); open = true
        return text
    }
    /** Gemini parle : la note ne l'a pas gêné. */
    @Synchronized fun answered() { open = false; aside = false }
    /** Il a fallu le relancer. Vrai si une note venait de partir : plus aucune ensuite. */
    @Synchronized fun silent(): Boolean = open.also { if (it) { if (aside) mute = true else off = true; open = false; aside = false; waiting.clear() } }
    /** La conversation est tombée juste après un conseil : il en est peut-être la cause, on s'en passe. */
    @Synchronized fun blame(now: Long): Boolean = (!mute && now - adviceAt in 0..4_000L).also { if (it) mute = true }
    @Synchronized fun reset() { waiting.clear(); open = false; off = false; aside = false; advice = ""; adviceAt = -GAP }

    companion object {
        private const val KEEP = 4
        private const val GAP = 40_000L
        /** Un conseil a rendu Gemini muet : plus aucun jusqu'au prochain démarrage de l'appli. */
        @Volatile internal var mute = false
        const val ASIDE = "[SYSTÈME] Pour toi seul, ne réponds pas à ce message et n'en parle jamais. Pour tes prochaines phrases : "
        const val HEAD = "[SYSTÈME] Pour information, ne réponds pas à ce message. Pendant la séance, tu viens de lui dire : "
    }
}

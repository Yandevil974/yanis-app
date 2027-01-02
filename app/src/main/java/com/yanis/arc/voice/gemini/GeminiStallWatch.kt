package com.yanis.arc.voice.gemini

/**
 * Surveille les silences de Gemini : une demande entendue, ou un résultat d'outil, doit être suivi d'une réponse.
 * D'abord une relance discrète, puis l'abandon : l'utilisateur n'attend jamais sans fin. Pur : testable, l'heure est fournie.
 */
class GeminiStallWatch(private val nudgeMs: Long = 7_000L, private val giveUpMs: Long = 6_000L) {
    enum class Action { NONE, NUDGE, GIVE_UP }

    private var since = 0L          // 0 : rien n'est attendu
    private var nudged = false
    private var running = 0
    private var words = 0
    private var speaking = false
    private var told = false
    private var doneAt = -SETTLE_MS

    /** Dernier outil resté sans réponse parlée, et son résultat. */
    var tool: String? = null
        private set
    var result: String? = null
        private set

    /** Les mots entendus depuis la dernière réponse. */
    var question = ""
        private set

    val toolRunning: Boolean get() = running > 0
    val waiting: Boolean get() = running > 0 || (since != 0L && (result != null || words >= 2))

    fun heard(text: String, now: Long) {
        // La transcription arrive parfois après le début de la réponse : elle ne concerne alors plus une attente.
        if (text.isBlank() || speaking || now - doneAt < SETTLE_MS) return
        question = (question + text).takeLast(300)
        words += text.trim().split(Regex("\\s+")).size
        since = now; nudged = false
    }

    fun toolStarted() { running++ }

    /** [expectsSpeech] : faux quand l'outil ouvre une appli, la suite se passe alors ailleurs. */
    fun toolAnswered(name: String, message: String, now: Long, expectsSpeech: Boolean = true) {
        running = (running - 1).coerceAtLeast(0)
        if (!expectsSpeech) { clear(); return }
        told = false; tool = name; result = message; since = now; nudged = false; speaking = false
    }

    /** Texte confié à Gemini pour être dit : s'il reste muet, une seule relance, jamais d'abandon de la conversation. */
    fun delivered(now: Long) {
        if (running > 0 || waiting) return
        since = now; nudged = false; speaking = false; result = ""; told = true
    }

    fun responded() { speaking = true; clear() }
    fun turnEnded(now: Long) { if (speaking) { speaking = false; doneAt = now } }
    fun interrupted() { speaking = false; doneAt = -SETTLE_MS }
    fun reset() { clear(); running = 0; speaking = false; doneAt = -SETTLE_MS }

    /** Attente écoulée depuis la demande ou le résultat ; 0 si rien n'est attendu. */
    fun waitedMs(now: Long): Long = if (since == 0L || !waiting || running > 0) 0L else now - since + (if (nudged) nudgeMs else 0L)

    fun check(now: Long): Action {
        if (running > 0 || !waiting) return Action.NONE
        // Sans outil en cause, un silence peut être voulu : bruit, télé, ou discussion avec quelqu'un d'autre.
        if (result == null && !Addressed.likely(question)) { if (now - since >= nudgeMs) clear(); return Action.NONE }
        if (!nudged) {
            if (now - since < nudgeMs) return Action.NONE
            nudged = true; since = now
            return Action.NUDGE
        }
        if (now - since < giveUpMs) return Action.NONE
        if (told) { clear(); return Action.NONE }
        // Deux silences sur une phrase où son nom n'est pas dit : elle n'était sans doute pas pour lui.
        if (result == null && !Addressed.byName(question)) { clear(); return Action.NONE }
        return Action.GIVE_UP
    }

    /** Silence voulu (il réfléchit, il fait sa série) : on attend, sans relancer ni raccrocher. */
    fun letGo() = clear()

    private fun clear() { since = 0L; nudged = false; words = 0; told = false; tool = null; result = null; question = "" }

    companion object {
        /**
         * Relance envoyée à Gemini. Elle cite la question : « réponds à la dernière demande » le renvoyait au dernier
         * TEXTE reçu, la phrase d'accueil avec la météo, au lieu de ce que l'utilisateur venait de dire.
         */
        fun nudge(question: String, hasResult: Boolean): String {
            val q = question.replace(Regex("[\\[\\]«»\\s]+"), " ").trim()
            return "[SYSTÈME] " + (if (q.isEmpty()) "" else "Yanis vient de dire : « $q ». ") +
                (if (hasResult) "Le résultat est arrivé : dis-le maintenant à voix haute, sans lancer autre chose."
                else "Si cela s'adresse à toi, réponds maintenant ; sinon reste silencieux.") + " Ne répète ni l'accueil ni la météo."
        }

        private const val SETTLE_MS = 3_000L

        /** Temps laissé à un outil avant de dire franchement qu'il n'a pas répondu. */
        fun toolLimitMs(name: String): Long = when (name) {
            GeminiTools.SPORT_STATUS, GeminiTools.MEAL_PLAN, GeminiTools.AGENDA_FREE, GeminiTools.NEXT_EVENTS,
            GeminiTools.LIST_REMINDERS, GeminiTools.PHONE_STATUS, GeminiTools.SITUATION, GeminiTools.INITIATIVE -> 7_000L
            GeminiTools.WEB_SEARCH, GeminiTools.MORNING_BRIEF, GeminiTools.CONFIRM_PENDING, GeminiTools.PROJECT_DO, GeminiTools.ASK_CLAUDE, GeminiTools.PLACE_DO, GeminiTools.SPORT_COACH -> 25_000L
            else -> 15_000L
        }

        /** Résultats qui peuvent être lus tels quels par la voix du téléphone si Gemini reste muet. */
        private val readable = setOf(GeminiTools.SPORT_STATUS, GeminiTools.MEAL_PLAN, GeminiTools.AGENDA_FREE, GeminiTools.LEAVE_BY,
            GeminiTools.NEXT_EVENTS, GeminiTools.LIST_REMINDERS, GeminiTools.PHONE_STATUS, GeminiTools.REMIND_AT, GeminiTools.REMIND_IN, GeminiTools.SPORT_COACH)

        fun fallbackSpeech(tool: String?, result: String?): String =
            if (tool in readable && !result.isNullOrBlank()) com.yanis.arc.brain.SpokenClean.of(result)
            else "Gemini ne répond pas. Redemandez-moi dans un instant."
    }
}

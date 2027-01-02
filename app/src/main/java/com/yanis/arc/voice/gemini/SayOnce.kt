package com.yanis.arc.voice.gemini

/**
 * « J'ouvre Spotify » ne se dit qu'une fois. Gemini parle souvent avant d'agir, puis encore après le résultat de l'outil.
 * Pur : testable.
 */
object SayOnce {
    private val more = Regex("\\b(et|puis|ensuite|aussi|après|apres|quand|combien|quel|quelle|quels|quelles|pourquoi|comment)\\b|\\?", RegexOption.IGNORE_CASE)

    /** Une seule demande simple : après l'avoir annoncée, il ne reste rien à dire. */
    fun single(heard: String): Boolean = heard.isNotBlank() && heard.trim().split(Regex("\\s+")).size <= 14 && !more.containsMatchIn(heard)

    /** Ajouté au résultat d'une action réussie déjà annoncée à voix haute. */
    const val ALREADY = " Tu viens de l'annoncer à voix haute : ne le redis pas et n'ajoute rien, sauf s'il reste une autre demande ou une information que tu n'as pas encore dite."

    private fun list(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        .split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
    private fun words(s: String) = list(s).filter { it.length > 2 }.toSet()
    private fun project(s: String) = s.startsWith("Projet pour ") || s.startsWith("Réponse à l'atelier")

    /**
     * [b] renvoie le récapitulatif [a] déjà lu. Pour un message ou un appel : mot pour mot, une correction ne doit jamais être perdue.
     * Pour l'atelier : quelques petits mots en moins sont tolérés, jamais un mot nouveau.
     */
    fun same(a: String, b: String): Boolean {
        if (list(a) == list(b)) return true
        val x = words(a); val y = words(b)
        return project(a) && project(b) && y.isNotEmpty() && numbers(a) == numbers(b) && x.containsAll(y) && y.size >= 0.85 * x.size
    }
    private fun numbers(s: String) = Regex("\\d+").findAll(s).map { it.value }.toList()

    /** Le récapitulatif vient d'être dit en entier (ou presque) dans ce tour : il ne reste qu'à demander l'accord. */
    fun covers(said: String, recap: String): Boolean {
        val r = words(recap)
        return r.isNotEmpty() && numbers(said).containsAll(numbers(recap)) && words(said).intersect(r).size >= (if (project(recap)) 0.85 else 1.0) * r.size
    }
    /** La série vient d'être dite : les mêmes chiffres sont déjà sortis. */
    fun coversNumbers(said: String, recap: String): Boolean = numbers(recap).let { it.size >= 2 && numbers(said).containsAll(it) }
    const val ASK_SPORT = "RIEN N'EST ENCORE NOTÉ. Tu viens de dire cette série à voix haute : ne la relis pas. Demande seulement son accord en quelques mots (« Je note ? » ou une autre tournure), puis attends en silence."
    const val ASK_ONLY = "RIEN N'EST ENCORE PARTI. Tu viens de lire cette demande à voix haute : ne la relis pas. Demande seulement son accord en trois mots, avec une tournure nouvelle, sans « oui », « d'accord », « valide » ni « c'est bon », puis attends."

    /** « C'est transmis à l'atelier » dit alors que rien n'est parti. Une question ou une condition n'est pas une affirmation. */
    fun claimsSent(reply: String): Boolean = reply.split(Regex("(?<=[.!?])\\s+")).any { s ->
        val t = s.lowercase()
        "atelier" in t && !t.trimEnd().endsWith("?") && Regex("(c'est|j'ai|est|a été|viens de) (\\p{L}+ment |bien |déjà )?(l')?(transmi|envoy|parti)").containsMatchIn(t.replace('’', '\'')) &&
            !Regex("\\b(si|dès|quand|rien|pas|n'est|sera)\\b").containsMatchIn(t.replace('’', '\''))
    }
    const val NOT_SENT = "[SYSTÈME] Vérification du téléphone : rien n'est parti à l'atelier à l'instant, aucun outil n'a réussi. Dis simplement que ce n'était pas encore parti, puis appelle project_do " +
        "(answer pour sa réponse à la maquette ou à la question, send pour une nouvelle demande) avec ses mots exacts. Si tu parlais d'une demande plus ancienne, ne dis rien."

    /** Actions dont l'annonce suffit. Les autres (rappel posé, message, résultat) gardent leur réponse. */
    val simple = setOf(GeminiTools.OPEN_APP, GeminiTools.APP_SEARCH, GeminiTools.WEB_SITE, GeminiTools.NAVIGATE, GeminiTools.PLAY_MUSIC, GeminiTools.MEDIA_CONTROL,
        GeminiTools.SET_VOLUME, GeminiTools.FLASHLIGHT, GeminiTools.SCREEN_NAV, GeminiTools.HANDISPORT_OPEN, GeminiTools.CALL_CONTACT, GeminiTools.SPORT_DO)

    fun mute(tool: String, ok: Boolean, spoke: Boolean, heard: String): Boolean = ok && spoke && tool in simple && single(heard)
}

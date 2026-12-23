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

    /** Actions dont l'annonce suffit. Les autres (rappel posé, message, résultat) gardent leur réponse. */
    val simple = setOf(GeminiTools.OPEN_APP, GeminiTools.APP_SEARCH, GeminiTools.WEB_SITE, GeminiTools.NAVIGATE, GeminiTools.PLAY_MUSIC, GeminiTools.MEDIA_CONTROL,
        GeminiTools.SET_VOLUME, GeminiTools.FLASHLIGHT, GeminiTools.SCREEN_NAV, GeminiTools.HANDISPORT_OPEN, GeminiTools.CALL_CONTACT, GeminiTools.SPORT_DO)

    fun mute(tool: String, ok: Boolean, spoke: Boolean, heard: String): Boolean = ok && spoke && tool in simple && single(heard)
}

package com.yanis.arc.voice.gemini

/**
 * Le chrono de Fitness annonce 1 minute, 30, 15, puis 5, 4, 3, 2, 1 et le départ. Pendant ces annonces, YANIS se tait,
 * et le micro n'écoute pas le haut-parleur du téléphone (sinon « cinq, quatre… » passerait pour une réponse). Pur : testable.
 */
object SportClock {
    private val marks = longArrayOf(60_000L, 30_000L, 15_000L)
    /** Une annonce est en train d'être dite. */
    fun speaking(now: Long, restUntil: Long): Boolean {
        if (restUntil <= 0L) return false
        val left = restUntil - now
        return left in -1_800L..5_300L || marks.any { left in (it - 1_900L)..(it + 100L) }
    }
    /** Une annonce est en cours, ou tombe dans moins de [aheadMs] : ne pas commencer une phrase. */
    fun near(now: Long, restUntil: Long, aheadMs: Long = 7_000L): Boolean {
        if (restUntil <= 0L) return false
        val left = restUntil - now
        return speaking(now, restUntil) || left in 0L..(5_300L + aheadMs) || marks.any { left in it..(it + aheadMs) }
    }
}

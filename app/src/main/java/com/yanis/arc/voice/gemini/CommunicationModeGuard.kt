package com.yanis.arc.voice.gemini

/** Ne prend le mode que s'il est libre ; ne restaure pas par-dessus un autre mode. */
class CommunicationModeGuard(
    private val read: () -> Int,
    private val write: (Int) -> Unit,
    private val normal: Int,
    private val communication: Int
) {
    private var owned = false
    fun enter(): Boolean {
        check(!owned)
        return try {
            if (read() != normal) return false
            // Considère le mode comme acquis avant l'écriture pour nettoyer en cas d'exception.
            owned = true
            write(communication)
            if (read() == communication) true else { release(); false }
        } catch (_: Exception) {
            release()
            false
        }
    }
    fun release() {
        if (!owned) return
        try {
            if (read() == communication) write(normal)
        } catch (_: Exception) {
            // Android peut avoir retiré l'accès ; ne pas écraser une autre session.
        } finally { owned = false }
    }
}

package com.yanis.arc.voice

/** Mesures locales d'un seul tour ; rien n'est envoyé ou conservé. */
internal class VoiceTurnTiming {
    data class Durations(val recognitionMs: Long, val thinkingMs: Long, val speechStartMs: Long)
    private var turn: Long? = null
    private var speechEnd: Long? = null
    private var recognized: Long? = null
    private var reply: Long? = null

    fun start(id: Long) { turn = id; speechEnd = null; recognized = null; reply = null }
    fun speechEnded(id: Long, now: Long) { if (id == turn && speechEnd == null) speechEnd = now }
    fun recognized(id: Long, now: Long) { if (id == turn && recognized == null) recognized = now }
    fun replyReady(id: Long, now: Long) { if (id == turn && reply == null) reply = now }
    fun speechStarted(id: Long, now: Long): Durations? {
        if (id != turn) return null
        val a = speechEnd ?: return null
        val b = recognized ?: return null
        val c = reply ?: return null
        if (a > b || b > c || c > now) return null
        return Durations(b - a, c - b, now - c)
    }
    fun clear() { turn = null; speechEnd = null; recognized = null; reply = null }
}

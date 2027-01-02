package com.yanis.arc.control

import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

/**
 * Une question à la fois par sujet, avec une limite de temps. Si la précédente n'a pas encore sa réponse, on attend celle-là
 * au lieu d'en poser une autre : une appli bloquée ne s'étouffe pas sous les questions. Pur : testable.
 */
class OneAtATime(private val start: (Runnable) -> Unit, private val now: () -> Long = { System.nanoTime() / 1_000_000L }) {
    private class Flight(val task: FutureTask<Any?>, val at: Long)
    private val flights = HashMap<String, Flight>()

    @Suppress("UNCHECKED_CAST")
    fun <T> within(key: String, ms: Long, ask: () -> T?): T? {
        var mine: FutureTask<Any?>? = null
        val task = synchronized(flights) {
            flights.entries.removeAll { it.value.task.isDone }
            val old = flights[key]?.takeIf { now() - it.at < STUCK_MS }
            old?.task ?: FutureTask<Any?> { ask() }.also { mine = it; flights[key] = Flight(it, now()) }
        }
        mine?.let { t -> if (runCatching { start(t) }.isFailure) { synchronized(flights) { flights.remove(key) }; return null } }
        return try { task.get(ms, TimeUnit.MILLISECONDS) as T? } catch (_: Exception) { null }
    }

    companion object { /** Au-delà, la question est perdue : on en pose une nouvelle. */ private const val STUCK_MS = 30_000L }
}

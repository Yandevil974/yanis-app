package com.yanis.arc.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Carnet local de YANIS (sur le téléphone, jamais envoyé ailleurs) :
 *  - messages annoncés qui attendent peut-être une réponse,
 *  - promesses repérées (« je te rappelle demain ») dans tes réponses envoyées par YANIS ou dans les messages reçus,
 *  - quelques-uns de tes vrais messages envoyés par YANIS, pour garder ton style,
 *  - un instantané par jour (séances, repas) pour le bilan de la semaine.
 * La logique est pure (State) et testable sans téléphone.
 */
object Ledger {
    private const val DAY = 86_400_000L

    /** [asked]/[askedAt] : relances déjà faites. [opened] : la notification a été ouverte ou l'appli lue, donc plus de relance. */
    data class Open(val who: String, val app: String, val at: Long, val snippet: String,
        val asked: Int = 0, val askedAt: Long = 0L, val opened: Boolean = false)
    data class Promise(val who: String, val text: String, val at: Long, val mine: Boolean, val asked: Int = 0, val askedAt: Long = 0L)
    data class Day(val date: String, val planned: Int, val done: Int, val meals: Boolean)
    data class State(
        val open: List<Open> = emptyList(),
        val promises: List<Promise> = emptyList(),
        val style: List<String> = emptyList(),
        val days: List<Day> = emptyList(),
        val promisesMade: Int = 0,
        val promisesKept: Int = 0
    ) {
        fun addOpen(o: Open, now: Long): State {
            val kept = open.filter { now - it.at < 3 * DAY && !(it.who.equals(o.who, true) && it.app == o.app) }
            return copy(open = (kept + o).takeLast(12))
        }

        /** Une réponse envoyée à [who] : plus de message en attente pour lui. */
        fun replied(who: String): State =
            copy(open = open.filterNot { it.who.equals(who.trim(), true) })

        /** Conversation ouverte par l'utilisateur : le message reste listé, mais n'est plus relancé. */
        fun markOpened(who: String, app: String): State =
            copy(open = open.map { if (it.who.equals(who, true) && it.app == app) it.copy(opened = true) else it })

        fun clearOpen(who: String?): State =
            if (who.isNullOrBlank()) copy(open = emptyList()) else replied(who)

        fun addPromise(p: Promise): State {
            if (promises.any { it.who.equals(p.who, true) && it.text == p.text }) return this
            return copy(
                promises = (promises + p).takeLast(15),
                promisesMade = promisesMade + if (p.mine) 1 else 0
            )
        }

        /** Une promesse tenue ou réglée. Sans nom : toutes. Renvoie l'état et le nombre retiré. */
        fun keepPromise(who: String?): Pair<State, Int> {
            val gone = if (who.isNullOrBlank()) promises else promises.filter { it.who.equals(who.trim(), true) }
            val mineGone = gone.count { it.mine }
            return copy(promises = promises - gone.toSet(), promisesKept = promisesKept + mineGone) to gone.size
        }

        fun addStyle(text: String): State {
            val t = text.replace(Regex("\\s+"), " ").trim().take(200)
            if (t.length < 8 || style.contains(t)) return this
            return copy(style = (style + t).takeLast(12))
        }

        fun snapshot(d: Day): State = copy(days = (days.filterNot { it.date == d.date } + d).sortedBy { it.date }.takeLast(21))

        fun toJson(): String = JSONObject()
            .put("open", JSONArray(open.map { JSONObject().put("w", it.who).put("a", it.app).put("t", it.at).put("s", it.snippet).put("k", it.asked).put("l", it.askedAt).put("o", it.opened) }))
            .put("promises", JSONArray(promises.map { JSONObject().put("w", it.who).put("x", it.text).put("t", it.at).put("m", it.mine).put("k", it.asked).put("l", it.askedAt) }))
            .put("style", JSONArray(style))
            .put("days", JSONArray(days.map { JSONObject().put("d", it.date).put("p", it.planned).put("n", it.done).put("m", it.meals) }))
            .put("made", promisesMade).put("kept", promisesKept).toString()
    }

    fun parse(json: String?): State {
        if (json.isNullOrBlank()) return State()
        val j = runCatching { JSONObject(json) }.getOrNull() ?: return State()
        fun <T> arr(key: String, f: (JSONObject) -> T?): List<T> = j.optJSONArray(key)?.let { a ->
            (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(f) }
        }.orEmpty()
        return State(
            open = arr("open") { Open(it.optString("w"), it.optString("a"), it.optLong("t"), it.optString("s"), it.optInt("k"), it.optLong("l"), it.optBoolean("o")) },
            promises = arr("promises") { Promise(it.optString("w"), it.optString("x"), it.optLong("t"), it.optBoolean("m"), it.optInt("k"), it.optLong("l")) },
            style = j.optJSONArray("style")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty(),
            days = arr("days") { Day(it.optString("d"), it.optInt("p"), it.optInt("n"), it.optBoolean("m")) },
            promisesMade = j.optInt("made"), promisesKept = j.optInt("kept")
        )
    }

    private val promisePattern = Regex(
        "(je (te |t')?(rappelle|appelle|recontacte|reviens|r[ée]ponds|envoie|l'envoie|tiens au courant|dis|redis|[ée]cris|passe)|" +
            "je m'en occupe|je m'y mets|je te l'envoie|rappelle[- ]moi|on se (rappelle|appelle|voit)|" +
            "(il|elle) (me |te )?(rappelle|appelle|envoie|r[ée]pond)|(tu|vous) (me )?(rappelles|appelles|envoies|r[ée]ponds))",
        RegexOption.IGNORE_CASE
    )

    /** La phrase qui contient une promesse, ou null. Pure : testable. */
    fun detectPromise(text: String): String? {
        val t = text.replace(Regex("\\s+"), " ").trim()
        if (t.length < 8) return null
        val sentences = t.split(Regex("(?<=[.!?…])\\s+")).filter { it.isNotBlank() }
        return sentences.firstOrNull { promisePattern.containsMatchIn(it) }?.trim()?.take(140)
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("yanis_ledger", Context.MODE_PRIVATE)

    @Synchronized fun load(ctx: Context): State = parse(prefs(ctx).getString("state", null))

    @Synchronized fun update(ctx: Context, f: (State) -> State): State {
        val next = f(load(ctx))
        prefs(ctx).edit().putString("state", next.toJson()).apply()
        return next
    }
}

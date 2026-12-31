package com.yanis.arc.data

import android.content.Context
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDateTime

/**
 * Habitudes apprises à partir de ce que l'utilisateur demande à YANIS (jamais d'espionnage des autres applis),
 * et rappels reposés plusieurs fois. Tout reste sur le téléphone. Logique pure testable : [Habits].
 */
object HabitRoutines {
    private const val WINDOW_MIN = 50
    private const val NEED_DAYS = 3
    private const val KEEP_DAYS = 28L

    data class Hit(val day: String, val weekend: Boolean, val minute: Int)

    object Habits {
        private fun weekend(d: DayOfWeek) = d == DayOfWeek.SATURDAY || d == DayOfWeek.SUNDAY

        fun hit(now: LocalDateTime) = Hit(now.toLocalDate().toString(), weekend(now.dayOfWeek), now.hour * 60 + now.minute)

        fun add(map: Map<String, List<Hit>>, label: String, now: LocalDateTime): Map<String, List<Hit>> {
            val h = hit(now)
            val keep = map[label].orEmpty().filter { java.time.LocalDate.parse(it.day).isAfter(now.toLocalDate().minusDays(KEEP_DAYS)) }
            return map + (label to (keep + h).takeLast(30))
        }

        /** Habitudes de l'heure actuelle : au moins 3 jours différents, même type de jour, à ±50 minutes. */
        fun due(map: Map<String, List<Hit>>, now: LocalDateTime): List<String> {
            val me = hit(now)
            return map.filter { (_, hits) ->
                hits.filter { it.weekend == me.weekend && kotlin.math.abs(it.minute - me.minute) <= WINDOW_MIN && it.day != me.day }
                    .map { it.day }.distinct().size >= NEED_DAYS
            }.keys.take(2)
        }

        /** Un rappel posé plusieurs fois avec le même texte, c'est qu'il est repoussé. */
        fun repeats(times: List<Long>, now: Long): Int = times.count { now - it < 14 * 86_400_000L }
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("yanis_routines", Context.MODE_PRIVATE)

    @Synchronized private fun load(ctx: Context): Map<String, List<Hit>> {
        val j = runCatching { JSONObject(prefs(ctx).getString("habits", "{}") ?: "{}") }.getOrNull() ?: return emptyMap()
        return j.keys().asSequence().associateWith { k ->
            val a = j.optJSONArray(k)
            (0 until (a?.length() ?: 0)).mapNotNull { i -> a?.optJSONArray(i)?.let { Hit(it.optString(0), it.optBoolean(1), it.optInt(2)) } }
        }
    }

    @Synchronized fun record(ctx: Context, label: String, now: LocalDateTime = LocalDateTime.now()) {
        val next = Habits.add(load(ctx), label.take(60), now)
        val j = JSONObject()
        next.forEach { (k, v) -> j.put(k, org.json.JSONArray(v.map { org.json.JSONArray().put(it.day).put(it.weekend).put(it.minute) })) }
        prefs(ctx).edit().putString("habits", j.toString()).apply()
    }

    /** Pour le portrait : demande → (jour, minute). */
    fun asks(ctx: Context): Map<String, List<Pair<String, Int>>> = load(ctx).mapValues { (_, v) -> v.map { it.day to it.minute } }

    /** Pour le portrait : rappels reposés ces 14 derniers jours. */
    @Synchronized fun repeated(ctx: Context, now: Long = System.currentTimeMillis()): Map<String, Int> {
        val j = runCatching { JSONObject(prefs(ctx).getString("reminders", "{}") ?: "{}") }.getOrDefault(JSONObject())
        return j.keys().asSequence().associateWith { k -> val a = j.optJSONArray(k); Habits.repeats((0 until (a?.length() ?: 0)).map { a!!.optLong(it) }, now) }
    }

    /** Note de début de conversation : à proposer en une phrase, jamais à faire sans accord. */
    fun dueNote(ctx: Context, now: LocalDateTime = LocalDateTime.now()): List<String> {
        val due = Habits.due(load(ctx), now)
        if (due.isEmpty()) return emptyList()
        return listOf("Habitude à cette heure : Yanis demande souvent « " + due.joinToString(" » ou « ") + " » vers maintenant. " +
            "Si c'est naturel, propose-le en une phrase au bon moment, sans le faire sans son accord, et abandonne s'il dit non.")
    }

    /** Compte combien de fois ce rappel a été posé ces 14 derniers jours (celui-ci inclus). */
    @Synchronized fun noteReminder(ctx: Context, text: String, now: Long = System.currentTimeMillis()): Int {
        val key = text.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim().take(60)
        if (key.isEmpty()) return 1
        val j = runCatching { JSONObject(prefs(ctx).getString("reminders", "{}") ?: "{}") }.getOrDefault(JSONObject())
        val list = (0 until (j.optJSONArray(key)?.length() ?: 0)).map { j.getJSONArray(key).getLong(it) }
            .filter { now - it < 14 * 86_400_000L } + now
        j.put(key, org.json.JSONArray(list.takeLast(10)))
        prefs(ctx).edit().putString("reminders", j.toString()).apply()
        return Habits.repeats(list, now)
    }
}

package com.yanis.arc.data

import android.content.Context
import org.json.JSONObject
import java.time.LocalDate

/** Compteurs de la semaine tirés du journal de panne : jamais de paroles ni de noms, seulement des étapes et des nombres. */
object WeekStats {
    data class Count(val n: Int, val maxMs: Long)

    fun key(day: LocalDate, kind: String, detail: String) = "$day|$kind|${detail.replace('|', ' ').take(60)}"

    fun add(map: Map<String, Count>, key: String, ms: Long, today: LocalDate): Map<String, Count> {
        val from = today.minusDays(7).toString()
        val kept = map.filterKeys { it.substringBefore('|') > from }
        val c = kept[key] ?: Count(0, 0L)
        return (kept + (key to Count(c.n + 1, maxOf(c.maxMs, ms)))).entries.toList().takeLast(400).associate { it.key to it.value }
    }

    fun problems(map: Map<String, Count>): Int = map.filterKeys { !it.contains("|START|") && !it.contains("|TOOL_OK|") }.values.sumOf { it.n }

    /** Une ligne par sorte de problème, la plus fréquente d'abord. */
    fun summary(map: Map<String, Count>): String {
        val by = map.entries.groupBy { it.key.substringAfter('|') }.map { (k, v) -> Triple(k, v.sumOf { it.value.n }, v.maxOf { it.value.maxMs }) }
        fun total(kind: String) = by.filter { it.first.startsWith("$kind|") }.sumOf { it.second }
        val lines = by.filter { !it.first.startsWith("START|") && !it.first.startsWith("TOOL_OK|") }.sortedByDescending { it.second }.take(15)
        return "Conversations : ${total("START")}. Outils réussis : ${total("TOOL_OK")}.\n" + lines.joinToString("\n") { (k, n, ms) ->
            "- ${k.substringBefore('|')} ${k.substringAfter('|')} : $n fois" + if (ms > 0) ", au pire $ms ms" else "" }
    }

    fun toJson(m: Map<String, Count>): String = JSONObject().apply { m.forEach { (k, c) -> put(k, "${c.n};${c.maxMs}") } }.toString()
    fun parse(s: String?): Map<String, Count> = runCatching {
        val o = JSONObject(s ?: "{}")
        o.keys().asSequence().associateWith { k -> o.getString(k).split(';').let { Count(it[0].toInt(), it[1].toLong()) } }
    }.getOrDefault(emptyMap())

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("yanis_semaine", Context.MODE_PRIVATE)
    @Synchronized fun load(ctx: Context) = parse(prefs(ctx).getString("m", null))
    @Synchronized fun note(ctx: Context, kind: String, detail: String, ms: Long) {
        val today = LocalDate.now()
        prefs(ctx).edit().putString("m", toJson(add(load(ctx), key(today, kind, if (kind == "TOOL_OK" || kind == "START") "" else detail), ms, today))).apply()
    }
}

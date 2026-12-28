package com.yanis.arc.briefing

import android.content.Context
import com.yanis.arc.control.SportBridge
import com.yanis.arc.control.SportCoach
import com.yanis.arc.data.MonthPoint
import java.time.LocalDate
import org.json.JSONObject

/** Ce que Fitness sait de son objectif, avec un relevé des 1RM par mois gardé sur le téléphone. */
object MonthPointData {
    fun read(ctx: Context, today: LocalDate): String? {
        val report = SportBridge.coach(ctx) ?: return null
        fun say(what: String) = SportCoach.spoken(report, what, today.toString())
        val goal = say("objectif")
        if (!goal.ok) return null
        val now = report.optJSONArray("strength")?.let { a ->
            (0 until a.length()).mapNotNull { a.optJSONObject(it) }.associate { it.optString("lift") to it.optDouble("kg") }
        }.orEmpty().filter { it.key.isNotBlank() && it.value > 0 }
        val prefs = ctx.getSharedPreferences("yanis_point_mois", Context.MODE_PRIVATE)
        val month = today.toString().take(7)
        fun map(k: String): Map<String, Double> = runCatching { JSONObject(prefs.getString(k, "{}").orEmpty()) }.getOrNull()
            ?.let { o -> o.keys().asSequence().map { it.toString() }.associateWith { o.optDouble(it) } }.orEmpty()
        if (now.isNotEmpty()) {
            val edit = prefs.edit()
            if (prefs.getString("month", null).let { it != null && it != month }) edit.putString("before", JSONObject(map("now") as Map<*, *>).toString())
            edit.putString("month", month).putString("now", JSONObject(now as Map<*, *>).toString()).apply()
        }
        return goal.text + " " + say("progres").text + " " + say("1rm").text + " " + MonthPoint.compare(map("before"), now) + " " + report.optString("projection")
    }
}

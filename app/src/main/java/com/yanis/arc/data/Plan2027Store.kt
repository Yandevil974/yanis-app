package com.yanis.arc.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow

/** « Mon 2027 » gardé sur le téléphone, et ce que l'écran en montre. */
object Plan2027Store {
    private const val PREFS = "yanis_plan2027"

    /** Écran affiché : « map », « goal:i », « sub:i:j », « today », « week:n », ou null. */
    val view = MutableStateFlow<String?>(null)
    /** Change à chaque écriture, pour que l'écran se redessine. */
    val state = MutableStateFlow(Plan2027.State())

    @Synchronized fun load(ctx: Context): Plan2027.State =
        Plan2027.fromJson(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("state", null)).also { state.value = it }

    @Synchronized fun update(ctx: Context, change: (Plan2027.State) -> Plan2027.State): Plan2027.State {
        val next = change(load(ctx))
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("state", Plan2027.toJson(next)).apply()
        state.value = next
        return next
    }

    /** Les vraies séances, les progrès et l'objectif de Fitness. Hors du fil principal ; n'écrit que si quelque chose a changé. */
    fun syncSport(ctx: Context) {
        val today = java.time.LocalDate.now()
        val r = com.yanis.arc.control.SportBridge.coach(ctx, 2_000L)
        val rows = r?.optJSONArray("calendar")
        if (r != null && rows != null) {
            val fit = (0 until rows.length()).mapNotNull { rows.optJSONObject(it) }.map {
                Plan2027.Fit(it.optString("date"), it.optString("time"), it.optString("name"), it.optString("status"), it.optInt("minutes", 60))
            }
            val goalDate = runCatching { java.time.LocalDate.parse(r.optString("goalDate")) }.getOrNull()
            val old = load(ctx)
            val next = Plan2027.withFitness(old, fit, com.yanis.arc.control.SportCoach.progress(r), r.optString("goal"), goalDate, today)
            if (next != old) update(ctx) { Plan2027.withFitness(it, fit, com.yanis.arc.control.SportCoach.progress(r), r.optString("goal"), goalDate, today) }
            return
        }
        val s = (com.yanis.arc.control.SportBridge.fetch(ctx) as? com.yanis.arc.control.SportBridge.Fetch.Ok)?.summary ?: return
        if (s.date == today.toString() && s.today.any { it.status == "completed" } && load(ctx).started && !load(ctx).log(today).sport)
            update(ctx) { p -> Plan2027.edit(p, today) { it.copy(sport = true) } }
    }

    /** Objectif changé à la voix dans Fitness. */
    fun goalFromFitness(ctx: Context, text: String, date: String) {
        update(ctx) { Plan2027.followFitness(it, text, runCatching { java.time.LocalDate.parse(date) }.getOrNull()).copy(fitGoal = text.trim()) }
    }
}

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

    /** Une séance terminée dans Fitness aujourd'hui est comptée toute seule. Hors du fil principal. */
    fun syncSport(ctx: Context) {
        val s = (com.yanis.arc.control.SportBridge.fetch(ctx) as? com.yanis.arc.control.SportBridge.Fetch.Ok)?.summary ?: return
        val today = java.time.LocalDate.now()
        if (s.date == today.toString() && s.today.any { it.status == "completed" } && load(ctx).started && !load(ctx).log(today).sport)
            update(ctx) { p -> Plan2027.edit(p, today) { it.copy(sport = true) } }
    }
}

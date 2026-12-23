package com.yanis.arc.data

import android.content.Context

/** Réglages de l'IA proactive : tout reste sur le téléphone. */
object ProactivePrefs {
    private const val PREFS = "yanis_proactive"

    data class Home(val lat: Double, val lng: Double, val radiusM: Float)

    fun enabled(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("enabled", false)
    fun setEnabled(ctx: Context, v: Boolean) { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("enabled", v).apply() }

    fun home(ctx: Context): Home? {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!p.contains("home_lat") || !p.contains("home_lng")) return null
        return Home(java.lang.Double.longBitsToDouble(p.getLong("home_lat", 0L)), java.lang.Double.longBitsToDouble(p.getLong("home_lng", 0L)), p.getFloat("home_r", 150f))
    }
    fun setHome(ctx: Context, lat: Double, lng: Double) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong("home_lat", java.lang.Double.doubleToRawLongBits(lat))
            .putLong("home_lng", java.lang.Double.doubleToRawLongBits(lng)).putFloat("home_r", 150f).apply()
    }
    fun clearHome(ctx: Context) { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove("home_lat").remove("home_lng").apply() }

    /** Salle de sport, retenue à la voix sur place. */
    fun gym(ctx: Context): Home? = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("gym", null)?.split(';')?.mapNotNull { it.toDoubleOrNull() }
        ?.takeIf { it.size == 2 }?.let { Home(it[0], it[1], 150f) }
    fun setGym(ctx: Context, lat: Double, lng: Double) { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("gym", "$lat;$lng").apply() }
    fun clearGym(ctx: Context) { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove("gym").apply() }

    /** Noms des contacts prioritaires, séparés par des virgules. */
    fun priorityNames(ctx: Context): List<String> =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("priority", "").orEmpty()
            .split(',').map { it.trim() }.filter { it.isNotEmpty() }
    fun setPriorityNames(ctx: Context, raw: String) { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("priority", raw).apply() }

    /** Rappels sport : un seul passage par jour, à l'heure choisie, seulement s'il y a quelque chose d'utile à dire. */
    fun sportNudges(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("sport_nudges", true)
    fun setSportNudges(ctx: Context, v: Boolean) { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("sport_nudges", v).apply() }
    /** Minutes depuis minuit ; 17 h 30 par défaut. */
    /** Jour (AAAA-MM-JJ) où l'utilisateur a dit « stop » : plus de rappel sport ce jour-là. */
    fun sportQuietDay(ctx: Context): String = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("sport_quiet_day", "") ?: ""
    fun setSportQuietDay(ctx: Context, day: String) { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("sport_quiet_day", day).apply() }

    fun sportNudgeMinutes(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("sport_nudge_min", 17 * 60 + 30).coerceIn(0, 24 * 60 - 1)
    fun setSportNudgeMinutes(ctx: Context, v: Int) { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("sport_nudge_min", v.coerceIn(0, 24 * 60 - 1)).apply() }
}

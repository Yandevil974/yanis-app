package com.yanis.arc.voice.gemini

import android.content.Context

/**
 * Cerveau vocal utilisé : l'actuel (Gemini 2.5, essai, arrêt annoncé par Google au plus tôt le 31 mars 2027)
 * ou le nouveau (Gemini 4 Live, stable). Le changement se fait à la voix et se défait à la voix. Jamais en silence.
 */
object GeminiModels {
    const val CURRENT = "gemini-2.5-flash-native-audio-preview-12-2025"
    const val NEW = "gemini-4-live"

    /** Famille 4 : pas de « budget » de réflexion ; outils à déclarer bloquants pour attendre leur résultat. */
    fun isFour(model: String): Boolean = model.removePrefix("models/").startsWith("gemini-4-")

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("yanis_gemini_ui", Context.MODE_PRIVATE)
    fun selected(ctx: Context): String = (prefs(ctx).getString("model", null) ?: CURRENT).trim().ifEmpty { CURRENT }

    fun useNew(ctx: Context) {
        val now = selected(ctx)
        if (now != NEW) prefs(ctx).edit().putString("model_before", now).putString("model", NEW).apply()
    }

    /** Revient au modèle utilisé avant l'essai. */
    fun useOld(ctx: Context) {
        val before = prefs(ctx).getString("model_before", null)?.takeIf { it.isNotBlank() && !isFour(it) } ?: CURRENT
        prefs(ctx).edit().putString("model", before).remove("model_before").apply()
    }
}

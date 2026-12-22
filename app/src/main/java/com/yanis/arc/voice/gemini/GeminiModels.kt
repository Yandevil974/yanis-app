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
    /** Demandé par Yanis le 22/12/2026 : le nouveau devient le modèle par défaut. Fait une seule fois, pour respecter ensuite « reviens à l'ancien ». */
    fun selected(ctx: Context): String {
        val p = prefs(ctx)
        if (!p.getBoolean("four_default", false)) {
            val saved = p.getString("model", null)?.trim().orEmpty()
            p.edit().putBoolean("four_default", true).putString("model", afterUpdate(saved))
                .apply { if (saved.isNotEmpty() && !isFour(saved)) putString("model_before", saved) }.apply()
        }
        return (p.getString("model", null) ?: NEW).trim().ifEmpty { NEW }
    }

    /** Nom à dire à voix haute. */
    fun label(model: String): String = if (isFour(model)) "Gemini 4 Live, le nouveau"
        else if (model.removePrefix("models/").startsWith("gemini-2.5-")) "Gemini 2.5, l'ancien" else model.removePrefix("models/")

    /** Un modèle 4 déjà choisi est gardé ; tout autre laisse la place au nouveau. */
    fun afterUpdate(saved: String): String = if (isFour(saved)) saved else NEW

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

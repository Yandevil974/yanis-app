package com.yanis.arc.data

import android.content.Context
import com.yanis.arc.accessibility.YanisControlService
import com.yanis.arc.voice.gemini.GeminiScreenRules
import com.yanis.arc.voice.gemini.GeminiTools
import org.json.JSONArray
import org.json.JSONObject

/**
 * Un seul Yanis : ce qui a été demandé ou accordé, ce qui est resté sans réponse, et l'appli où il se trouve.
 * Complète le fil des échanges ([ConversationLog]). Tout reste sur le téléphone ; effacé avec « oublie notre conversation ».
 * Logique pure testable : [added], [section], [greeting].
 */
object OneYanis {
    data class Act(val at: Long, val what: String, val agreed: Boolean)
    data class Left(val at: Long, val summary: String)

    /** Au-delà, l'ancienne conversation est trop vieille pour être reprise telle quelle : seul le résumé sert. */
    const val RESUME_MS = 30 * 60_000L
    private const val ACT_MS = 24 * 3_600_000L
    private const val LEFT_MS = 2 * 3_600_000L
    private const val KEEP = 8

    private fun clean(s: String, max: Int) = s.replace(Regex("[\\[\\]«»\\s]+"), " ").trim().take(max)

    fun added(list: List<Act>, a: Act): List<Act> {
        val what = clean(a.what, 160)
        if (what.isEmpty() || GeminiTools.looksSecret(a.what)) return list
        return (list.filter { a.at - it.at < ACT_MS && it.what != what } + a.copy(what = what)).takeLast(KEEP)
    }

    private fun ago(at: Long, now: Long): String = ((now - at) / 60_000).let { m ->
        if (m < 2) "à l'instant" else if (m < 60) "il y a $m minutes" else "il y a ${m / 60} h"
    }

    /** Partie de la consigne : où il est, ce qui vient d'être fait, ce qui attend. Vide s'il n'y a rien à dire. */
    fun section(acts: List<Act>, left: Left?, place: String, now: Long): String {
        val fresh = acts.filter { now - it.at < ACT_MS }
        val parts = ArrayList<String>()
        if (place.isNotBlank()) parts.add(place)
        if (fresh.isNotEmpty()) parts.add("Actions récentes : " + fresh.joinToString(" ; ") {
            "${ago(it.at, now)}, ${if (it.agreed) "avec son accord" else "demandé"} : ${it.what}" } + ".")
        if (left != null && now - left.at < LEFT_MS) parts.add("Resté sans réponse de sa part ${ago(left.at, now)}, donc PAS fait : ${clean(left.summary, 220)}.")
        return parts.joinToString(" ")
    }

    /** Rouvert peu après un échange : c'est la même conversation, pas une nouvelle rencontre. */
    fun greeting(lastAt: Long, now: Long): String? = ((now - lastAt) / 60_000).takeIf { lastAt > 0 && it in 0..29 }?.let {
        "Yanis revient sur l'application ; vous vous parliez ${if (it < 2) "à l'instant" else "il y a $it minutes"}. Ni bonjour ni accueil : montre en une phrase très courte, avec tes propres mots, que tu es toujours là. " +
            "Ne redis rien de ce que tu lui as déjà dit, puis attends. "
    }

    fun toJson(list: List<Act>): String = JSONArray(list.map { JSONObject().put("t", it.at).put("w", it.what).put("y", it.agreed) }).toString()
    fun parse(json: String?): List<Act> = runCatching {
        val a = JSONArray(json ?: "[]")
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { Act(it.optLong("t"), it.optString("w"), it.optBoolean("y")) }
    }.getOrDefault(emptyList())

    // ---- téléphone
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("yanis_un_seul", Context.MODE_PRIVATE)

    @Synchronized fun act(ctx: Context, what: String, agreed: Boolean) {
        val p = prefs(ctx)
        p.edit().putString("acts", toJson(added(parse(p.getString("acts", null)), Act(System.currentTimeMillis(), what, agreed)))).apply()
    }

    /** La conversation s'est fermée alors qu'une demande attendait son oui. */
    @Synchronized fun leave(ctx: Context, summary: String) {
        if (summary.isBlank() || GeminiTools.looksSecret(summary)) return
        prefs(ctx).edit().putString("left", clean(summary, 220)).putLong("leftAt", System.currentTimeMillis()).apply()
    }
    @Synchronized fun settled(ctx: Context) { prefs(ctx).let { if (it.contains("left")) it.edit().remove("left").remove("leftAt").apply() } }
    @Synchronized fun clear(ctx: Context) { prefs(ctx).edit().clear().apply() }

    fun section(ctx: Context, place: String): String {
        val p = prefs(ctx)
        return section(parse(p.getString("acts", null)), p.getString("left", null)?.let { Left(p.getLong("leftAt", 0L), it) }, place, System.currentTimeMillis())
    }

    fun label(ctx: Context, pkg: String?): String? {
        if (pkg.isNullOrEmpty()) return null
        if (pkg == ctx.packageName) return "YANIS"
        // Banque, mots de passe, réglages : on ne dit pas qu'il y est. Écran d'accueil et clavier : ce n'est pas une appli.
        val own = pkg.startsWith("com.yanis.arc.")
        if (!own && GeminiScreenRules.isBlockedPackage(pkg) || listOf("systemui", "launcher", "inputmethod", "honeyboard").any { it in pkg }) return null
        return runCatching { ctx.packageManager.let { it.getApplicationLabel(it.getApplicationInfo(pkg, 0)).toString() } }.getOrNull()?.let { clean(it, 40) }
    }

    /** Dernière appli passée à l'écran, d'après l'accès à l'usage. [other] : YANIS lui-même est ignoré. null si Android ne le dit pas. */
    private fun lastUsed(ctx: Context, sinceMs: Long, other: Boolean): String? = runCatching {
        val usage = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as android.app.usage.UsageStatsManager
        val now = System.currentTimeMillis()
        val events = usage.queryEvents(now - sinceMs, now) ?: return null
        val e = android.app.usage.UsageEvents.Event()
        var last: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            @Suppress("DEPRECATION")
            if (e.eventType == android.app.usage.UsageEvents.Event.MOVE_TO_FOREGROUND && !(other && e.packageName == ctx.packageName)) last = e.packageName
        }
        last
    }.getOrNull()

    /** L'appli à l'écran maintenant. Jamais sur le fil principal. */
    fun here(ctx: Context): String? = label(ctx, runCatching { YanisControlService.foregroundPackage() }.getOrNull() ?: lastUsed(ctx, 30 * 60_000L, false))

    /** L'appli où il est, ou celle d'où il vient, au début d'une conversation. */
    fun from(ctx: Context): String? = label(ctx, lastUsed(ctx, 10 * 60_000L, true))
}

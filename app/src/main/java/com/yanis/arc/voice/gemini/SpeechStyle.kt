package com.yanis.arc.voice.gemini

import org.json.JSONArray
import org.json.JSONObject

/**
 * La façon de parler, apprise au fil des conversations et gardée sur le téléphone :
 * les tournures que YANIS a trop répétées (à changer) et les expressions de Yanis (à comprendre et à reprendre).
 * Pur : testable, l'heure est fournie.
 */
object SpeechStyle {
    /** Une tournure de YANIS, ou une expression de Yanis avec ce qu'elle veut dire ([means]). */
    data class Phrase(val text: String, val means: String, val count: Int, val at: Long)

    private const val DAY = 86_400_000L
    private const val WORN = 3

    fun norm(s: String): String = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        .replace(Regex("[^a-z0-9]+"), " ").trim()

    /** Compte les bouts de phrase de [reply] ; ceux qui portent un chiffre changent à chaque fois et ne comptent pas. */
    fun hearReply(list: List<Phrase>, reply: String, now: Long): List<Phrase> {
        val parts = reply.split(Regex("[.!?…;:,\\n]+")).map { it.replace(Regex("[\\[\\]«»\\s]+"), " ").trim() }
            .filter { p -> p.none { it.isDigit() } && norm(p).split(' ').size in 2..12 }.distinctBy { norm(it) }
        var out = list.filter { now - it.at < 6 * DAY }
        for (p in parts) {
            val k = norm(p); val old = out.firstOrNull { norm(it.text) == k }
            out = out.filter { it !== old } + Phrase(p.take(90), "", (old?.count ?: 0) + 1, now)
        }
        // Les plus répétées et les plus récentes restent.
        return if (out.size <= 160) out else out.sortedWith(compareBy({ it.count >= WORN }, { it.at })).takeLast(160)
    }

    /** Les tournures devenues des refrains. */
    fun worn(list: List<Phrase>, max: Int = 14): List<String> = list.filter { it.count >= WORN }.sortedByDescending { it.count }.take(max).map { it.text }

    /** Il a dit [said], et l'action [means] a vraiment été faite : cette expression est retenue. */
    fun learn(list: List<Phrase>, said: String, means: String, now: Long): List<Phrase> {
        val text = said.replace(Regex("[\\[\\]«»\\s]+"), " ").trim(); val k = norm(text)
        if (means.isBlank() || k.split(' ').size !in 1..9 || k.length !in 3..70 || GeminiTools.looksSecret(text)) return list
        if (GeminiConfirmation.isClearYes(text) && k.split(' ').size < 3) return list
        val key = shape(k); val old = list.firstOrNull { it.means == means && shape(norm(it.text)) == key }
        val next = list.filter { it !== old } + Phrase(text, means, (old?.count ?: 0) + 1, now)
        val mine = next.filter { it.means == means }.sortedWith(compareBy({ it.count }, { it.at })).takeLast(8)
        return (next.filter { it.means != means } + mine).takeLast(70)
    }

    /** Sans les chiffres : « fini, dix » et « fini, douze » sont la même expression. */
    private fun shape(k: String) = k.replace(Regex("\\b(\\d+|un|une|deux|trois|quatre|cinq|six|sept|huit|neuf|dix|onze|douze|treize|quatorze|quinze|seize|vingt|trente)\\b"), "#")

    fun known(list: List<Phrase>, said: String, means: String): Boolean {
        val k = shape(norm(said))
        return k.isNotEmpty() && list.any { it.means == means && shape(norm(it.text)).let { p -> p.length >= 3 && Regex("(^| )" + Regex.escape(p) + "( |$)").containsMatchIn(k) } }
    }

    fun forget(list: List<Phrase>, topic: String): List<Phrase> {
        val k = norm(topic)
        if (Regex("vocabulaire|expression|facon de parler").containsMatchIn(k)) return emptyList()
        return if (k.length < 3) list else list.filterNot { k in norm(it.text) }
    }

    /** Ce qui est donné à la voix au début de chaque conversation. */
    fun notes(mine: List<Phrase>, worn: List<String>): List<String> = listOfNotNull(
        mine.groupBy { it.means }.entries.takeIf { it.isNotEmpty() }?.joinToString(" ; ", "Vocabulaire appris de Yanis, ses expressions et leur sens : ") { (m, l) ->
            "$m = " + l.sortedByDescending { it.count }.take(6).joinToString(", ") { "« ${it.text} »" } },
        worn.takeIf { it.isNotEmpty() }?.joinToString(", ", "Tournures que tu as trop répétées ces derniers jours, à remplacer par d'autres (sauf un nom d'exercice, de séance ou d'aliment) : ") { "« $it »" }
    )

    fun toJson(list: List<Phrase>): String = JSONArray(list.map { JSONObject().put("t", it.text).put("m", it.means).put("n", it.count).put("a", it.at) }).toString()
    fun parse(json: String?): List<Phrase> = runCatching {
        val a = JSONArray(json ?: "[]")
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { Phrase(it.optString("t"), it.optString("m"), it.optInt("n", 1), it.optLong("a")) }
    }.getOrDefault(emptyList())

    // ---- téléphone
    private fun prefs(ctx: android.content.Context) = ctx.getSharedPreferences("yanis_parler", android.content.Context.MODE_PRIVATE)
    private fun load(ctx: android.content.Context, k: String) = parse(prefs(ctx).getString(k, null))
    private fun save(ctx: android.content.Context, k: String, l: List<Phrase>) = prefs(ctx).edit().putString(k, toJson(l)).apply()
    @Synchronized fun spoke(ctx: android.content.Context, reply: String) = save(ctx, "said", hearReply(load(ctx, "said"), reply, System.currentTimeMillis()))
    @Synchronized fun learned(ctx: android.content.Context, said: String, means: String) = save(ctx, "mine", learn(load(ctx, "mine"), said, means, System.currentTimeMillis()))
    @Synchronized fun knows(ctx: android.content.Context, said: String, means: String) = known(load(ctx, "mine"), said, means)
    @Synchronized fun notes(ctx: android.content.Context): List<String> = notes(load(ctx, "mine"), worn(load(ctx, "said")))
    /** Les dernières phrases de séance, gardées d'une séance à l'autre. */
    @Synchronized fun sessionSaid(ctx: android.content.Context, said: String) {
        val line = said.replace(Regex("[\\[\\]«»\\s]+"), " ").trim().take(110)
        if (line.isNotEmpty()) prefs(ctx).edit().putString("seance", (prefs(ctx).getString("seance", "").orEmpty().split("\n") + line).filter { it.isNotBlank() }.takeLast(8).joinToString("\n")).apply()
    }
    @Synchronized fun sessionAvoid(ctx: android.content.Context): String = prefs(ctx).getString("seance", "").orEmpty().split("\n").filter { it.isNotBlank() }
        .let { l -> if (l.isEmpty()) "" else " Tes dernières phrases de séance, à ne pas reprendre, ni elles ni leur début : " + l.joinToString(" ; ") { "« $it »" } + "." }

    /** Rappel court, joint aux consignes pendant la conversation. */
    @Synchronized fun avoid(ctx: android.content.Context): String = worn(load(ctx, "said"), 5).let { if (it.isEmpty()) "" else " Évite ces tournures trop entendues : " + it.joinToString(", ") { t -> "« $t »" } + "." }
    @Synchronized fun forgetAbout(ctx: android.content.Context, topic: String): Int {
        val old = load(ctx, "mine"); val next = forget(old, topic)
        if (next.size != old.size) save(ctx, "mine", next)
        return old.size - next.size
    }
}

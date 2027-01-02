package com.yanis.arc.data

import android.content.Context
import com.yanis.arc.voice.gemini.GeminiTools
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import org.json.JSONArray
import org.json.JSONObject

/**
 * Fil des conversations gardé sur le téléphone, d'une session à l'autre : « on parlait de quoi ? » marche après une coupure.
 * Sept jours et soixante échanges au plus. Jamais gardés : mots de passe ou codes, contenu d'un message reçu ou d'un écran lu.
 * « Oublie notre conversation » efface tout. Logique pure testable : [add], [recap].
 */
object ConversationLog {
    data class Turn(val at: Long, val user: String, val reply: String, val gemini: Boolean = true, val place: String = "")

    /** Lieu d'un échange tenu depuis la montre. */
    const val WATCH = "sa montre"

    private const val DAY = 86_400_000L
    private const val KEEP = 60
    private const val HIDDEN = "(contenu reçu ou affiché, non gardé)"

    /** Outils dont la réponse contient un texte privé ou écrit par quelqu'un d'autre. */
    val privateTools = setOf(GeminiTools.READ_NOTIFICATIONS, GeminiTools.ALERT_DO, GeminiTools.SCREEN_READ,
        GeminiTools.LOOK_SCREEN, GeminiTools.LOOK_CAMERA)

    private fun clean(s: String, max: Int) = s.replace(Regex("[\\[\\]«»\\s]+"), " ").trim().take(max)

    fun add(list: List<Turn>, t: Turn, hideReply: Boolean = false): List<Turn> {
        val user = clean(t.user, 200)
        val reply = if (hideReply) HIDDEN else clean(t.reply, 260)
        // L'accueil et les briefings (YANIS parle seul) n'entrent pas : sinon la météo de l'accueil revient dans les réponses.
        if (user.isEmpty()) return list
        if (GeminiTools.looksSecret(t.user) || GeminiTools.looksSecret(t.reply)) return list
        return (list.filter { t.at - it.at < 7 * DAY } + t.copy(user = user, reply = reply)).takeLast(KEEP)
    }

    private fun whenText(at: Long, now: Long, zone: ZoneId): String {
        val minutes = (now - at) / 60_000
        val d = Instant.ofEpochMilli(at).atZone(zone); val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val hour = d.format(DateTimeFormatter.ofPattern("HH:mm"))
        return when {
            minutes < 2 -> "à l'instant"
            minutes < 60 -> "il y a $minutes minutes"
            d.toLocalDate() == today -> "aujourd'hui à $hour"
            d.toLocalDate() == today.minusDays(1) -> "hier à $hour"
            else -> "le " + d.format(DateTimeFormatter.ofPattern("dd/MM")) + " à $hour"
        }
    }

    /** Derniers échanges (24 h) puis sujets plus anciens, pour la consigne. Vide s'il n'y a rien. */
    fun recap(list: List<Turn>, now: Long, zone: ZoneId, recentMax: Int = 10, olderMax: Int = 12): String {
        val fresh = list.filter { now - it.at < 7 * DAY && it.user.isNotEmpty() }
        val recent = fresh.filter { now - it.at < DAY }.takeLast(recentMax)
        val older = fresh.filter { it !in recent && it.user.isNotEmpty() }.takeLast(olderMax)
        val parts = ArrayList<String>()
        if (older.isNotEmpty()) parts.add("Plus ancien : " + older.joinToString(" ; ") { "${whenText(it.at, now, zone)}, il a dit « ${it.user.take(80)} »" } + ".")
        if (recent.isNotEmpty()) parts.add("Derniers échanges, du plus ancien au plus récent : " + recent.joinToString(" ; ") {
            whenText(it.at, now, zone) + (if (it.place == WATCH) ", depuis sa montre" else if (it.place.isNotEmpty()) ", dans ${it.place}" else "") + (if (it.user.isNotEmpty()) ", lui : « ${it.user} »" else "") + (if (it.reply.isNotEmpty()) ", toi : « ${it.reply} »" else "")
        } + ".")
        return parts.joinToString(" ")
    }

    fun toJson(list: List<Turn>): String = JSONArray(list.map {
        JSONObject().put("t", it.at).put("u", it.user).put("a", it.reply).put("g", it.gemini).put("p", it.place)
    }).toString()

    fun parse(json: String?): List<Turn> = runCatching {
        val a = JSONArray(json ?: "[]")
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { Turn(it.optLong("t"), it.optString("u"), it.optString("a"), it.optBoolean("g", true), it.optString("p")) }
    }.getOrDefault(emptyList())

    /** Ce que la voix de séance a dit : à part, pour ne pas chasser les vrais échanges du fil. */
    fun sessionSection(list: List<Turn>, now: Long): String = list.filter { now - it.at < 12 * 3_600_000L && it.reply.isNotEmpty() }.takeLast(6)
        .let { l -> if (l.isEmpty()) "" else "En séance, c'est aussi toi qui lui as dit : " + l.joinToString(" ; ") { "« ${it.reply} »" } + "." }

    fun addSession(list: List<Turn>, said: String, now: Long): List<Turn> {
        val text = clean(said, 160)
        return if (text.isEmpty() || GeminiTools.looksSecret(said)) list else (list + Turn(now, "", text)).takeLast(8)
    }

    // ---- téléphone
    @Synchronized fun sessionSaid(ctx: Context, said: String) {
        prefs(ctx).edit().putString("seance", toJson(addSession(parse(prefs(ctx).getString("seance", null)), said, System.currentTimeMillis()))).apply()
    }
    fun session(ctx: Context): String = sessionSection(parse(prefs(ctx).getString("seance", null)), System.currentTimeMillis())
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("yanis_fil", Context.MODE_PRIVATE)

    @Synchronized fun load(ctx: Context): List<Turn> = parse(prefs(ctx).getString("turns", null))

    @Synchronized fun record(ctx: Context, user: String, reply: String, hideReply: Boolean, gemini: Boolean, place: String = "") {
        val next = add(load(ctx), Turn(System.currentTimeMillis(), user, reply, gemini, place), hideReply)
        prefs(ctx).edit().putString("turns", toJson(next)).apply()
    }

    fun lastAt(ctx: Context): Long = load(ctx).lastOrNull()?.at ?: 0L

    fun recap(ctx: Context): String = recap(load(ctx), System.currentTimeMillis(), ZoneId.systemDefault())

    /** Pour le moteur de secours, qui garde déjà ses propres échanges : seulement ceux tenus avec Gemini ou depuis la montre, en court. */
    fun recapForBackup(ctx: Context): String =
        recap(load(ctx).filter { it.gemini || it.place == WATCH }, System.currentTimeMillis(), ZoneId.systemDefault(), 5, 4).take(1_500)

    @Synchronized fun clear(ctx: Context): String {
        prefs(ctx).edit().remove("turns").remove("seance").putLong("cleared", System.currentTimeMillis()).apply()
        OneYanis.clear(ctx)
        com.yanis.arc.voice.gemini.GeminiLiveSession.forgetTalk()
        return "C'est oublié : j'ai effacé le fil de nos conversations. Ce que vous m'avez demandé de retenir est toujours là."
    }
    fun clearedAt(ctx: Context): Long = prefs(ctx).getLong("cleared", 0L)
}

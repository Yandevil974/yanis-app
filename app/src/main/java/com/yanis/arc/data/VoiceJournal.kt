package com.yanis.arc.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Journal de panne : ce que la voix a fait, étape par étape, pour répondre à « qu'est-ce qui s'est passé ? ».
 * Jamais de paroles, de messages, de noms ni de clés : seulement des étapes, des durées et des causes. Reste sur le téléphone.
 */
object VoiceJournal {
    enum class Kind { START, READY, TOOL_OK, TOOL_FAIL, TOOL_TIMEOUT, NUDGE, GAVE_UP, CUT, RECONNECT, ERROR, HANG_UP, STOPPED, CRASH, ANSWER_SLOW, AUDIO_GAP, ANSWER_KEPT, ROUTE, SPORT }

    data class Event(val at: Long, val kind: Kind, val detail: String = "", val ms: Long = 0L)

    private const val KEEP = 150
    private const val DAY = 86_400_000L
    private val problems = setOf(Kind.TOOL_FAIL, Kind.TOOL_TIMEOUT, Kind.GAVE_UP, Kind.CUT, Kind.ERROR, Kind.CRASH, Kind.NUDGE, Kind.ANSWER_SLOW, Kind.AUDIO_GAP)

    @Volatile private var app: Context? = null
    fun init(ctx: Context) { app = ctx.applicationContext }

    /** Nom courant d'un outil, pour une phrase compréhensible. */
    fun toolName(id: String): String = when (id) {
        "sport_status", "sport_do", "sport_coach" -> "l'appli de sport"
        "situation_read" -> "le point de situation"
        "portrait" -> "votre portrait"
        "initiative" -> "mes propositions"
        "improve" -> "vos remarques"
        "meal_plan" -> "la fiche de repas"
        "agenda_free", "next_events", "leave_by" -> "l'agenda"
        "web_search" -> "la recherche sur le Web"
        "read_notifications", "alert_do", "reply_notification" -> "les messages"
        "open_app", "app_search", "web_site" -> "l'ouverture d'une appli"
        "send_sms", "call_now" -> "l'envoi ou l'appel"
        "confirm_pending" -> "la validation (« oui » pas entendu)"
        "screen_read", "screen_click", "screen_type", "screen_nav", "look_screen", "current_app" -> "la lecture de l'écran"
        "project_do" -> "l'atelier des projets"
        "ask_claude" -> "Claude dans Termux"
        "page_do" -> "les pages gardées"
        "think_hard" -> "la réflexion approfondie"
        "look_camera" -> "l'appareil photo"
        "morning_brief" -> "le briefing"
        "handisport_record", "handisport_query", "handisport_open", "handisport_undo" -> "l'appli Handisport"
        else -> "l'action « ${id.replace('_', ' ')} »"
    }

    private fun sentence(e: Event): String = when (e.kind) {
        Kind.TOOL_FAIL -> if (e.detail == "demande reprise") "" else "${toolName(e.detail)} n'a pas marché"
        Kind.TOOL_TIMEOUT -> "${toolName(e.detail)} n'a pas répondu en ${e.ms / 1000} secondes"
        Kind.NUDGE -> "Gemini tardait à répondre, je l'ai relancé"
        Kind.GAVE_UP -> "Gemini est resté muet malgré ma relance"
        Kind.CUT -> "la connexion avec Gemini a été coupée : ${e.detail}"
        Kind.ERROR -> "Gemini s'est arrêté : ${e.detail}"
        Kind.CRASH -> "l'appli s'est fermée toute seule : ${e.detail}"
        Kind.ANSWER_SLOW -> "Gemini a mis ${e.ms / 1000} secondes à répondre"
        Kind.AUDIO_GAP -> "ma voix a été hachée, à cause de ${e.detail.ifEmpty { "la connexion" }}"
        else -> ""
    }

    /** Réponse à « qu'est-ce qui s'est passé ? » : la panne la plus récente, puis ce qui se répète. Pure : testable. */
    fun explain(events: List<Event>, now: Long, zone: ZoneId): String {
        val bad = events.filter { it.kind in problems && now - it.at < DAY }
        if (bad.isEmpty()) return "Je n'ai aucune panne notée depuis vingt-quatre heures."
        val last = bad.last()
        // Une panne racontée en entier : les incidents de la même minute vont ensemble.
        val story = bad.filter { last.at - it.at < 60_000L }.map { sentence(it) }.distinct().takeLast(3)
        val hour = Instant.ofEpochMilli(last.at).atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm"))
        val head = "Dernier souci à $hour : " + story.joinToString(", puis ") + "."
        val again = bad.dropLast(1).groupingBy { sentence(it) }.eachCount().filter { it.value >= 2 }.maxByOrNull { it.value }
        return head + (again?.let { " Ce qui revient le plus depuis hier : ${it.key}, ${it.value + (if (sentence(last) == it.key) 1 else 0)} fois." } ?: "")
    }

    /** Version à partager : une ligne par étape. */
    fun text(events: List<Event>, zone: ZoneId, version: String): String = "Journal de panne YANIS $version\n" +
        events.takeLast(80).joinToString("\n") {
            Instant.ofEpochMilli(it.at).atZone(zone).format(DateTimeFormatter.ofPattern("dd/MM HH:mm:ss")) + "  ${it.kind}" +
                (if (it.detail.isNotEmpty()) "  ${it.detail}" else "") + (if (it.ms > 0) "  ${it.ms} ms" else "")
        }

    fun toJson(list: List<Event>): String = JSONArray(list.map {
        JSONObject().put("t", it.at).put("k", it.kind.name).put("d", it.detail).put("m", it.ms)
    }).toString()

    fun parse(json: String?): List<Event> = runCatching {
        val a = JSONArray(json ?: "[]")
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }.mapNotNull { o ->
            Kind.values().firstOrNull { it.name == o.optString("k") }?.let { Event(o.optLong("t"), it, o.optString("d"), o.optLong("m")) }
        }
    }.getOrDefault(emptyList())

    /** Une clé ou une adresse avec clé ne doit jamais entrer ici, même par une erreur inattendue. */
    fun safe(detail: String): String = detail
        .replace(Regex("(?i)(key|token|access_token)=[^&\\s]+"), "$1=…")
        .replace(Regex("\\b(AIza|gsk_|sk-|github_pat_|ghp_)[0-9A-Za-z_-]{8,}"), "…")
        .replace(Regex("\\s+"), " ").trim().take(160)

    // ---- téléphone
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("yanis_panne", Context.MODE_PRIVATE)
    @Synchronized fun load(ctx: Context): List<Event> = parse(prefs(ctx).getString("events", null))

    fun note(kind: Kind, detail: String = "", ms: Long = 0L) = write(Event(System.currentTimeMillis(), kind, safe(detail), ms), false)

    @Synchronized private fun write(e: Event, now: Boolean) {
        val ctx = app ?: return
        if (e.kind in problems || e.kind == Kind.START || e.kind == Kind.TOOL_OK) runCatching { WeekStats.note(ctx, e.kind.name, e.detail, e.ms) }
        runCatching {
            val edit = prefs(ctx).edit().putString("events", toJson((load(ctx) + e).sortedBy { it.at }.takeLast(KEEP)))
            if (now) edit.commit() else edit.apply()
        }
    }

    /**
     * Arrêts brutaux : l'exception elle-même (type et endroit du code, sans son message, qui peut contenir du texte privé),
     * puis au démarrage suivant ce qu'Android a noté (appli figée, mémoire, etc.).
     */
    fun installCrashGuard(ctx: Context) {
        init(ctx)
        val before = Thread.getDefaultUncaughtExceptionHandler()
        if (before !is Guard) Thread.setDefaultUncaughtExceptionHandler(Guard(before))
        if (android.os.Build.VERSION.SDK_INT >= 30) runCatching {
            val seen = prefs(ctx).getLong("exit_seen", System.currentTimeMillis() - DAY)
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            am.getHistoricalProcessExitReasons(ctx.packageName, 0, 5).filter { it.timestamp > seen }.forEach { x ->
                val why = when (x.reason) {
                    android.app.ApplicationExitInfo.REASON_ANR -> "elle était figée"
                    android.app.ApplicationExitInfo.REASON_LOW_MEMORY -> "Android manquait de mémoire"
                    android.app.ApplicationExitInfo.REASON_CRASH_NATIVE -> "erreur interne d'un composant"
                    android.app.ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "trop de ressources utilisées"
                    else -> null // fermeture normale, mise à jour, ou erreur déjà notée par le garde
                }
                if (why != null) write(Event(x.timestamp, Kind.CRASH, why), false)
            }
            prefs(ctx).edit().putLong("exit_seen", System.currentTimeMillis()).apply()
        }
    }

    private class Guard(val next: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(t: Thread, e: Throwable) {
            val at = generateSequence(e) { it.cause }.take(5).flatMap { it.stackTrace.asSequence() }.firstOrNull { it.className.startsWith("com.yanis") }
            write(Event(System.currentTimeMillis(), Kind.CRASH,
                e.javaClass.simpleName + (at?.let { " dans ${it.className.substringAfterLast('.')} ligne ${it.lineNumber}" } ?: "")), true)
            next?.uncaughtException(t, e)
        }
    }
}

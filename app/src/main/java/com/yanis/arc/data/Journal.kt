package com.yanis.arc.data

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * JOURNAL D'ACTIVITÉ (v54).
 *
 * Chaque action réellement exécutée est notée : outil, phrase prononcée,
 * succès ou échec, horodatage. Deux usages :
 *   1. « qu'est-ce que tu as fait aujourd'hui ? » — YANIS relit son journal au
 *      lieu d'essayer de s'en souvenir ;
 *   2. la confiance : le journal garde les ÉCHECS aussi, jamais seulement les
 *      réussites.
 *
 * Rien ne quitte le téléphone. 200 entrées au maximum, les plus anciennes
 * disparaissent.
 */
object ActivityLog {

    private const val PREFS = "yanis_journal"
    private const val KEY = "entries"
    private const val MAX = 200

    data class Entry(
        val at: Long,
        val tool: String,
        val spoken: String,
        val ok: Boolean
    )

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun record(ctx: Context, tool: String, spoken: String, ok: Boolean) {
        runCatching {
            val arr = JSONArray(prefs(ctx).getString(KEY, "[]") ?: "[]")
            arr.put(
                JSONObject()
                    .put("at", System.currentTimeMillis())
                    .put("tool", tool)
                    .put("spoken", spoken.take(200))
                    .put("ok", ok)
            )
            val trimmed = if (arr.length() > MAX) {
                JSONArray().also { out ->
                    for (i in (arr.length() - MAX) until arr.length()) out.put(arr.get(i))
                }
            } else arr
            prefs(ctx).edit().putString(KEY, trimmed.toString()).apply()
        }
    }

    fun all(ctx: Context): List<Entry> {
        val raw = prefs(ctx).getString(KEY, "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                Entry(
                    o.optLong("at", 0L),
                    o.optString("tool", ""),
                    o.optString("spoken", ""),
                    o.optBoolean("ok", false)
                )
            }
        }.getOrDefault(emptyList())
    }

    /** Entrées du jour, les plus récentes d'abord. */
    fun today(ctx: Context): List<Entry> {
        val midnight = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        return all(ctx).filter { it.at >= midnight }.sortedByDescending { it.at }
    }

    fun clear(ctx: Context) {
        prefs(ctx).edit().remove(KEY).apply()
    }

    /** Bilan parlé : nombre d'actions, réussites, échecs, et les trois dernières. */
    fun summary(ctx: Context): String {
        val today = today(ctx)
        if (today.isEmpty()) return "Je n'ai rien exécuté aujourd'hui."
        val ok = today.count { it.ok }
        val ko = today.size - ok
        val last = today.take(3).joinToString(", puis ") { it.spoken.trimEnd('.') }
        return "Aujourd'hui : ${today.size} action${if (today.size > 1) "s" else ""}, " +
                "$ok réussie${if (ok > 1) "s" else ""}" +
                (if (ko > 0) " et $ko en échec" else "") +
                ". Les dernières : $last."
    }
}

/**
 * DERNIÈRE MODIFICATION RÉVERSIBLE (v54).
 *
 * Seules trois actions sont annulables sans effet de bord : luminosité, volume,
 * Ne pas déranger. On retient donc UNIQUEMENT la valeur d'avant, jamais tout
 * l'historique : « annule » veut dire « remets comme avant la dernière fois ».
 */
object LastChange {

    private const val PREFS = "yanis_last_change"
    private const val KEY_TOOL = "tool"
    private const val KEY_VALUE = "value"

    /** Empêche de réenregistrer pendant une annulation. */
    @Volatile
    var suppress: Boolean = false

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun remember(tool: String, previous: String) {
        if (suppress) return
        // Le contexte n'est pas disponible ici : on passe par un préférences
        // global fourni par l'appelant via [attach].
        val ctx = attached ?: return
        prefs(ctx).edit().putString(KEY_TOOL, tool).putString(KEY_VALUE, previous).apply()
    }

    @Volatile
    private var attached: Context? = null

    /** Branché une fois par AndroidController pour éviter d'imposer un contexte. */
    fun attach(context: Context) {
        attached = context.applicationContext
    }

    fun last(ctx: Context): Pair<String, String>? {
        val p = prefs(ctx)
        val tool = p.getString(KEY_TOOL, null) ?: return null
        return tool to (p.getString(KEY_VALUE, "") ?: "")
    }

    fun clear(ctx: Context) {
        prefs(ctx).edit().remove(KEY_TOOL).remove(KEY_VALUE).apply()
    }
}

/**
 * NOTES ET MÉMOS (v54).
 * Contrairement aux préférences (qui servent au moteur), une note est un texte
 * brut que l'utilisateur veut retrouver tel quel.
 */
object NotesStore {
    private const val PREFS = "yanis_notes"
    private const val KEY = "list"

    data class Note(val at: Long, val text: String)

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun add(ctx: Context, text: String): Boolean {
        if (text.isBlank()) return false
        runCatching {
            val arr = JSONArray(prefs(ctx).getString(KEY, "[]") ?: "[]")
            arr.put(JSONObject().put("at", System.currentTimeMillis()).put("text", text.trim()))
            prefs(ctx).edit().putString(KEY, arr.toString()).apply()
        }.onFailure { return false }
        com.yanis.arc.YanisWidgetProvider.refreshAll(ctx)
        return all(ctx).any { it.text == text.trim() }
    }

    fun all(ctx: Context): List<Note> {
        val raw = prefs(ctx).getString(KEY, "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                Note(o.optLong("at", 0L), o.optString("text", ""))
            }
        }.getOrDefault(emptyList())
    }

    fun clear(ctx: Context) {
        prefs(ctx).edit().remove(KEY).apply()
        com.yanis.arc.YanisWidgetProvider.refreshAll(ctx)
    }

    fun summary(ctx: Context): String {
        val notes = all(ctx)
        if (notes.isEmpty()) return "Aucune note enregistrée."
        val fmt = SimpleDateFormat("d MMMM", Locale.FRANCE)
        return notes.takeLast(5).joinToString(". ") { "${it.text} (${fmt.format(Date(it.at))})" }
    }
}

/**
 * RAPPELS ET RÉVEILS PARLÉS — persistants après redémarrage (v54 / Lot A v59).
 *
 * Un rappel = identifiant unique + échéance + texte + drapeau `speak`.
 * - Enregistré immédiatement sur disque (`commit()`), y compris `speak` pour
 *   les réveils parlés ;
 * - Reprogrammé automatiquement après redémarrage du téléphone, mise à jour de
 *   l'APK ou accord de l'autorisation « Alarmes et rappels précis » ;
 * - Si l'échéance est passée pendant que le téléphone était éteint, une
 *   notification distincte l'indique honnêtement au rallumage sans écraser le
 *   minuteur ni les autres rappels.
 */
object ReminderStore {

    private const val PREFS = "yanis_reminders"
    private const val KEY = "pending"
    private const val CHANNEL = "yanis_rappels"

    data class ReminderItem(
        val id: Long,
        val at: Long,
        val text: String,
        val speak: Boolean = false
    )

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun allRaw(ctx: Context): List<ReminderItem> {
        val raw = prefs(ctx).getString(KEY, "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val at = o.optLong("at", 0L)
                if (at <= 0L) return@mapNotNull null
                val id = o.optLong("id", at)
                ReminderItem(
                    id = id,
                    at = at,
                    text = o.optString("text", ""),
                    speak = o.optBoolean("speak", false)
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun saveRaw(ctx: Context, items: List<ReminderItem>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject()
                    .put("id", item.id)
                    .put("at", item.at)
                    .put("text", item.text)
                    .put("speak", item.speak)
            )
        }
        prefs(ctx).edit().putString(KEY, arr.toString()).commit()
        com.yanis.arc.YanisWidgetProvider.refreshAll(ctx)
    }

    private fun requestCodeFor(id: Long): Int =
        ((id xor (id ushr 32)) and 0x7FFFFFFFL).toInt()

    private fun pendingIntent(ctx: Context, item: ReminderItem): PendingIntent {
        val intent = Intent(ctx, YanisReminderReceiver::class.java)
            .putExtra("id", item.id)
            .putExtra("text", item.text)
            .putExtra("due", item.at)
            .putExtra("speak", item.speak)
        return PendingIntent.getBroadcast(
            ctx,
            requestCodeFor(item.id),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun armAlarm(ctx: Context, item: ReminderItem): Boolean {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        val pi = pendingIntent(ctx, item)
        return runCatching {
            if (TimerStore.canScheduleExact(ctx)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, item.at, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, item.at, pi)
            }
            true
        }.getOrDefault(false)
    }

    fun schedule(ctx: Context, delayMs: Long, text: String, speak: Boolean = false): Boolean {
        if (delayMs <= 0L || text.isBlank()) return false
        val existing = allRaw(ctx)
        val due = System.currentTimeMillis() + delayMs
        val maxExistingId = existing.maxOfOrNull { it.id } ?: 0L
        val id = if (due > maxExistingId) due else maxExistingId + 1L
        val item = ReminderItem(id = id, at = due, text = text.trim(), speak = speak)
        val ok = armAlarm(ctx, item)
        if (ok) {
            saveRaw(ctx, existing + item)
        }
        return ok
    }

    /** Liste complète des rappels/réveils parlés à venir. */
    fun pendingItems(ctx: Context): List<ReminderItem> {
        val now = System.currentTimeMillis()
        return allRaw(ctx).filter { it.at > now }.sortedBy { it.at }
    }

    /** Rappels à venir, sans ceux déjà passés. */
    fun pending(ctx: Context): List<Pair<Long, String>> =
        pendingItems(ctx).map { it.at to it.text }

    /** Retire un rappel qui vient de sonner pour ne jamais le rejouer au prochain redémarrage. */
    fun markFired(ctx: Context, id: Long, due: Long) {
        val rest = allRaw(ctx).filterNot {
            (id != 0L && it.id == id) || (id == 0L && it.at == due)
        }
        saveRaw(ctx, rest)
    }

    fun removeById(ctx: Context, id: Long): Boolean {
        val all = allRaw(ctx)
        val target = all.firstOrNull { it.id == id } ?: return false
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        runCatching { am?.cancel(pendingIntent(ctx, target)) }
        saveRaw(ctx, all.filterNot { it.id == id })
        return true
    }

    /** Supprime les rappels correspondant au texte (ou tous si `query` est vide). */
    fun cancelMatching(ctx: Context, query: String = ""): Int {
        val needle = query.trim().lowercase()
        val now = System.currentTimeMillis()
        val active = allRaw(ctx).filter { it.at > now }
        val doomed = if (needle.isBlank()) {
            active
        } else {
            active.filter {
                it.text.lowercase().contains(needle) ||
                        TimerStore.clockOf(it.at).contains(needle)
            }
        }
        if (doomed.isEmpty()) return 0
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        doomed.forEach { item ->
            runCatching { am?.cancel(pendingIntent(ctx, item)) }
        }
        val doomedIds = doomed.map { it.id }.toSet()
        saveRaw(ctx, active.filterNot { it.id in doomedIds })
        return doomed.size
    }

    fun clear(ctx: Context) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        allRaw(ctx).forEach { item ->
            runCatching { am?.cancel(pendingIntent(ctx, item)) }
        }
        prefs(ctx).edit().remove(KEY).commit()
        com.yanis.arc.YanisWidgetProvider.refreshAll(ctx)
    }

    /**
     * Reprogramme tous les rappels et réveils parlés après un redémarrage,
     * et signale honnêtement ceux dont l'heure est passée pendant l'arrêt.
     */
    fun restoreAfterBoot(ctx: Context) {
        val items = allRaw(ctx)
        if (items.isEmpty()) return
        val now = System.currentTimeMillis()
        val future = items.filter { it.at > now }
        val missed = items.filter { it.at in 1..now }
        saveRaw(ctx, future)
        future.forEach { armAlarm(ctx, it) }
        missed.forEach { notifyFired(ctx, it.id, it.text, it.speak, missedAt = it.at) }
    }

    fun notifyFired(
        ctx: Context,
        id: Long,
        text: String,
        speak: Boolean = false,
        missedAt: Long = 0L
    ) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL,
                "Rappels et réveils YANIS",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Rappels et réveils parlés programmés dans YANIS"
                enableVibration(true)
            }
            nm.createNotificationChannel(ch)
        }
        val open = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)
        val content = open?.let {
            PendingIntent.getActivity(
                ctx, 0, it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
        val missed = missedAt > 0L
        val kind = if (speak) "Réveil parlé" else "Rappel YANIS"
        val title = if (missed) {
            "$kind manqué pendant l'arrêt (${TimerStore.clockOf(missedAt)})"
        } else {
            kind
        }
        val body = if (missed) {
            "$text (prévu à ${TimerStore.clockOf(missedAt)} pendant que le téléphone était éteint)."
        } else {
            text
        }
        val rawOffset = ((id % 50_000L).toInt()).let { if (it < 0) -it else it }
        val notifId = 4500 + rawOffset
        val notif = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(content)
            .build()
        runCatching { nm.notify(notifId, notif) }
    }
}

/** Reçoit un rappel ou un réveil parlé : notification distincte + voix si demandé. */
class YanisReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra("id", 0L)
        val due = intent.getLongExtra("due", 0L)
        val text = intent.getStringExtra("text") ?: "Rappel"
        val speak = intent.getBooleanExtra("speak", false)

        ReminderStore.markFired(context, id, due)
        ReminderStore.notifyFired(
            context,
            id = if (id != 0L) id else System.currentTimeMillis(),
            text = text,
            speak = speak
        )

        // v55 + Lot A : un réveil parlé doit réveiller le processeur et tenir le
        // récepteur en vie le temps de parler, sans dépasser la limite Android (10 s).
        if (speak) {
            val async = runCatching { goAsync() }.getOrNull()
            val finished = AtomicBoolean(false)
            val appCtx = context.applicationContext
            val wakeLock = runCatching {
                val pm = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
                pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "yanis:spoken_alarm")?.apply {
                    setReferenceCounted(false)
                    acquire(12_000L)
                }
            }.getOrNull()

            var engine: TextToSpeech? = null
            fun releaseAll() {
                if (finished.compareAndSet(false, true)) {
                    runCatching { engine?.stop(); engine?.shutdown() }
                    runCatching { if (wakeLock?.isHeld == true) wakeLock.release() }
                    runCatching { async?.finish() }
                }
            }

            runCatching {
                engine = TextToSpeech(appCtx) { status ->
                    if (status == TextToSpeech.SUCCESS && !finished.get()) {
                        val r = runCatching { engine?.setLanguage(Locale.FRANCE) }.getOrNull()
                        if (r == null || r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                            runCatching { engine?.language = Locale.FRENCH }
                        }
                        runCatching { engine?.setSpeechRate(0.95f) }
                        runCatching {
                            engine?.setAudioAttributes(com.yanis.arc.voice.AudioGuard.speechAttributes())
                        }
                        engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {}
                            override fun onDone(utteranceId: String?) { releaseAll() }
                            @Deprecated("compatibilité moteurs anciens")
                            override fun onError(utteranceId: String?) { releaseAll() }
                        })
                        engine?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "yanis-rappel")
                    } else {
                        releaseAll()
                    }
                }
                // Filet de sécurité sous la barre des 10 s de BroadcastReceiver
                Handler(Looper.getMainLooper()).postDelayed({ releaseAll() }, 8_500L)
            }.onFailure {
                releaseAll()
            }
        }
    }
}

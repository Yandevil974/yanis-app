package com.yanis.arc.data

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * MINUTEUR ET CHRONO — état réel et persistant après redémarrage (Lot A / v59).
 *
 * Pourquoi notre propre minuteur plutôt que celui de l'application Horloge :
 * une intention `ACTION_SET_TIMER` ouvre bien l'Horloge de Samsung, mais YANIS
 * ne peut ensuite NI lire le temps restant NI l'annuler. Ici il connaît
 * l'échéance exacte, donc il peut répondre « il reste 4 minutes » et annuler.
 *
 * Persistance réelle :
 * - l'échéance (`due_at`) et le départ du chrono (`stopwatch_start`) sont
 *   écrits immédiatement sur disque (`commit()`) ;
 * - au redémarrage du téléphone, après une mise à jour de l'APK ou à l'ouverture
 *   de YANIS, [restoreAfterBoot] reprogramme l'alarme si l'échéance est encore
 *   dans le futur, ou affiche honnêtement une notification si le minuteur s'est
 *   terminé pendant que le téléphone était éteint.
 */
object TimerStore {

    private const val PREFS = "yanis_timer"
    private const val KEY_DUE = "due_at"
    private const val KEY_LABEL = "label"
    private const val KEY_STOPWATCH = "stopwatch_start"
    private const val CHANNEL = "yanis_minuteur"
    private const val NOTIF_ID = 4401
    private const val REQ_TIMER = 44010

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun canScheduleExact(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        return runCatching { am.canScheduleExactAlarms() }.getOrDefault(false)
    }

    fun deadline(ctx: Context): Long = prefs(ctx).getLong(KEY_DUE, 0L)

    fun label(ctx: Context): String = prefs(ctx).getString(KEY_LABEL, "") ?: ""

    fun remainingMs(ctx: Context): Long {
        val due = deadline(ctx)
        if (due <= 0L) return 0L
        return (due - System.currentTimeMillis()).coerceAtLeast(0L)
    }

    /** Programme un minuteur et vérifie qu'une alarme a bien été posée. */
    fun schedule(ctx: Context, durationMs: Long, label: String): Boolean {
        cancelAlarmOnly(ctx)
        ctx.getSystemService(Context.NOTIFICATION_SERVICE)
            ?.let { (it as NotificationManager).cancel(NOTIF_ID) }
        val due = System.currentTimeMillis() + durationMs
        prefs(ctx).edit()
            .putLong(KEY_DUE, due)
            .putString(KEY_LABEL, label)
            .commit()
        val armed = armAlarm(ctx, due, label)
        if (!armed) {
            prefs(ctx).edit().remove(KEY_DUE).remove(KEY_LABEL).commit()
        }
        com.yanis.arc.YanisWidgetProvider.refreshAll(ctx)
        return armed
    }

    private fun armAlarm(ctx: Context, due: Long, label: String): Boolean {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        val pi = pendingIntent(ctx, due, label)
        return runCatching {
            if (canScheduleExact(ctx)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due, pi)
            } else {
                // Sans « Alarmes et rappels précis » : traverse quand même la
                // veille profonde (Doze), mais Android peut décaler de quelques minutes.
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due, pi)
            }
            true
        }.getOrDefault(false)
    }

    private fun cancelAlarmOnly(ctx: Context) {
        val prevDue = deadline(ctx)
        val prevLabel = label(ctx)
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        runCatching { am.cancel(pendingIntent(ctx, prevDue, prevLabel)) }
    }

    fun cancel(ctx: Context): Boolean {
        val due = deadline(ctx)
        if (due <= 0L) return false
        cancelAlarmOnly(ctx)
        ctx.getSystemService(Context.NOTIFICATION_SERVICE)
            ?.let { (it as NotificationManager).cancel(NOTIF_ID) }
        prefs(ctx).edit().remove(KEY_DUE).remove(KEY_LABEL).commit()
        com.yanis.arc.YanisWidgetProvider.refreshAll(ctx)
        return true
    }

    /** Efface un minuteur qui vient de sonner pour ne pas le rejouer au prochain redémarrage. */
    fun markFired(ctx: Context, firedDue: Long) {
        val currentDue = deadline(ctx)
        if (currentDue > 0L && (firedDue <= 0L || currentDue == firedDue || currentDue <= System.currentTimeMillis() + 2_000L)) {
            prefs(ctx).edit().remove(KEY_DUE).remove(KEY_LABEL).commit()
        }
        com.yanis.arc.YanisWidgetProvider.refreshAll(ctx)
    }

    fun clearExpired(ctx: Context) {
        val due = deadline(ctx)
        if (due in 1..System.currentTimeMillis()) {
            prefs(ctx).edit().remove(KEY_DUE).remove(KEY_LABEL).commit()
        }
    }

    /**
     * Appelé au redémarrage du téléphone, après une mise à jour de l'APK,
     * après l'accord de l'autorisation d'alarme exacte ou à l'ouverture de YANIS.
     */
    fun restoreAfterBoot(ctx: Context) {
        val due = deadline(ctx)
        if (due <= 0L) return
        val lbl = label(ctx)
        val now = System.currentTimeMillis()
        if (due > now) {
            armAlarm(ctx, due, lbl)
        } else {
            prefs(ctx).edit().remove(KEY_DUE).remove(KEY_LABEL).commit()
            notifyFired(ctx, lbl, missedAt = due)
        }
    }

    // ------------------------------------------------------------------
    // Chrono (compte à rebours inverse : temps écoulé depuis le départ)
    // Basé sur l'horloge réelle enregistrée sur disque : survit au redémarrage.
    // ------------------------------------------------------------------

    fun startStopwatch(ctx: Context) {
        prefs(ctx).edit().putLong(KEY_STOPWATCH, System.currentTimeMillis()).commit()
        com.yanis.arc.YanisWidgetProvider.refreshAll(ctx)
    }

    fun stopwatchRunning(ctx: Context): Boolean = prefs(ctx).getLong(KEY_STOPWATCH, 0L) > 0L

    fun stopwatchElapsedMs(ctx: Context): Long {
        val start = prefs(ctx).getLong(KEY_STOPWATCH, 0L)
        if (start <= 0L) return 0L
        return (System.currentTimeMillis() - start).coerceAtLeast(0L)
    }

    /** Arrête le chrono et renvoie la durée mesurée. */
    fun stopStopwatch(ctx: Context): Long {
        val elapsed = stopwatchElapsedMs(ctx)
        prefs(ctx).edit().remove(KEY_STOPWATCH).commit()
        com.yanis.arc.YanisWidgetProvider.refreshAll(ctx)
        return elapsed
    }

    // ------------------------------------------------------------------
    // Alarme et notification
    // ------------------------------------------------------------------

    private fun pendingIntent(ctx: Context, due: Long, label: String): PendingIntent {
        val intent = Intent(ctx, YanisTimerReceiver::class.java)
            .putExtra("label", label)
            .putExtra("due", due)
        return PendingIntent.getBroadcast(
            ctx,
            REQ_TIMER,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun notifyFired(ctx: Context, label: String, missedAt: Long = 0L) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL,
                "Minuteur YANIS",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Fin d'un minuteur demandé à YANIS"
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
        val title = when {
            missed && label.isBlank() -> "Minuteur échu pendant l'arrêt"
            missed -> "Minuteur échu pendant l'arrêt · $label"
            label.isBlank() -> "Minuteur terminé"
            else -> "Minuteur terminé · $label"
        }
        val body = if (missed) {
            "Ce minuteur devait sonner à ${clockOf(missedAt)} pendant que le téléphone était éteint."
        } else {
            "YANIS a terminé son compte à rebours."
        }
        val notif = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(content)
            .build()
        runCatching { nm.notify(NOTIF_ID, notif) }
    }

    /** « 4 minutes 12 » : formulation courte et exacte. */
    fun humanDuration(ms: Long): String {
        val totalSeconds = (ms / 1000).toInt()
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return buildString {
            if (h > 0) append("$h heure${if (h > 1) "s" else ""} ")
            if (m > 0) append("$m minute${if (m > 1) "s" else ""} ")
            if (s > 0 || (h == 0 && m == 0)) append("$s seconde${if (s > 1) "s" else ""}")
        }.trim()
    }

    fun clockOf(due: Long): String =
        SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date(due))
}

/** Reçoit la fin du minuteur et la rend visible (notification sonore). */
class YanisTimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val label = intent.getStringExtra("label") ?: TimerStore.label(context)
        val due = intent.getLongExtra("due", 0L)
        TimerStore.markFired(context, due)
        TimerStore.notifyFired(context, label)
    }
}

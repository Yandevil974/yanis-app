package com.yanis.arc.briefing

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.yanis.arc.control.SportBridge
import com.yanis.arc.control.SportSummary
import com.yanis.arc.data.ProactivePrefs
import java.time.ZonedDateTime

/**
 * Rappel sport proactif : une notification par jour, à l'heure choisie, seulement s'il y a quelque chose d'utile
 * (séance prévue et pas commencée, bilan du jour, pesée ou photos en retard, rappels de l'appli de sport).
 * Rien ne parle tout seul ; lancer la séance demande un appui sur le bouton de la notification.
 */
object SportReminder {
    private const val CHANNEL = "yanis_sport"
    private const val REQ_ALARM = 7402
    private const val NOTIF_ID = 7403
    private const val REQ_START = 7404
    private const val REQ_OPEN = 7405

    /** Prochain passage strictement après [now]. Pure : testable. */
    fun nextTrigger(now: ZonedDateTime, minutes: Int): ZonedDateTime {
        val m = minutes.coerceIn(0, 24 * 60 - 1)
        val today = now.toLocalDate().atTime(m / 60, m % 60).atZone(now.zone)
        return if (today.isAfter(now)) today else now.toLocalDate().plusDays(1).atTime(m / 60, m % 60).atZone(now.zone)
    }

    private fun alarmIntent(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, REQ_ALARM, Intent(ctx, SportReminderReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    /** Idempotent : annule puis réarme si les rappels sont activés et l'appli de sport installée. */
    fun schedule(ctx: Context) {
        val app = ctx.applicationContext
        val am = app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = alarmIntent(app)
        am.cancel(pi)
        if (!ProactivePrefs.sportNudges(app) || !SportBridge.isInstalled(app)) return
        val at = nextTrigger(ZonedDateTime.now(), ProactivePrefs.sportNudgeMinutes(app)).toInstant().toEpochMilli()
        runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }
    }

    /** À appeler hors du fil principal. Renvoie le texte publié, ou null s'il n'y avait rien à dire. */
    fun run(ctx: Context, force: Boolean = false): String? {
        val app = ctx.applicationContext
        if (!force && !ProactivePrefs.sportNudges(app)) return null
        val ok = SportBridge.fetch(app) as? SportBridge.Fetch.Ok ?: return null
        val nudge = ok.summary.nudge(SportBridge.todayKey()) ?: return null
        post(app, nudge)
        return nudge.text
    }

    private fun post(ctx: Context, n: SportSummary.Nudge) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (android.os.Build.VERSION.SDK_INT >= 26)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Rappels sport", NotificationManager.IMPORTANCE_DEFAULT))
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val open = PendingIntent.getActivity(ctx, REQ_OPEN, SportBridge.intentFor(SportBridge.commandUri("open", "dashboard")!!), flags)
        val b = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(n.title)
            .setContentText(n.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(n.text))
            .setContentIntent(open)
            .setAutoCancel(true)
        if (n.canStart) {
            val start = PendingIntent.getActivity(ctx, REQ_START, SportBridge.intentFor(SportBridge.commandUri("start")!!), flags)
            b.addAction(0, "LANCER LA SÉANCE", start)
        }
        runCatching { nm.notify(NOTIF_ID, b.build()) }
    }
}

class SportReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext
        val async = goAsync()
        Thread {
            try {
                SportReminder.schedule(app) // réarme le lendemain d'abord, quoi qu'il arrive ensuite
                SportReminder.run(app)
            } catch (_: Exception) {
            } finally {
                async.finish()
            }
        }.start()
    }
}

package com.yanis.arc.briefing

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import com.yanis.arc.data.Plan2027
import com.yanis.arc.data.Plan2027Store
import java.time.LocalDate
import java.time.ZonedDateTime

/**
 * Le check du jour de « Mon 2027 » : une notification (17 h 30 par défaut, réglable à la voix).
 * YANIS ne parle que si elle est ouverte. Pendant une séance ou un appel, elle attend.
 */
object Plan2027Reminder {
    private const val CHANNEL = "yanis_2027"
    private const val REQ_ALARM = 7501
    private const val REQ_LATER = 7502
    private const val REQ_OPEN = 7503
    private const val NOTIF = 7504
    private const val REQ_MOVED = 7505
    private const val EXTRA_LATER = "later"
    /** Décalé par YANIS pour ne pas s'empiler, pas demandé par lui. */
    const val EXTRA_MOVED = "moved"

    private fun intent(ctx: Context, req: Int, later: Boolean): PendingIntent = PendingIntent.getBroadcast(
        ctx, req, Intent(ctx, Plan2027Receiver::class.java).putExtra(EXTRA_LATER, later),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun arm(ctx: Context, at: Long, pi: PendingIntent) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        runCatching {
            if (android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    /** Idempotent : annule puis réarme le prochain passage. */
    fun schedule(ctx: Context) {
        val app = ctx.applicationContext
        val s = Plan2027Store.load(app)
        val pi = intent(app, REQ_ALARM, false)
        (app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager)?.cancel(pi)
        if ((s.started || s.ideas.isNotEmpty() || com.yanis.arc.control.SportBridge.isInstalled(app)) && s.reminder.on) arm(app, SportReminder.nextTrigger(ZonedDateTime.now(), s.reminder.minutes).toInstant().toEpochMilli(), pi)
    }

    /** « Dans 30 minutes ». */
    fun later(ctx: Context, minutes: Int) =
        arm(ctx.applicationContext, System.currentTimeMillis() + minutes * 60_000L, intent(ctx.applicationContext, REQ_LATER, true))

    fun run(ctx: Context, asked: Boolean) {
        val app = ctx.applicationContext
        val fresh = runCatching { Plan2027Store.syncSport(app) }.getOrDefault(false)
        val s = Plan2027Store.load(app)
        val today = LocalDate.now()
        val monthly = com.yanis.arc.data.MonthPoint.due(today) && s.reminder.on && com.yanis.arc.control.SportBridge.isInstalled(app)
        if (!asked && !monthly && !Plan2027.reminderDue(s, today)) return
        val calling = (app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.mode.let { it == AudioManager.MODE_IN_CALL || it == AudioManager.MODE_RINGTONE }
        val training = (com.yanis.arc.control.SportBridge.fetch(app) as? com.yanis.arc.control.SportBridge.Fetch.Ok)?.summary?.workoutActive == true
        if (calling || training) { later(app, 45); return }
        if (!asked) when (val t = Pace.claim(app, Pace.Kind.PLAN)) {
            is Pace.Turn.Later -> { arm(app, System.currentTimeMillis() + t.minutes * 60_000L, PendingIntent.getBroadcast(app, REQ_MOVED,
                Intent(app, Plan2027Receiver::class.java).putExtra(EXTRA_MOVED, true), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)); return }
            Pace.Turn.Drop -> return
            Pace.Turn.Go -> {}
        } else Pace.posted(app)
        val sunday = today.dayOfWeek.value == 7
        val text = if (monthly) "Bilan de la semaine et point du mois sur votre objectif." else if (!s.started) "Bilan de la semaine : vos idées à trier."
            else (if (sunday) "Bilan de la semaine Mon 2027. " else "") + Plan2027.checkText(s, today) +
                (if (fresh && s.fit.any { it.date == today.toString() && it.status == "completed" }) " Séance déjà validée dans Fitness." else "")
        MorningBriefing.postVoice(app, CHANNEL, "Mon 2027 (check du jour)", NOTIF, REQ_OPEN, "YANIS — Mon 2027", text,
            MorningBriefing.MARK_2027 + text, wake = false)
    }
}

class Plan2027Receiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext
        val later = intent?.getBooleanExtra("later", false) == true
        val async = goAsync()
        Thread {
            try {
                if (!later && intent?.getBooleanExtra(Plan2027Reminder.EXTRA_MOVED, false) != true) Plan2027Reminder.schedule(app)
                Plan2027Reminder.run(app, later)
            } catch (_: Exception) {
            } finally {
                async.finish()
            }
        }.start()
    }
}

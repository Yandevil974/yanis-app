package com.yanis.arc.briefing

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import com.yanis.arc.control.PhoneCalendar
import com.yanis.arc.data.AgendaBook
import java.time.LocalDate
import java.time.ZonedDateTime

/** Le point agenda du jeudi : une notification, à 9 h par défaut. Il ne parle que de l'agenda. */
object AgendaThursday {
    private const val PREFS = "yanis_agenda_jeudi"
    private const val CHANNEL = "yanis_agenda"
    private const val REQ_ALARM = 7601
    private const val REQ_LATER = 7602
    private const val REQ_OPEN = 7603
    private const val NOTIF = 7604

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun on(ctx: Context) = prefs(ctx).getBoolean("on", true)
    fun minutes(ctx: Context) = prefs(ctx).getInt("minutes", AgendaBook.DEFAULT_MINUTES)

    fun set(ctx: Context, on: Boolean, minutes: Int) {
        prefs(ctx).edit().putBoolean("on", on).putInt("minutes", minutes).apply()
        schedule(ctx)
    }

    private fun intent(ctx: Context, req: Int): PendingIntent = PendingIntent.getBroadcast(
        ctx, req, Intent(ctx, AgendaThursdayReceiver::class.java).putExtra("later", req == REQ_LATER),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun arm(ctx: Context, at: Long, pi: PendingIntent) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        runCatching {
            if (android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    /** Idempotent : annule puis réarme le prochain jeudi. */
    fun schedule(ctx: Context) {
        val app = ctx.applicationContext
        val pi = intent(app, REQ_ALARM)
        (app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager)?.cancel(pi)
        if (on(app)) arm(app, AgendaBook.nextThursday(ZonedDateTime.now(), minutes(app)).toInstant().toEpochMilli(), pi)
    }

    fun run(ctx: Context) {
        val app = ctx.applicationContext
        if (!on(app)) return
        val calling = (app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.mode.let { it == AudioManager.MODE_IN_CALL || it == AudioManager.MODE_RINGTONE }
        if (calling) { arm(app, System.currentTimeMillis() + 45 * 60_000L, intent(app, REQ_LATER)); return }
        val n = PhoneCalendar.upcoming(app, LocalDate.now(), 7).size
        when (val t = Pace.claim(app, Pace.Kind.AGENDA)) { is Pace.Turn.Later -> { arm(app, System.currentTimeMillis() + t.minutes * 60_000L, intent(app, REQ_LATER)); return }; Pace.Turn.Drop -> return; Pace.Turn.Go -> {} }
        val text = "Point agenda du jeudi. $n rendez-vous notés pour les 7 jours. Montrez-moi votre cahier."
        MorningBriefing.postVoice(app, CHANNEL, "Agenda (jeudi)", NOTIF, REQ_OPEN, "YANIS — Agenda", text,
            MorningBriefing.MARK_AGENDA + text, wake = false)
    }
}

class AgendaThursdayReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext
        val later = intent?.getBooleanExtra("later", false) == true
        val async = goAsync()
        Thread {
            try {
                if (!later) AgendaThursday.schedule(app)
                AgendaThursday.run(app)
            } catch (_: Exception) {
            } finally {
                async.finish()
            }
        }.start()
    }
}

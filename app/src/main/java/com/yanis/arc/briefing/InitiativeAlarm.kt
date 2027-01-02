package com.yanis.arc.briefing

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import com.yanis.arc.data.Initiatives
import com.yanis.arc.data.MessageAlert
import java.time.LocalDate
import java.time.ZonedDateTime

/** Une initiative pressée (aujourd'hui ou demain) quand il ne parle pas à YANIS : une notification par jour au plus, qui ne parle que s'il la touche. */
object InitiativeAlarm {
    private const val REQ_ALARM = 7611
    private const val REQ_OPEN = 7612
    private const val NOTIF = 7613
    private const val REQ_MOVED = 7614
    val TIMES = listOf(10 * 60, 19 * 60)

    fun nextTimes(now: ZonedDateTime): ZonedDateTime = TIMES.map { SportReminder.nextTrigger(now, it) }.minByOrNull { it.toInstant() }!!

    /** Idempotent : annule puis réarme le prochain passage. */
    fun schedule(ctx: Context) {
        val app = ctx.applicationContext
        val am = app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = PendingIntent.getBroadcast(app, REQ_ALARM, Intent(app, InitiativeReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        am.cancel(pi)
        runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextTimes(ZonedDateTime.now()).toInstant().toEpochMilli(), pi) }
    }

    fun run(ctx: Context) {
        val app = ctx.applicationContext
        val today = LocalDate.now(); val now = System.currentTimeMillis()
        val s = Initiatives.load(app)
        if (s.quiet || s.notified == today.toString() || ZonedDateTime.now().hour !in 8..21) return
        if (MessageAlert.isMuted(app, "", "", 0L) || MessageAlert.mode(app).isNotEmpty() || com.yanis.arc.voice.gemini.GeminiForegroundService.running) return
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL) return
        if ((app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.mode.let { it == AudioManager.MODE_IN_CALL || it == AudioManager.MODE_RINGTONE }) return
        if ((com.yanis.arc.control.SportBridge.fetch(app) as? com.yanis.arc.control.SportBridge.Fetch.Ok)?.summary?.workoutActive == true) return
        val idea = Initiatives.pick(s, Initiatives.look(app, true).filter { Initiatives.urgent(it, today) }, now, today) ?: return
        when (val t = Pace.claim(app, Pace.Kind.INITIATIVE)) {
            is Pace.Turn.Later -> { (app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager)?.let { am -> runCatching {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + t.minutes * 60_000L,
                    PendingIntent.getBroadcast(app, REQ_MOVED, Intent(app, InitiativeReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)) } }; return }
            Pace.Turn.Drop -> return
            Pace.Turn.Go -> {}
        }
        Initiatives.update(app) { Initiatives.told(it, idea, now, today).copy(notified = today.toString()) }
        MorningBriefing.postVoice(app, "yanis_initiatives", "Propositions de YANIS", NOTIF, REQ_OPEN, "YANIS a remarqué quelque chose", Initiatives.short(idea),
            MorningBriefing.MARK_INITIATIVE + idea.key + "|" + Initiatives.note(idea), wake = false)
    }
}

class InitiativeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext
        val async = goAsync()
        Thread {
            try { InitiativeAlarm.schedule(app); InitiativeAlarm.run(app) } catch (_: Exception) {} finally { async.finish() }
        }.start()
    }
}

package com.yanis.arc.briefing

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.yanis.arc.control.SportBridge
import com.yanis.arc.control.SportSummary
import com.yanis.arc.data.ProactivePrefs
import java.time.ZonedDateTime

/**
 * Sport proactif, lu à voix haute :
 *  - à l'heure du rappel sport (17 h 30 par défaut) : YANIS s'ouvre et dit la séance du jour, le bilan à faire, la pesée, les photos ;
 *    il demande si on lance la séance (oui → l'appli de sport démarre ; stop → plus de rappel aujourd'hui) ;
 *  - une seule relance 30 minutes plus tard si quelque chose est encore à faire ;
 *  - chaque soir à 20 h 30 : la fiche de repas de demain, telle qu'elle est dans l'appli de sport.
 * Rien ne se déclenche si l'appli de sport n'a rien publié ; rien n'est inventé.
 */
object SportReminder {
    private const val CHANNEL = "yanis_sport_voice"
    private const val CHANNEL_NAME = "Sport et repas (lus à voix haute)"
    private const val REQ_ALARM = 7402
    private const val NOTIF_ID = 7403
    private const val REQ_START = 7404
    private const val REQ_OPEN = 7405
    private const val REQ_MEALS = 7406
    private const val REQ_RELANCE = 7407
    private const val NOTIF_MEALS = 7408
    private const val REQ_OPEN_MEALS = 7409
    private const val REQ_QUIET = 7410
    private const val REQ_EVENING = 7411
    private const val NOTIF_EVENING = 7412
    private const val REQ_OPEN_EVENING = 7413

    private const val REQ_FOLLOWUP = 7414 // et 7415 : un par passage

    private const val REQ_FOLLOWUP_MOVED = 7416
    private const val REQ_RELANCE_MOVED = 7419

    private const val REQ_MOVE_SOON = 7417
    private const val REQ_MOVE_NOW = 7418

    const val EXTRA_KIND = "kind"
    const val KIND_MOVE_SOON = "move_soon"
    const val KIND_MOVE_NOW = "move_now"
    const val KIND_SPORT = "sport"
    const val KIND_MEALS = "meals"
    const val KIND_RELANCE = "relance"
    const val KIND_QUIET = "quiet"
    const val KIND_EVENING = "evening"
    const val KIND_FOLLOWUP = "followup"
    const val KIND_FOLLOWUP_MOVED = "followup_moved"

    /** Heure fixe de la fiche de repas de la veille : 20 h 30. */
    const val MEALS_MINUTES = 20 * 60 + 30
    const val RELANCE_DELAY_MS = 30 * 60_000L

    /** Prochain passage strictement après [now]. Pure : testable. */
    fun nextTrigger(now: ZonedDateTime, minutes: Int): ZonedDateTime {
        val m = minutes.coerceIn(0, 24 * 60 - 1)
        val today = now.toLocalDate().atTime(m / 60, m % 60).atZone(now.zone)
        return if (today.isAfter(now)) today else now.toLocalDate().plusDays(1).atTime(m / 60, m % 60).atZone(now.zone)
    }

    private fun alarmIntent(ctx: Context, req: Int, kind: String): PendingIntent = PendingIntent.getBroadcast(
        ctx, req, Intent(ctx, SportReminderReceiver::class.java).putExtra(EXTRA_KIND, kind),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun arm(am: AlarmManager, at: Long, pi: PendingIntent) {
        runCatching {
            if (android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms())
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    /** Idempotent : annule puis réarme le rappel sport et la fiche de repas si activés et l'appli de sport installée. */
    fun schedule(ctx: Context) {
        val app = ctx.applicationContext
        val am = app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        // Bilan du soir : indépendant de l'appli de sport (21 h, et le dimanche il contient le bilan de la semaine).
        val evening = alarmIntent(app, REQ_EVENING, KIND_EVENING)
        am.cancel(evening)
        arm(am, nextTrigger(ZonedDateTime.now(), Evening.MINUTES).toInstant().toEpochMilli(), evening)
        // Relances des promesses et messages en attente : indépendantes de l'appli de sport aussi.
        Relance.WINDOWS.forEachIndexed { i, minutes ->
            val pi = alarmIntent(app, REQ_FOLLOWUP + i, KIND_FOLLOWUP)
            am.cancel(pi)
            arm(am, nextTrigger(ZonedDateTime.now(), minutes).toInstant().toEpochMilli(), pi)
        }
        armMove(app, am)
        val sport = alarmIntent(app, REQ_ALARM, KIND_SPORT)
        val meals = alarmIntent(app, REQ_MEALS, KIND_MEALS)
        am.cancel(sport); am.cancel(meals); am.cancel(alarmIntent(app, REQ_RELANCE, KIND_RELANCE))
        if (!ProactivePrefs.sportNudges(app) || !SportBridge.isInstalled(app)) return
        val now = ZonedDateTime.now()
        arm(am, nextTrigger(now, ProactivePrefs.sportNudgeMinutes(app)).toInstant().toEpochMilli(), sport)
        arm(am, nextTrigger(now, MEALS_MINUTES).toInstant().toEpochMilli(), meals)
    }

    /** Séance reportée : demandée par lui, donc indépendante du réglage des rappels sport. */
    private fun armMove(app: Context, am: AlarmManager) {
        val soon = alarmIntent(app, REQ_MOVE_SOON, KIND_MOVE_SOON); val due = alarmIntent(app, REQ_MOVE_NOW, KIND_MOVE_NOW)
        am.cancel(soon); am.cancel(due)
        val m = SportMove.get(app) ?: return
        val (first, second) = SportMove.alarms(m.at, System.currentTimeMillis())
        first?.let { arm(am, it, soon) }
        second?.let { arm(am, it, due) }
    }

    /** Reporte la séance. Les rappels du jour quitté se taisent. Faux si rien n'a pu être gardé. */
    fun move(ctx: Context, m: SportMove.Move): Boolean {
        val app = ctx.applicationContext
        if (!SportMove.set(app, m)) return false
        val today = SportBridge.todayKey()
        if (m.day(java.time.ZoneId.systemDefault()).toString() != today) quiet(app)
        else if (ProactivePrefs.sportQuietDay(app) == today) ProactivePrefs.setSportQuietDay(app, "")
        val am = app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        armMove(app, am)
        return true
    }

    fun runMove(ctx: Context, soon: Boolean) {
        val app = ctx.applicationContext
        val m = SportMove.get(app) ?: return
        val s = (SportBridge.fetch(app) as? SportBridge.Fetch.Ok)?.summary?.takeIf { it.ready && !it.isStale(SportBridge.todayKey()) }
        if (s != null && (s.workoutActive || s.today.any { it.status == "completed" })) return // déjà en cours ou faite
        val pain = s?.painToday == true
        val text = SportMove.phrase(m, soon, java.time.ZoneId.systemDefault()) + if (pain) " Une douleur est signalée aujourd'hui dans l'appli de sport : mieux vaut ne pas la lancer." else ""
        postSport(app, SportSummary.Nudge("YANIS — séance reportée", text, !soon && !pain && SportBridge.isInstalled(app)), "")
    }

    private fun quietToday(ctx: Context) = ProactivePrefs.sportQuietDay(ctx) == SportBridge.todayKey()

    /** Rappel sport. À appeler hors du fil principal. Renvoie le texte publié, ou null s'il n'y avait rien à dire. */
    fun run(ctx: Context, force: Boolean = false): String? {
        val app = ctx.applicationContext
        if (!force && (!ProactivePrefs.sportNudges(app) || quietToday(app))) return null
        // Séance reportée à plus tard : elle a ses propres rappels.
        if (!force && SportMove.get(app)?.let { it.at > System.currentTimeMillis() } == true) return null
        val ok = SportBridge.fetch(app) as? SportBridge.Fetch.Ok ?: return null
        val nudge = ok.summary.nudge(SportBridge.todayKey()) ?: return null
        postSport(app, nudge, "")
        if (!force) scheduleRelance(app)
        return nudge.text
    }

    private fun scheduleRelance(ctx: Context) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        arm(am, System.currentTimeMillis() + RELANCE_DELAY_MS, alarmIntent(ctx, REQ_RELANCE, KIND_RELANCE))
    }

    /** Décalé pour ne pas s'empiler. Codes à part : [schedule], appelé par chaque rappel, n'y touche pas. */
    private fun postpone(ctx: Context, req: Int, kind: String, minutes: Int) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        arm(am, System.currentTimeMillis() + minutes * 60_000L, alarmIntent(ctx, req, kind))
    }
    fun postponeFollowup(ctx: Context, minutes: Int) = postpone(ctx.applicationContext, REQ_FOLLOWUP_MOVED, KIND_FOLLOWUP_MOVED, minutes)

    /** Relance unique : seulement s'il reste quelque chose à faire dans le résumé actuel et si l'utilisateur n'a pas dit stop. */
    fun runRelance(ctx: Context): String? {
        val app = ctx.applicationContext
        if (!ProactivePrefs.sportNudges(app) || quietToday(app)) return null
        val ok = SportBridge.fetch(app) as? SportBridge.Fetch.Ok ?: return null
        val nudge = ok.summary.nudge(SportBridge.todayKey()) ?: return null
        when (val t = Pace.claim(app, Pace.Kind.SPORT_AGAIN)) {
            is Pace.Turn.Later -> { postpone(app, REQ_RELANCE_MOVED, KIND_RELANCE, t.minutes); return null }
            Pace.Turn.Drop -> return null
            Pace.Turn.Go -> {}
        }
        postSport(app, nudge, "Petit rappel. ")
        return nudge.text
    }

    /** Fiche de repas de demain. Renvoie le texte publié ou null. */
    fun runMeals(ctx: Context, force: Boolean = false): String? {
        val app = ctx.applicationContext
        if (!force && !ProactivePrefs.sportNudges(app)) return null
        val ok = SportBridge.fetch(app) as? SportBridge.Fetch.Ok ?: return null
        if (!ok.summary.ready) return null
        val text = ok.summary.mealsEvening(SportBridge.todayKey())
        MorningBriefing.postVoice(
            app, CHANNEL, CHANNEL_NAME, NOTIF_MEALS, REQ_OPEN_MEALS,
            "YANIS — repas de demain", text, MorningBriefing.MARK_MEALS + text
        )
        Pace.posted(app)
        return text
    }

    /** Rendez-vous de l'agenda à la date donnée, « titre à HH:mm » ; vide sans l'autorisation Calendrier. */
    private fun eventsOn(ctx: Context, date: java.time.LocalDate): List<String> {
        if (androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.READ_CALENDAR) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED) return emptyList()
        val zone = java.time.ZoneId.systemDefault()
        val from = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return runCatching {
            val out = ArrayList<String>()
            ctx.contentResolver.query(
                android.provider.CalendarContract.Events.CONTENT_URI,
                arrayOf(android.provider.CalendarContract.Events.TITLE, android.provider.CalendarContract.Events.DTSTART),
                "${android.provider.CalendarContract.Events.DTSTART} BETWEEN ? AND ?", arrayOf(from.toString(), to.toString()),
                "${android.provider.CalendarContract.Events.DTSTART} ASC"
            )?.use { c ->
                val fmt = java.text.SimpleDateFormat("HH:mm", java.util.Locale.FRANCE)
                while (c.moveToNext() && out.size < 4) {
                    val title = c.getString(0)?.take(60) ?: continue
                    out.add("$title à ${fmt.format(java.util.Date(c.getLong(1)))}")
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    /** Bilan du soir. Renvoie le texte publié, ou null si les alertes sont coupées aujourd'hui. */
    fun runEvening(ctx: Context, force: Boolean = false): String? {
        val app = ctx.applicationContext
        if (!force && com.yanis.arc.data.MessageAlert.isMuted(app, "", "", 0L)) return null
        val today = java.time.LocalDate.now()
        val sport = (SportBridge.fetch(app) as? SportBridge.Fetch.Ok)?.summary
        Evening.snapshot(sport, today)?.let { d -> runCatching { com.yanis.arc.data.Ledger.update(app) { it.snapshot(d) } } }
        val tomorrow = today.plusDays(1)
        val zone = java.time.ZoneId.systemDefault()
        val hour = java.text.SimpleDateFormat("HH:mm", java.util.Locale.FRANCE)
        val reminders = runCatching {
            com.yanis.arc.data.ReminderStore.pendingItems(app)
                .filter { java.time.Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() == tomorrow }
                .map { (if (it.speak) "réveil" else it.text.take(50)) + " à " + hour.format(java.util.Date(it.at)) }
        }.getOrDefault(emptyList())
        val moved = SportMove.get(app)?.takeIf { it.day(zone) == tomorrow }?.let { listOf("${it.name}, reportée, à ${it.hour(zone)}") }.orEmpty()
        val text = Evening.build(Evening.Input(
            today, sport, eventsOn(app, tomorrow), moved + reminders, com.yanis.arc.data.Ledger.load(app),
            sport?.takeIf { it.ready }?.planFor(tomorrow.toString())?.kcal,
            Trip.text(com.yanis.arc.data.IdleLines.events(app, System.currentTimeMillis(), zone), tomorrow, zone)
        ))
        MorningBriefing.postVoice(
            app, CHANNEL, CHANNEL_NAME, NOTIF_EVENING, REQ_OPEN_EVENING,
            "YANIS — bilan du soir", text, MorningBriefing.MARK_EVENING + text
        )
        Pace.posted(app)
        return text
    }

    fun quiet(ctx: Context) {
        val app = ctx.applicationContext
        ProactivePrefs.setSportQuietDay(app, SportBridge.todayKey())
        (app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager)?.cancel(alarmIntent(app, REQ_RELANCE, KIND_RELANCE))
        // « Pas aujourd'hui » vaut aussi pour une séance reportée à aujourd'hui.
        SportMove.get(app)?.takeIf { it.day(java.time.ZoneId.systemDefault()).toString() == SportBridge.todayKey() }?.let {
            SportMove.clear(app); (app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager)?.let { am -> armMove(app, am) }
        }
        (app.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)?.cancel(NOTIF_ID)
    }

    private fun postSport(ctx: Context, n: SportSummary.Nudge, prefix: String) {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val shown = prefix + n.text
        Pace.posted(ctx)
        MorningBriefing.postVoice(ctx, CHANNEL, CHANNEL_NAME, NOTIF_ID, REQ_OPEN, n.title, shown, MorningBriefing.MARK_SPORT + shown) { b ->
            if (n.canStart) {
                val start = PendingIntent.getActivity(ctx, REQ_START, SportBridge.intentFor(SportBridge.commandUri("start")!!), flags)
                b.addAction(0, "LANCER LA SÉANCE", start)
            }
            b.addAction(0, "PAS AUJOURD'HUI", alarmIntent(ctx, REQ_QUIET, KIND_QUIET))
        }
    }
}

class SportReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext
        val kind = intent?.getStringExtra(SportReminder.EXTRA_KIND) ?: SportReminder.KIND_SPORT
        val async = goAsync()
        Thread {
            try {
                when (kind) {
                    SportReminder.KIND_MOVE_SOON -> SportReminder.runMove(app, true)
                    SportReminder.KIND_MOVE_NOW -> SportReminder.runMove(app, false)
                    SportReminder.KIND_QUIET -> SportReminder.quiet(app)
                    SportReminder.KIND_RELANCE -> SportReminder.runRelance(app)
                    SportReminder.KIND_EVENING -> { SportReminder.schedule(app); SportReminder.runEvening(app) }
                    SportReminder.KIND_FOLLOWUP -> { SportReminder.schedule(app); Relance.run(app) }
                    SportReminder.KIND_FOLLOWUP_MOVED -> Relance.run(app)
                    SportReminder.KIND_MEALS -> { SportReminder.schedule(app); SportReminder.runMeals(app) }
                    else -> { SportReminder.schedule(app); SportReminder.run(app) } // réarme le lendemain d'abord
                }
            } catch (_: Exception) {
            } finally {
                async.finish()
            }
        }.start()
    }
}

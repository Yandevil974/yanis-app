package com.yanis.arc

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.yanis.arc.data.ReminderStore
import com.yanis.arc.data.RoutineStore
import com.yanis.arc.data.TimerStore

/**
 * PERSISTANCE AU REDÉMARRAGE ET AUX MISES À JOUR (Lot A / v59).
 *
 * Android efface toutes les alarmes `AlarmManager` à l'extinction du téléphone
 * et parfois lors du remplacement d'une APK. Ce récepteur :
 * 1. reprogramme le minuteur en cours (ou notifie s'il est échu pendant l'arrêt) ;
 * 2. reprogramme tous les rappels et réveils parlés à venir (ou notifie ceux
 *    manqués pendant l'extinction) ;
 * 3. reprogramme les routines quotidiennes ;
 * 4. passe immédiatement en alarme exacte dès que l'utilisateur accorde
 *    « Alarmes et rappels précis » dans les réglages Android.
 */
class YanisBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: ""
        restoreAllSchedules(context)

        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == "android.intent.action.QUICKBOOT_POWERON"
        ) {
            runCatching {
                val i = Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    putExtra("fromBoot", true)
                }
                context.startActivity(i)
            }
        }
    }

    companion object {
        /** Idempotent : peut être appelé au boot, après mise à jour APK ou au démarrage de YANIS. */
        fun restoreAllSchedules(context: Context) {
            val appCtx = context.applicationContext
            runCatching { TimerStore.restoreAfterBoot(appCtx) }
            runCatching { ReminderStore.restoreAfterBoot(appCtx) }
            runCatching { RoutineStore.rescheduleAll(appCtx) }
            runCatching { com.yanis.arc.briefing.MorningBriefing.schedule(appCtx) }
            runCatching { com.yanis.arc.briefing.ProactiveHome.register(appCtx) }
            runCatching { com.yanis.arc.briefing.SportReminder.schedule(appCtx) }
            runCatching { com.yanis.arc.data.Atelier.schedule(appCtx) }
            runCatching { com.yanis.arc.briefing.Plan2027Reminder.schedule(appCtx) }
            runCatching { com.yanis.arc.briefing.AgendaThursday.schedule(appCtx) }
            runCatching { com.yanis.arc.briefing.InitiativeAlarm.schedule(appCtx) }
            runCatching { com.yanis.arc.accessibility.FillSites.apply(appCtx) }
            runCatching { YanisWidgetProvider.refreshAll(appCtx) }
            runCatching { com.yanis.arc.watch.GearLocalServer.sync(appCtx) }
        }
    }
}

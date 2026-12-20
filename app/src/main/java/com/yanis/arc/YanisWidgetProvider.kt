package com.yanis.arc

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import com.yanis.arc.ai.AiConfigStore
import com.yanis.arc.ai.AiProvider
import com.yanis.arc.ai.ArenaMode
import com.yanis.arc.data.NotesStore
import com.yanis.arc.data.ReminderStore
import com.yanis.arc.data.TimerStore

/**
 * WIDGET YANIS (Lot B / v60) — écran d'accueil et écran externe One UI.
 *
 * Conçu avec `RemoteViews` pur (aucune boucle en arrière-plan qui vide la
 * batterie) :
 * - l'heure (`TextClock`) et le compte à rebours du minuteur ou du chrono
 *   (`Chronometer`) sont animés nativement par l'écran d'accueil Android ;
 * - `◉ PARLER` ouvre directement YANIS en écoute vocale ;
 * - `◈ HUD` ouvre l'interface YANIS ;
 * - `⚙` ouvre directement l'écran des réglages ;
 * - `STOP` annule le minuteur ou arrête le chrono sans même ouvrir l'appli.
 */
class YanisWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_STOP_ACTIVE -> {
                if (TimerStore.remainingMs(context) > 0L) {
                    TimerStore.cancel(context)
                } else if (TimerStore.stopwatchRunning(context)) {
                    TimerStore.stopStopwatch(context)
                }
                refreshAll(context)
                return
            }
            ACTION_REFRESH -> {
                refreshAll(context)
                return
            }
        }
        super.onReceive(context, intent)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val views = buildViews(context)
        for (id in appWidgetIds) {
            runCatching { appWidgetManager.updateAppWidget(id, views) }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        runCatching { appWidgetManager.updateAppWidget(appWidgetId, buildViews(context)) }
    }

    companion object {
        const val ACTION_STOP_ACTIVE = "com.yanis.arc.widget.ACTION_STOP_ACTIVE"
        const val ACTION_REFRESH = "com.yanis.arc.widget.ACTION_REFRESH"

        private const val REQ_TALK = 7601
        private const val REQ_HUD = 7602
        private const val REQ_SETTINGS = 7603
        private const val REQ_STOP = 7604
        private const val REQ_REFRESH = 7605

        /** Rafraîchit tous les widgets YANIS posés à l'écran (sans erreur s'il n'y en a aucun). */
        fun refreshAll(context: Context) {
            runCatching {
                val appCtx = context.applicationContext
                val mgr = AppWidgetManager.getInstance(appCtx) ?: return
                val ids = mgr.getAppWidgetIds(ComponentName(appCtx, YanisWidgetProvider::class.java))
                if (ids == null || ids.isEmpty()) return
                val views = buildViews(appCtx)
                for (id in ids) {
                    mgr.updateAppWidget(id, views)
                }
            }
        }

        /** Demande à l'écran d'accueil Samsung d'épingler le widget YANIS. */
        fun requestPin(context: Context): Pair<Boolean, String> {
            return runCatching {
                val mgr = AppWidgetManager.getInstance(context)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && mgr.isRequestPinAppWidgetSupported) {
                    val ok = mgr.requestPinAppWidget(
                        ComponentName(context, YanisWidgetProvider::class.java),
                        null,
                        null
                    )
                    if (ok) {
                        true to "Confirme « Ajouter » dans la fenêtre Samsung qui vient de s'ouvrir."
                    } else {
                        false to "Le lanceur actuel n'accepte pas l'ajout automatique : fais un appui long sur l'écran d'accueil Samsung → Widgets → YANIS."
                    }
                } else {
                    false to "Si YANIS est défini comme ton écran d'accueil principal, il n'héberge pas de widgets. Sur l'écran Samsung One UI (ou l'écran externe), fais un appui long → Widgets → YANIS."
                }
            }.getOrElse {
                false to "Fais un appui long sur un espace vide de l'écran d'accueil Samsung → Widgets → YANIS."
            }
        }

        private fun buildViews(context: Context): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.yanis_widget)

            // 1. Moteur IA + batterie
            val ai = runCatching { AiConfigStore.load(context) }.getOrNull()
            val engineLabel = when {
                ai == null || !ai.isConfigured || ai.mode == ArenaMode.LOCAL -> "LOCAL"
                ai.mode == ArenaMode.COLLABORATION -> "ARÈNE"
                else -> "SOLO·${AiProvider.byId(ai.primaryProvider).label.uppercase()}"
            }
            val bat = runCatching {
                val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
                bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
            }.getOrDefault(-1)
            val headerRight = if (bat in 0..100) "$engineLabel · $bat%" else engineLabel
            views.setTextViewText(R.id.widget_engine, headerRight)

            // 2. État temps réel : minuteur > chrono > prochain rappel > dernière note
            val timerLeft = TimerStore.remainingMs(context)
            when {
                timerLeft > 0L -> {
                    val lbl = TimerStore.label(context)
                    val title = if (lbl.isBlank()) {
                        "Minuteur → ${TimerStore.clockOf(TimerStore.deadline(context))}"
                    } else {
                        "Minuteur · $lbl"
                    }
                    views.setTextViewText(R.id.widget_status, title)
                    views.setViewVisibility(R.id.widget_chrono, View.VISIBLE)
                    views.setChronometerCountDown(R.id.widget_chrono, true)
                    views.setChronometer(
                        R.id.widget_chrono,
                        SystemClock.elapsedRealtime() + timerLeft,
                        null,
                        true
                    )
                    views.setViewVisibility(R.id.widget_stop_btn, View.VISIBLE)
                }
                TimerStore.stopwatchRunning(context) -> {
                    val elapsed = TimerStore.stopwatchElapsedMs(context)
                    views.setTextViewText(R.id.widget_status, "Chrono en cours")
                    views.setViewVisibility(R.id.widget_chrono, View.VISIBLE)
                    views.setChronometerCountDown(R.id.widget_chrono, false)
                    views.setChronometer(
                        R.id.widget_chrono,
                        SystemClock.elapsedRealtime() - elapsed,
                        null,
                        true
                    )
                    views.setViewVisibility(R.id.widget_stop_btn, View.VISIBLE)
                }
                else -> {
                    views.setChronometer(R.id.widget_chrono, SystemClock.elapsedRealtime(), null, false)
                    views.setViewVisibility(R.id.widget_chrono, View.GONE)
                    views.setViewVisibility(R.id.widget_stop_btn, View.GONE)

                    val nextRem = ReminderStore.pendingItems(context).firstOrNull()
                    val statusLine = if (nextRem != null) {
                        val kind = if (nextRem.speak) "Réveil parlé" else nextRem.text
                        "Prochain · ${TimerStore.clockOf(nextRem.at)} — $kind"
                    } else {
                        val lastNote = NotesStore.all(context).lastOrNull()
                        if (lastNote != null) "Note · ${lastNote.text}"
                        else "Prêt · touche PARLER pour écouter"
                    }
                    views.setTextViewText(R.id.widget_status, statusLine)
                }
            }

            // 3. Actions (requestCode distincts obligatoires pour ne pas fusionner les extras)
            val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

            val talkIntent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(MainActivity.EXTRA_VOICE, true)
                putExtra(MainActivity.EXTRA_OPEN_SETTINGS, false)
            }
            views.setOnClickPendingIntent(
                R.id.widget_btn_talk,
                PendingIntent.getActivity(context, REQ_TALK, talkIntent, piFlags)
            )

            val hudIntent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(MainActivity.EXTRA_VOICE, false)
                putExtra(MainActivity.EXTRA_OPEN_SETTINGS, false)
            }
            views.setOnClickPendingIntent(
                R.id.widget_btn_open,
                PendingIntent.getActivity(context, REQ_HUD, hudIntent, piFlags)
            )

            val settingsIntent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(MainActivity.EXTRA_VOICE, false)
                putExtra(MainActivity.EXTRA_OPEN_SETTINGS, true)
            }
            views.setOnClickPendingIntent(
                R.id.widget_btn_settings,
                PendingIntent.getActivity(context, REQ_SETTINGS, settingsIntent, piFlags)
            )

            val stopIntent = Intent(context, YanisWidgetProvider::class.java).apply {
                action = ACTION_STOP_ACTIVE
            }
            views.setOnClickPendingIntent(
                R.id.widget_stop_btn,
                PendingIntent.getBroadcast(context, REQ_STOP, stopIntent, piFlags)
            )

            val refreshIntent = Intent(context, YanisWidgetProvider::class.java).apply {
                action = ACTION_REFRESH
            }
            views.setOnClickPendingIntent(
                R.id.widget_header,
                PendingIntent.getBroadcast(context, REQ_REFRESH, refreshIntent, piFlags)
            )

            return views
        }
    }
}

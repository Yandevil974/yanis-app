package com.yanis.arc.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.yanis.arc.brain.MemoryStore
import com.yanis.arc.brain.ScenarioEngine
import com.yanis.arc.brain.ToolBridge
import com.yanis.arc.control.AndroidController
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * ROUTINES AUTOMATIQUES (v53).
 *
 * Une routine = un DÉCLENCHEUR + un SCÉNARIO déjà connu de YANIS.
 *   charger  : chargeur branché
 *   nuit     : chargeur branché après 21 h (le cas le plus utile)
 *   casque   : casque ou écouteurs filaires branchés
 *   heure    : tous les jours à HH:MM
 *
 * Principe de sécurité : une routine ne joue JAMAIS un texte libre et jamais
 * une action inventée par un modèle. Elle rejoue les étapes d'un scénario du
 * catalogue fermé ([ScenarioEngine]) : uniquement des outils connus.
 *
 * LIMITE HONNÊTE : Android n'autorise pas une application en arrière-plan à
 * ouvrir une autre application. Une routine qui a besoin de l'interface
 * (ouvrir Maps, par exemple) est donc mise EN ATTENTE et s'exécute dès que
 * YANIS revient au premier plan. Les actions sans interface (Ne pas déranger,
 * luminosité, volume, musique) s'exécutent immédiatement, même écran éteint.
 */
data class Routine(
    val id: String,
    val trigger: String,          // charger | casque | heure | nuit
    val scenarioId: String,       // focus | work | sleep | relax | evening
    val hour: Int = 22,
    val minute: Int = 0,
    var pending: Boolean = false
) {
    fun triggerLabel(): String = when (trigger) {
        "charger" -> "Chargeur branché"
        "nuit" -> "Chargeur branché après 21 h"
        "casque" -> "Casque ou écouteurs branchés"
        "heure" -> "Chaque jour à %02d:%02d".format(hour, minute)
        else -> trigger
    }

    fun describe(): String =
        triggerLabel() + " → " + (ScenarioEngine.get(scenarioId)?.title ?: scenarioId)
}

object RoutineStore {

    private const val PREFS = "yanis_routines"
    private const val KEY = "list"
    private const val KEY_LAST = "last_run"
    private const val KEY_PENDING = "pending"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun all(ctx: Context): List<Routine> {
        val raw = prefs(ctx).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id", "")
                val trigger = o.optString("trigger", "")
                val scenario = o.optString("scenario", "")
                if (id.isBlank() || trigger.isBlank() || scenario.isBlank()) null
                else Routine(id, trigger, scenario, o.optInt("hour", 22), o.optInt("minute", 0))
            }
        }.getOrDefault(emptyList())
    }

    private fun saveAll(ctx: Context, routines: List<Routine>) {
        val arr = JSONArray()
        routines.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("trigger", it.trigger)
                    .put("scenario", it.scenarioId)
                    .put("hour", it.hour)
                    .put("minute", it.minute)
            )
        }
        prefs(ctx).edit().putString(KEY, arr.toString()).apply()
    }

    fun add(ctx: Context, routine: Routine): Boolean {
        val list = all(ctx).toMutableList()
        if (routine.trigger == "heure") {
            list.removeAll { it.trigger == "heure" && it.hour == routine.hour && it.minute == routine.minute }
        } else {
            list.removeAll { it.trigger == routine.trigger }
        }
        list.add(routine)
        saveAll(ctx, list)
        if (routine.trigger == "heure") scheduleDaily(ctx, routine)
        return true
    }

    fun remove(ctx: Context, query: String): Boolean {
        val needle = query.lowercase().trim()
        val list = all(ctx)
        val doomed = list.filter {
            it.id.equals(query, ignoreCase = true) ||
                    it.trigger.contains(needle) ||
                    it.scenarioId.contains(needle) ||
                    it.describe().lowercase().contains(needle) ||
                    (needle.contains("routine") && it.trigger.contains(needle.replace("routine", "").trim()))
        }
        if (doomed.isEmpty()) return false
        saveAll(ctx, list - doomed.toSet())
        doomed.forEach { if (it.trigger == "heure") cancelDaily(ctx, it) }
        return true
    }

    fun clear(ctx: Context) {
        all(ctx).forEach { if (it.trigger == "heure") cancelDaily(ctx, it) }
        prefs(ctx).edit().remove(KEY).remove(KEY_PENDING).apply()
    }

    fun lastRun(ctx: Context): Long = prefs(ctx).getLong(KEY_LAST, 0L)

    // ------------------------------------------------------------------
    // Alarme quotidienne
    // ------------------------------------------------------------------

    private fun pendingDaily(ctx: Context, routine: Routine): PendingIntent {
        val intent = Intent(ctx, YanisRoutineReceiver::class.java)
            .putExtra("routine_id", routine.id)
        return PendingIntent.getBroadcast(
            ctx,
            routine.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun scheduleDaily(ctx: Context, routine: Routine) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, routine.hour.coerceIn(0, 23))
            set(Calendar.MINUTE, routine.minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        val pi = pendingDaily(ctx, routine)
        runCatching {
            val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
            if (canExact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
        }
    }

    private fun cancelDaily(ctx: Context, routine: Routine) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        am?.cancel(pendingDaily(ctx, routine))
    }

    /** Reprogramme les alarmes après un redémarrage. */
    fun rescheduleAll(ctx: Context) {
        all(ctx).filter { it.trigger == "heure" }.forEach { scheduleDaily(ctx, it) }
    }

    // ------------------------------------------------------------------
    // Exécution
    // ------------------------------------------------------------------

    /**
     * Exécute les routines du déclencheur donné.
     *
     * Renvoie (étapes réussies, texte du bilan). Si aucune interface n'est
     * disponible, la routine est marquée en attente : elle repartira au
     * prochain retour de YANIS au premier plan (voir [runPending]).
     */
    fun runFor(ctx: Context, trigger: String, afterHour: Int? = null): Pair<Int, String> {
        val activity = ActivityProvider.current
        val nowHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val routines = all(ctx).filter {
            it.trigger == trigger && (afterHour == null || nowHour >= afterHour)
        }
        if (routines.isEmpty()) return 0 to ""
        if (activity == null) {
            markPending(ctx, routines)
            return 0 to ""
        }

        val controller = AndroidController(activity)
        val bridge = ToolBridge(controller, MemoryStore(ctx), ctx)
        val report = StringBuilder()
        var succeeded = 0
        var needsUi = false
        for (routine in routines) {
            val scenario = ScenarioEngine.get(routine.scenarioId) ?: continue
            var ok = 0
            for (step in scenario.steps) {
                val result = bridge.executeStep(step)
                if (result.ok) ok++
                if (result.needsUserAction) needsUi = true
            }
            succeeded += ok
            report.append("${scenario.title} : $ok/${scenario.steps.size} actions. ")
        }
        if (needsUi) markPending(ctx, routines)
        prefs(ctx).edit().putLong(KEY_LAST, System.currentTimeMillis()).apply()
        return succeeded to report.toString().trim()
    }

    private fun markPending(ctx: Context, routines: List<Routine>) {
        val ids = routines.map { it.id }.toSet()
        prefs(ctx).edit().putStringSet(KEY_PENDING, ids).apply()
    }

    fun pendingCount(ctx: Context): Int =
        prefs(ctx).getStringSet(KEY_PENDING, emptySet())?.size ?: 0

    /**
     * Rejoue les routines restées en attente (appelé quand YANIS revient au
     * premier plan). Renvoie un bilan lisible, ou une chaîne vide.
     */
    fun runPending(ctx: Context, bridge: ToolBridge): String {
        val ids = prefs(ctx).getStringSet(KEY_PENDING, emptySet()).orEmpty()
        if (ids.isEmpty()) return ""
        val routines = all(ctx).filter { ids.contains(it.id) }
        val report = StringBuilder()
        for (routine in routines) {
            val scenario = ScenarioEngine.get(routine.scenarioId) ?: continue
            var ok = 0
            for (step in scenario.steps) {
                if (bridge.executeStep(step).ok) ok++
            }
            report.append("${scenario.title} : $ok/${scenario.steps.size} actions. ")
        }
        prefs(ctx).edit().remove(KEY_PENDING).apply()
        if (routines.isNotEmpty()) {
            prefs(ctx).edit().putLong(KEY_LAST, System.currentTimeMillis()).apply()
        }
        return report.toString().trim()
    }
}

/**
 * Android exige une Activity pour certaines actions. MainActivity publie une
 * référence faible ici, effacée dès qu'elle n'est plus visible.
 */
object ActivityProvider {
    @Volatile
    var current: android.app.Activity? = null
}

/** Reçoit les déclencheurs matériels et les alarmes horaires. */
class YanisRoutineReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: ""
        val routineId = intent.getStringExtra("routine_id")

        when {
            action == Intent.ACTION_POWER_CONNECTED -> {
                finish(context, "charger")
                finish(context, "nuit", afterHour = 21)
            }
            action == Intent.ACTION_HEADSET_PLUG && intent.getIntExtra("state", 0) == 1 ->
                finish(context, "casque")
            routineId != null -> {
                val routine = RoutineStore.all(context).firstOrNull { it.id == routineId }
                if (routine != null) {
                    finish(context, "heure")
                    RoutineStore.scheduleDaily(context, routine)
                }
            }
        }
    }

    private fun finish(context: Context, trigger: String, afterHour: Int? = null) {
        val (ok, report) = RoutineStore.runFor(context, trigger, afterHour)
        if (ok > 0) {
            TimerStore.notifyFired(
                context,
                if (report.isBlank()) "routine exécutée" else report
            )
        }
    }
}

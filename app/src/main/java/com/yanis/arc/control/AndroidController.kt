package com.yanis.arc.control

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.NotificationManager
import android.app.admin.DevicePolicyManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Process
import android.provider.AlarmClock
import android.provider.Settings
import android.view.KeyEvent
import android.view.WindowManager
import androidx.core.content.ContextCompat
import com.yanis.arc.YanisDeviceAdmin
import com.yanis.arc.data.ActivityLog
import com.yanis.arc.data.LastChange
import com.yanis.arc.data.NotesStore
import com.yanis.arc.data.NotifPrefs
import com.yanis.arc.data.ReminderStore
import com.yanis.arc.data.Routine
import com.yanis.arc.data.RoutineStore
import com.yanis.arc.data.NotificationAccess
import com.yanis.arc.data.TimerStore
import com.yanis.arc.data.YanisNotificationService
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Le moteur de contrôle Android de YANIS.
 *
 * RÈGLES DE CONCEPTION
 *  1. Aucune action n'est simulée : chaque méthode renvoie ce qui s'est
 *     VRAIMENT passé, et relit l'état système quand c'est possible.
 *  2. Aucune exécution de code arbitraire : seul un ensemble fermé d'actions
 *     est exposé (voir ToolBridge). L'IA ne peut pas inventer une action.
 *  3. Quand Android interdit une opération à une application ordinaire,
 *     on l'explique et on propose le panneau officiel — jamais de mensonge.
 *
 * Aucune permission « root », aucune astuce d'accessibilité détournée.
 */
class AndroidController private constructor(
    private val activity: Activity?,
    private val ctx: Context
) {
    constructor(activity: Activity) : this(activity, activity.applicationContext)
    constructor(context: Context) : this(context as? Activity, context.applicationContext)

    private val prefs by lazy { ctx.getSharedPreferences("yanis", Context.MODE_PRIVATE) }

    private fun startSafe(intent: Intent) {
        val runStart = {
            val liveAct = com.yanis.arc.data.ActivityProvider.current
                ?.takeIf { !it.isFinishing && !it.isDestroyed }
                ?: activity?.takeIf { !it.isFinishing && !it.isDestroyed }
            if (liveAct != null) {
                liveAct.startActivity(intent)
            } else {
                ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            runStart()
        } else {
            var thrown: Throwable? = null
            val latch = java.util.concurrent.CountDownLatch(1)
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                try {
                    runStart()
                } catch (t: Throwable) {
                    thrown = t
                } finally {
                    latch.countDown()
                }
            }
            latch.await(3, java.util.concurrent.TimeUnit.SECONDS)
            thrown?.let { throw it }
        }
    }

    init {
        // v54 : permet à LastChange de mémoriser l'état d'avant sans exiger un
        // contexte à chaque appel.
        LastChange.attach(ctx)
    }

    // ------------------------------------------------------------------
    // Applications
    // ------------------------------------------------------------------

    /** Ouvre réellement une application installée. */
    fun openApp(spokenName: String): ActionResult {
        val app = AppCatalog.find(ctx, spokenName)
        if (app == null) {
            val sugg = AppCatalog.suggestions(ctx, spokenName)
            val hint = if (sugg.isEmpty()) "" else " Je vois par exemple : ${sugg.joinToString(", ")}."
            return ActionResult.failed(
                spoken = "Je ne trouve pas d'application « $spokenName » sur ce téléphone.$hint",
                technical = "AppCatalog.find -> null pour '$spokenName'"
            )
        }
        val launch = try {
            ctx.packageManager.getLaunchIntentForPackage(app.packageName)
        } catch (_: Exception) {
            null
        } ?: if (app.activityName.isNotBlank()) {
            Intent(Intent.ACTION_MAIN).apply {
                setClassName(app.packageName, app.activityName)
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
        } else {
            return ActionResult.failed(
                spoken = "${app.label} est installée mais n'est pas lançable.",
                technical = "getLaunchIntentForPackage(${app.packageName}) -> null"
            )
        }

        return try {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startSafe(launch)
            // Vérification : le paquet est-il toujours lançable APRÈS le lancement ?
            val stillThere = AppCatalog.isLaunchable(ctx, app.packageName)
            ActionResult.done(
                spoken = "J'ouvre ${app.label}.",
                technical = "startActivity(${app.packageName}/${app.activityName}) OK, lançable=$stillThere",
                verified = stillThere
            )
        } catch (e: Exception) {
            ActionResult.failed(
                spoken = "Android a refusé l'ouverture de ${app.label}. " +
                        "C'est peut-être une application protégée.",
                technical = "startActivity -> ${e.javaClass.simpleName}: ${e.message}"
            )
        }
    }

    fun listApps(): ActionResult {
        val apps = AppCatalog.installed(ctx)
        if (apps.isEmpty()) {
            return ActionResult.failed("Je ne vois aucune application lançable. La visibilité des paquets est peut-être bloquée.")
        }
        val names = apps.map { it.label }
        prefs.edit().putString("last_app_list", names.joinToString("\n")).apply()
        val sample = names.take(8).joinToString(", ")
        return ActionResult.done(
            spoken = "${apps.size} applications sont installées. Par exemple : $sample.",
            technical = "PackageManager.queryIntentActivities(MAIN/LAUNCHER) -> ${apps.size}",
            verified = true
        )
    }

    /**
     * « Quelles applications sont ouvertes ? »
     *
     * Android n'expose plus la liste des processus des autres applications.
     * On lit donc l'historique d'usage (avec l'autorisation « Accès à l'usage »)
     * et on parle d'« applications récemment utilisées » — c'est la vérité.
     */
    fun recentApps(): ActionResult {
        if (!hasUsageAccess()) {
            return ActionResult(
                ok = false,
                spoken = "Pour savoir quelles applications vous avez utilisées récemment, " +
                        "j'ai besoin de l'autorisation « Accès à l'usage ». Je peux vous l'ouvrir.",
                technical = "AppOps OPSTR_GET_USAGE_STATS -> refusé",
                needsUserAction = true,
                permissionLabel = "Accès à l'usage"
            )
        }
        val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as android.app.usage.UsageStatsManager
        val since = System.currentTimeMillis() - 3 * 60 * 60 * 1000L
        val events = try {
            usm.queryEvents(since, System.currentTimeMillis())
        } catch (_: Exception) {
            null
        }
        if (events == null) {
            return ActionResult.failed("L'historique d'usage est indisponible sur ce téléphone.")
        }
        val launched = AppCatalog.installed(ctx).associateBy { it.packageName }
        val last = LinkedHashMap<String, Long>()
        val e = android.app.usage.UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            val isForeground = e.eventType == android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED ||
                    e.eventType == android.app.usage.UsageEvents.Event.MOVE_TO_FOREGROUND
            if (isForeground && launched.containsKey(e.packageName)) {
                last[e.packageName] = e.timeStamp
            }
        }
        val ordered = last.entries.sortedByDescending { it.value }.take(6)
        if (ordered.isEmpty()) {
            return ActionResult.done("Aucune application n'a été ouverte récemment.", "0 événement sur 3 h", true)
        }
        val names = ordered.mapNotNull { launched[it.key]?.label }
        prefs.edit().putString("last_open_apps", names.joinToString("\n")).apply()
        return ActionResult.done(
            spoken = "Récemment, vous avez utilisé : ${names.joinToString(", ")}.",
            technical = "UsageStats 3 h -> ${ordered.size} paquets",
            verified = true
        )
    }

    fun hasUsageAccess(): Boolean {
        return try {
            val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = if (Build.VERSION.SDK_INT >= 29) {
                ops.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName
                )
            } else {
                @Suppress("DEPRECATION")
                ops.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        } catch (_: Exception) {
            false
        }
    }

    // ------------------------------------------------------------------
    // Navigation système
    // ------------------------------------------------------------------

    /** Retour à l'écran d'accueil. */
    fun goHome(): ActionResult {
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            startSafe(intent)
            ActionResult.done(
                spoken = "Retour à l'écran d'accueil.",
                technical = "startActivity(ACTION_MAIN/CATEGORY_HOME)",
                verified = true
            )
        } catch (e: Exception) {
            ActionResult.failed("Je n'ai pas pu revenir à l'accueil.", "startActivity -> ${e.message}")
        }
    }

    /**
     * « Ferme cette fenêtre ».
     * YANIS ne peut pas fermer la fenêtre d'une AUTRE application (Android
     * l'interdit sans accessibilité). Il ferme les siennes, et explique.
     */
    fun closeWindow(closesOwnUi: Boolean): ActionResult {
        return ActionResult.done(
            spoken = if (closesOwnUi) "Je ferme mes panneaux."
            else "Je ne peux fermer que mes propres fenêtres. " +
                    "Pour les autres applications, Android l'interdit à une application ordinaire.",
            technical = "finish() limité à l'activité YANIS",
            verified = closesOwnUi
        )
    }

    /** Applications récentes : pas d'API publique. */
    fun showRecents(): ActionResult = ActionResult.failed(
        spoken = "Android n'autorise pas une application à ouvrir le sélecteur " +
                "d'applications récentes. Utilisez le geste du bas de l'écran.",
        technical = "Aucune API publique RECENTS"
    )

    // ------------------------------------------------------------------
    // Réglages système
    // ------------------------------------------------------------------

    enum class SettingsSection(val label: String, val intent: Intent) {
        WIFI("Wi-Fi", Intent(Settings.ACTION_WIFI_SETTINGS)),
        BLUETOOTH("Bluetooth", Intent(Settings.ACTION_BLUETOOTH_SETTINGS)),
        DND("Ne pas déranger", Intent("android.settings.ZEN_MODE_SETTINGS")),
        DISPLAY("Affichage", Intent(Settings.ACTION_DISPLAY_SETTINGS)),
        SOUND("Son", Intent(Settings.ACTION_SOUND_SETTINGS)),
        BATTERY("Batterie", Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)),
        APPS("Applications", Intent(Settings.ACTION_APPLICATION_SETTINGS)),
        NOTIFICATIONS("Notifications", Intent("android.settings.NOTIFICATION_SETTINGS")),
        LOCATION("Localisation", Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)),
        HOME("Écran d'accueil", Intent(Settings.ACTION_HOME_SETTINGS))
    }

    /** Ouvre le panneau Android officiel correspondant. */
    fun openSettings(sectionName: String): ActionResult {
        val key = AppCatalog.normalize(sectionName)
        val section = when {
            key.contains("wifi") || key.contains("wi fi") || key.contains("internet") ->
                SettingsSection.WIFI
            key.contains("bluetooth") -> SettingsSection.BLUETOOTH
            key.contains("déranger") || key.contains("deranger") || key.contains("zen") ->
                SettingsSection.DND
            key.contains("affichage") || key.contains("ecran") || key.contains("écran") ->
                SettingsSection.DISPLAY
            key.contains("son") || key.contains("volume") -> SettingsSection.SOUND
            key.contains("batterie") -> SettingsSection.BATTERY
            key.contains("notification") -> SettingsSection.NOTIFICATIONS
            key.contains("localisation") || key.contains("gps") -> SettingsSection.LOCATION
            key.contains("accueil") || key.contains("lanceur") -> SettingsSection.HOME
            else -> SettingsSection.APPS
        }
        return try {
            startSafe(section.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            ActionResult.done(
                spoken = "J'ouvre les réglages ${section.label}.",
                technical = "startActivity(${section.intent.action})",
                verified = true
            )
        } catch (e: Exception) {
            ActionResult.failed("Les réglages ${section.label} ne sont pas disponibles.", "${e.message}")
        }
    }

    /**
     * Wi-Fi : Android interdit à une application ordinaire d'activer/désactiver
     * le Wi-Fi depuis Android 10. On ouvre le panneau officiel.
     */
    fun wifiPanel(): ActionResult {
        val panel = if (Build.VERSION.SDK_INT >= 29) {
            Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
        } else null
        if (panel != null && panel.resolveActivity(ctx.packageManager) != null) {
            return try {
                startSafe(panel.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                ActionResult.done(
                    spoken = "Voici le panneau Wi-Fi. Android ne me laisse pas basculer le Wi-Fi moi-même, " +
                            "mais vous pouvez le faire ici en un geste.",
                    technical = "Settings.Panel.ACTION_INTERNET_CONNECTIVITY",
                    verified = true
                )
            } catch (_: Exception) {
                ActionResult.failed("Panneau Wi-Fi indisponible.")
            }
        }
        return openSettings("wifi")
    }

    /** Bluetooth : lecture d'état possible, bascule interdite. */
    fun bluetoothState(): Boolean? = try {
        val bm = ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        bm?.adapter?.isEnabled
    } catch (_: SecurityException) {
        null
    } catch (_: Exception) {
        null
    }

    fun bluetoothPanel(enable: Boolean?): ActionResult {
        val state = bluetoothState()
        val suffix = when {
            state == null -> ""
            enable == true && state -> " Le Bluetooth est déjà activé."
            enable == false && !state -> " Le Bluetooth est déjà désactivé."
            else -> " Android ne m'autorise pas à le basculer : utilisez l'interrupteur du panneau."
        }
        return try {
            startSafe(
                Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            ActionResult.done(
                spoken = "J'ouvre les réglages Bluetooth.$suffix",
                technical = "ACTION_BLUETOOTH_SETTINGS, état=$state",
                verified = true
            )
        } catch (_: Exception) {
            ActionResult.failed("Réglages Bluetooth indisponibles.")
        }
    }

    /** Luminosité : 0..100 (pourcentage). */
    fun currentBrightness(): Int? = try {
        val v = Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        (v * 100f / 255f).roundToInt().coerceIn(0, 100)
    } catch (_: Exception) {
        null
    }

    /**
     * Applique la luminosité.
     *  - Toujours : luminosité de la fenêtre YANIS (effet immédiat, réversible).
     *  - Si l'autorisation « Modifier les paramètres système » est accordée :
     *    luminosité réelle de tout le téléphone, persistée.
     */
    fun setBrightness(percent: Int): ActionResult {
        val target = percent.coerceIn(1, 100)
        // v54 : on note la valeur d'avant pour pouvoir l'annuler.
        LastChange.remember("luminosite", (currentBrightness() ?: target).toString())
        var windowApplied = false
        try {
            val act = activity
            if (act != null) {
                val lp: WindowManager.LayoutParams = act.window.attributes
                lp.screenBrightness = target / 100f
                act.window.attributes = lp
                windowApplied = true
            }
        } catch (_: Exception) {
        }

        if (Settings.System.canWrite(ctx)) {
            return try {
                Settings.System.putInt(
                    ctx.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS,
                    (target * 255f / 100f).roundToInt().coerceIn(1, 255)
                )
                val readBack = currentBrightness()
                val exact = readBack != null && kotlin.math.abs(readBack - target) <= 3
                ActionResult.done(
                    spoken = "Luminosité réglée à $target pour cent.",
                    technical = "Settings.System.SCREEN_BRIGHTNESS=$target, relecture=$readBack",
                    verified = exact
                )
            } catch (e: Exception) {
                ActionResult.done(
                    spoken = "Luminosité à $target pour cent appliquée à mon interface uniquement.",
                    technical = "putInt -> ${e.message}, fenêtre=$windowApplied"
                )
            }
        }

        return ActionResult(
            ok = true,
            spoken = "Luminosité baissée à $target pour cent, sur mon interface. " +
                    "Pour régler tout le téléphone, il me faut l'autorisation " +
                    "« Modifier les paramètres système ».",
            technical = "sans WRITE_SETTINGS : window.screenBrightness=${target / 100f}",
            verified = windowApplied,
            needsUserAction = true,
            permissionLabel = "Modifier les paramètres système"
        )
    }

    // ------------------------------------------------------------------
    // Volume
    // ------------------------------------------------------------------

    fun audioManager(): AudioManager = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    fun volumePercent(): Int {
        val am = audioManager()
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return (am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f / max).roundToInt()
    }

    fun adjustVolume(delta: Int): ActionResult {
        val am = audioManager()
        val direction = if (delta >= 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        val steps = kotlin.math.max(1, kotlin.math.abs(delta))
        repeat(steps) {
            am.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                direction,
                AudioManager.FLAG_SHOW_UI
            )
        }
        val now = volumePercent()
        return ActionResult.done(
            spoken = if (direction == AudioManager.ADJUST_RAISE)
                "Volume augmenté. Il est à $now pour cent."
            else "Volume baissé. Il est à $now pour cent.",
            technical = "adjustStreamVolume(MUSIC) x$steps -> $now%",
            verified = true
        )
    }

    fun setVolume(percent: Int): ActionResult {
        LastChange.remember("volume", volumePercent().toString())
        val am = audioManager()
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val target = (percent.coerceIn(0, 100) * max / 100f).roundToInt()
        return try {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
            val now = volumePercent()
            ActionResult.done(
                spoken = "Volume réglé à $now pour cent.",
                technical = "setStreamVolume($target/$max) -> $now%",
                verified = kotlin.math.abs(now - percent) <= 4
            )
        } catch (e: SecurityException) {
            ActionResult.failed(
                "Android a refusé de changer le volume. Le mode Ne pas déranger est peut-être actif.",
                "${e.message}"
            )
        }
    }

    fun mute(): ActionResult {
        val am = audioManager()
        return try {
            am.adjustStreamVolume(
                AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI
            )
            ActionResult.done("Son coupé.", "ADJUST_MUTE sur STREAM_MUSIC", true)
        } catch (e: Exception) {
            ActionResult.failed("Je n'ai pas pu couper le son.", "${e.message}")
        }
    }

    // ------------------------------------------------------------------
    // Ne pas déranger
    // ------------------------------------------------------------------

    fun dndEnabled(): Boolean = try {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
    } catch (_: Exception) {
        false
    }

    fun hasDndAccess(): Boolean = try {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.isNotificationPolicyAccessGranted
    } catch (_: Exception) {
        false
    }

    fun setDnd(enabled: Boolean): ActionResult {
        LastChange.remember("dnd", if (dndEnabled()) "true" else "false")
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.isNotificationPolicyAccessGranted) {
            return ActionResult(
                ok = false,
                spoken = "Pour activer le mode Ne pas déranger, Android exige une autorisation " +
                        "spéciale. Je vous l'ouvre : activez « Accès aux notifications » pour YANIS.",
                technical = "isNotificationPolicyAccessGranted=false",
                needsUserAction = true,
                permissionLabel = "Accès au mode Ne pas déranger"
            )
        }
        return try {
            nm.setInterruptionFilter(
                if (enabled) NotificationManager.INTERRUPTION_FILTER_PRIORITY
                else NotificationManager.INTERRUPTION_FILTER_ALL
            )
            val readBack = dndEnabled()
            ActionResult.done(
                spoken = if (enabled) "Mode Ne pas déranger activé." else "Mode Ne pas déranger désactivé.",
                technical = "setInterruptionFilter -> ${nm.currentInterruptionFilter}",
                verified = readBack == enabled
            )
        } catch (e: SecurityException) {
            ActionResult.failed("Android a refusé le changement du mode Ne pas déranger.", "${e.message}")
        }
    }

    // ------------------------------------------------------------------
    // Verrouillage / écran
    // ------------------------------------------------------------------

    fun isDeviceAdmin(): Boolean = try {
        val dpm = ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        dpm.isAdminActive(adminComponent())
    } catch (_: Exception) {
        false
    }

    fun adminComponent(): ComponentName = ComponentName(ctx, YanisDeviceAdmin::class.java)

    fun requestDeviceAdmin() {
        try {
            val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent())
                .putExtra(
                    DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                    "YANIS a besoin de cette autorisation uniquement pour verrouiller " +
                            "l'écran quand vous le lui demandez à la voix."
                )
            startSafe(intent)
        } catch (_: Exception) {
        }
    }

    /** Verrouille réellement l'appareil (et éteint l'écran). */
    fun lockDevice(): ActionResult {
        if (!isDeviceAdmin()) {
            return ActionResult(
                ok = false,
                spoken = "Pour verrouiller l'écran, Android exige que YANIS soit administrateur " +
                        "de l'appareil. Je peux ouvrir la demande — vous pourrez l'annuler à tout moment.",
                technical = "isAdminActive=false",
                needsUserAction = true,
                permissionLabel = "Administrateur de l'appareil"
            )
        }
        return try {
            val dpm = ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            dpm.lockNow()
            ActionResult.done(
                spoken = "Téléphone verrouillé.",
                technical = "DevicePolicyManager.lockNow()",
                verified = true
            )
        } catch (e: Exception) {
            ActionResult.failed("Le verrouillage a échoué.", "${e.message}")
        }
    }

    // ------------------------------------------------------------------
    // Torche
    // ------------------------------------------------------------------

    fun torchAvailable(): Boolean = try {
        val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        cm.cameraIdList.any { id ->
            cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
    } catch (_: Exception) {
        false
    }

    fun setTorch(on: Boolean): ActionResult {
        return try {
            val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = cm.cameraIdList.firstOrNull { cameraId ->
                cm.getCameraCharacteristics(cameraId).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return ActionResult.failed("Ce téléphone n'a pas de lampe utilisable.")
            cm.setTorchMode(id, on)
            prefs.edit().putBoolean("torch", on).apply()
            ActionResult.done(
                if (on) "Lampe allumée." else "Lampe éteinte.",
                "setTorchMode($id, $on)",
                true
            )
        } catch (e: Exception) {
            ActionResult.failed(
                "Je ne peux pas contrôler la lampe : appareil photo occupé ou autorisation refusée.",
                "${e.javaClass.simpleName}: ${e.message}"
            )
        }
    }

    // ------------------------------------------------------------------
    // Média
    // ------------------------------------------------------------------

    fun media(action: String): ActionResult {
        val am = audioManager()
        val key = when (action.lowercase()) {
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "lecture", "pause_lecture" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            "next", "suivant" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous", "precedent", "précédent" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop", "arreter", "arrêter" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> return ActionResult.failed("Commande média inconnue : $action")
        }
        return try {
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
            ActionResult.done(
                when (key) {
                    KeyEvent.KEYCODE_MEDIA_NEXT -> "Piste suivante."
                    KeyEvent.KEYCODE_MEDIA_PREVIOUS -> "Piste précédente."
                    KeyEvent.KEYCODE_MEDIA_STOP -> "J'ai envoyé la commande d'arrêt au lecteur."
                    KeyEvent.KEYCODE_MEDIA_PAUSE -> "J'ai envoyé la commande de pause au lecteur."
                    KeyEvent.KEYCODE_MEDIA_PLAY -> "J'ai envoyé la commande de lecture au lecteur."
                    else -> "J'ai envoyé la commande au lecteur."
                },
                "dispatchMediaKeyEvent($key) ; état du lecteur non vérifié",
                false
            )
        } catch (e: Exception) {
            ActionResult.failed("Le lecteur n'a pas répondu.", "${e.message}")
        }
    }

    // ------------------------------------------------------------------
    // Réveil / minuteur
    // ------------------------------------------------------------------

    fun setAlarm(hour: Int, minute: Int): ActionResult {
        val h = hour.coerceIn(0, 23)
        val m = minute.coerceIn(0, 59)
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, h)
            .putExtra(AlarmClock.EXTRA_MINUTES, m)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .putExtra(AlarmClock.EXTRA_MESSAGE, "Réveil YANIS")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (intent.resolveActivity(ctx.packageManager) == null) {
            return ActionResult.failed("Aucune application horloge ne peut créer de réveil sur ce téléphone.")
        }
        return try {
            startSafe(intent)
            ActionResult.done(
                spoken = "Réveil programmé à ${"%02d".format(h)} heures ${"%02d".format(m)}.",
                technical = "AlarmClock.ACTION_SET_ALARM $h:$m",
                verified = true
            )
        } catch (e: Exception) {
            ActionResult.failed("Je n'ai pas pu programmer le réveil.", "${e.message}")
        }
    }

    // ------------------------------------------------------------------
    // Web
    // ------------------------------------------------------------------

    fun openUrl(rawUrl: String): ActionResult {
        var url = rawUrl.trim()
        if (!url.startsWith("http://") && !url.startsWith("https://")) url = "https://$url"
        return try {
            startSafe(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            ActionResult.done("J'ouvre la page.", "ACTION_VIEW $url", true)
        } catch (e: Exception) {
            ActionResult.failed("Aucun navigateur n'a accepté cette adresse.", "${e.message}")
        }
    }

    fun webSearch(query: String): ActionResult {
        val encoded = Uri.encode(query)
        return try {
            startSafe(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            ActionResult.done("Je lance la recherche.", "ACTION_VIEW google search", true)
        } catch (e: Exception) {
            ActionResult.failed("Je n'ai pas pu ouvrir la recherche.", "${e.message}")
        }
    }

    // ------------------------------------------------------------------
    // État de l'appareil
    // ------------------------------------------------------------------

    fun batteryPercent(): Int = try {
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    } catch (_: Exception) {
        -1
    }

    fun isCharging(): Boolean = try {
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        bm.isCharging
    } catch (_: Exception) {
        false
    }

    fun deviceStatus(): ActionResult {
        val battery = batteryPercent()
        val charging = isCharging()
        val volume = volumePercent()
        val dnd = dndEnabled()
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val minute = Calendar.getInstance().get(Calendar.MINUTE)
        val brightness = currentBrightness()
        val parts = ArrayList<String>()
        parts.add("${"%02d".format(hour)} heures ${"%02d".format(minute)}")
        if (battery >= 0) parts.add("batterie à $battery pour cent" + if (charging) " en charge" else "")
        parts.add("volume à $volume pour cent")
        if (dnd) parts.add("mode Ne pas déranger actif")
        if (brightness != null) parts.add("luminosité à $brightness pour cent")
        return ActionResult.done(
            spoken = parts.joinToString(", ") + ".",
            technical = "battery=$battery charging=$charging volume=$volume dnd=$dnd brightness=$brightness",
            verified = true
        )
    }

    // ------------------------------------------------------------------
    // Autorisations — toujours par la procédure officielle Android
    // ------------------------------------------------------------------

    fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED

    fun requestWriteSettings() {
        try {
            startSafe(
                Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
            try {
                startSafe(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS))
            } catch (_: Exception) {
            }
        }
    }

    fun requestDndAccess() {
        try {
            startSafe(
                Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
        }
    }

    fun requestUsageAccess() {
        try {
            startSafe(
                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
        }
    }

    /**
     * « Affichage par-dessus les autres applications ».
     * Utilité précise ici : Android n'autorise une application à revenir au
     * premier plan que si elle détient cette autorisation (ou si elle est le
     * lanceur). C'est ce qui permet à « Yanis » d'ouvrir l'assistant alors
     * qu'une autre application est affichée. Aucune fenêtre flottante n'est
     * dessinée pour autant.
     */
    fun canDrawOverlays(): Boolean = try {
        Settings.canDrawOverlays(ctx)
    } catch (_: Exception) {
        false
    }

    fun requestOverlayPermission() {
        try {
            startSafe(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${ctx.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
        }
    }

    fun hasNotificationPermission(): Boolean =
        if (Build.VERSION.SDK_INT < 33) true
        else ContextCompat.checkSelfPermission(ctx, "android.permission.POST_NOTIFICATIONS") ==
                PackageManager.PERMISSION_GRANTED

    fun requestNotificationAccess() {
        try {
            startSafe(
                Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
            try {
                startSafe(
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {
            }
        }
    }

    /** Résumé lisible des autorisations, pour l'écran de réglages. */
    // ==================================================================
    // v55 — RÉVEIL PARLÉ, MODE CONDUITE, SAUVEGARDE DES RÉGLAGES
    // ==================================================================

    /**
     * Réveil PARLÉ : à l'heure dite, notification sonore + phrase prononcée
     * (heure, météo, batterie). Remplace la sonnerie brutale, sans toucher à
     * l'application Horloge de Samsung.
     */
    fun spokenAlarm(hour: Int, minute: Int): ActionResult {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        val delay = cal.timeInMillis - System.currentTimeMillis()
        if (delay <= 0) return ActionResult.failed("Heure déjà passée, je n'ai rien programmé.", "delay=$delay")
        val text = "Bonjour Yanis. Il est %02d heures %02d.".format(hour, minute) +
                " Pense à boire un verre d'eau."
        val ok = ReminderStore.schedule(ctx, delay, text, speak = true)
        if (!ok) return ActionResult.failed("Je n'ai pas pu programmer le réveil.", "AlarmManager a échoué")
        return ActionResult.done(
            "Réveil parlé programmé à ${"%02d:%02d".format(hour, minute)}. " +
                    "Je vous parlerai à ce moment-là, au lieu de sonner." +
                    exactAlarmHint(),
            "réveil parlé dans ${delay / 60000} min (exact=${hasExactAlarmAccess()})",
            verified = true
        )
    }

    /**
     * Exporte les réglages (SANS les clés d'API) pour pouvoir les restaurer ou
     * les relire. Le texte est proposé au partage Android : l'utilisateur
     * choisit où l'enregistrer. Aucune permission de stockage.
     */
    fun exportSettings(): ActionResult {
        val settings = com.yanis.arc.ai.AiConfigStore.load(ctx)
        val json = org.json.JSONObject()
            .put("app", "YANIS")
            .put("version", 1)
            .put("exported_at", System.currentTimeMillis())
            .put("mode", settings.mode.name)
            .put("provider", settings.primaryProvider)
            .put("model", settings.model)
            .put("synthesis_model", settings.synthesisModel)
            .put("max_tokens", settings.maxTokens)
            .put("temperature", settings.temperature)
            .put("has_openrouter_key", settings.hasOpenRouterKey)
            .put("has_groq_key", settings.hasGroqKey)
            .put("notif_filter", notificationFilterSummary())
            .put("routines", org.json.JSONArray().also { arr ->
                RoutineStore.all(ctx).forEach { r ->
                    arr.put(org.json.JSONObject().put("trigger", r.trigger)
                        .put("scenario", r.scenarioId)
                        .put("hour", r.hour).put("minute", r.minute))
                }
            })
            .put("notes", org.json.JSONArray().also { arr ->
                NotesStore.all(ctx).forEach { arr.put(it.text) }
            })

        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Sauvegarde des réglages YANIS")
            putExtra(Intent.EXTRA_TEXT, json.toString(2))
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            startSafe(Intent.createChooser(intent, "Enregistrer la sauvegarde YANIS")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            ActionResult.done(
                "Sauvegarde prête : choisissez où l'enregistrer. Les clés d'API ne sont " +
                        "jamais incluses, seulement leur présence.",
                "ACTION_SEND ${json.toString().length} caractères",
                verified = true
            )
        }.getOrElse {
            ActionResult.failed("Je n'ai pas pu ouvrir le partage.", "${it.javaClass.simpleName}")
        }
    }

    /** Mode conduite : grands repères, volume haut, écran allumé. */
    fun drivingMode(on: Boolean): ActionResult {
        if (!on) {
            return ActionResult.done("Mode conduite arrêté.", "off", verified = true)
        }
        val volume = setVolume(80)
        val brightness = setBrightness(100)
        val dnd = setDnd(false)
        val ok = volume.ok || brightness.ok || dnd.ok
        return ActionResult(
            ok = ok,
            spoken = "Mode conduite : volume à 80, luminosité au maximum, notifications " +
                    "autorisées. Les commandes vocales restent prioritaires.",
            technical = "volume=${volume.ok} brightness=${brightness.ok} dnd=${dnd.ok}",
            verified = ok
        )
    }

    // ==================================================================
    // v54 — JOURNAL, ANNULATION, NOTES, RAPPELS
    // ==================================================================

    /** Relit le journal réel de la journée. */
    fun journalToday(): ActionResult {
        val today = ActivityLog.today(ctx)
        if (today.isEmpty()) {
            return ActionResult.done("Je n'ai rien exécuté depuis ce matin.", "0 entrée", verified = true)
        }
        val ok = today.count { it.ok }
        val ko = today.size - ok
        return ActionResult.done(
            ActivityLog.summary(ctx),
            "${today.size} entrées, $ok ok, $ko échecs",
            verified = true
        )
    }

    fun clearJournal(): ActionResult {
        ActivityLog.clear(ctx)
        return ActionResult.done("Journal effacé.", "clear", verified = ActivityLog.all(ctx).isEmpty())
    }

    /**
     * Annule la dernière modification réglable (luminosité, volume, Ne pas
     * déranger). On ne prétend pas annuler tout : seules ces trois-là sont
     * réversibles sans effet de bord.
     */
    fun undoLast(): ActionResult {
        val (tool, value) = LastChange.last(ctx)
            ?: return ActionResult.failed(
                "Je n'ai rien à annuler : aucune modification récente de luminosité, " +
                        "de volume ou de Ne pas déranger.",
                "aucune modification mémorisée"
            )
        LastChange.clear(ctx)
        // Pendant l'annulation, on ne réenregistre pas l'état courant.
        LastChange.suppress = true
        try {
            return undoApply(tool, value)
        } finally {
            LastChange.suppress = false
        }
    }

    private fun undoApply(tool: String, value: String): ActionResult {
        return when (tool) {
            "luminosite" -> {
                val previous = value.toIntOrNull() ?: return ActionResult.failed(
                    "Je n'ai pas pu relire l'ancienne luminosité.", "valeur illisible"
                )
                val result = setBrightness(previous)
                ActionResult(
                    ok = result.ok,
                    spoken = if (result.ok) "Luminosité remise à $previous pour cent."
                    else "Je n'ai pas pu rétablir la luminosité.",
                    technical = "undo luminosite=$previous · ${result.technical}",
                    verified = result.verified
                )
            }
            "volume" -> {
                val previous = value.toIntOrNull() ?: return ActionResult.failed(
                    "Je n'ai pas pu relire l'ancien volume.", "valeur illisible"
                )
                val result = setVolume(previous)
                ActionResult(
                    ok = result.ok,
                    spoken = if (result.ok) "Volume remis à $previous pour cent."
                    else "Je n'ai pas pu rétablir le volume.",
                    technical = "undo volume=$previous · ${result.technical}",
                    verified = result.verified
                )
            }
            "dnd" -> {
                val previous = value == "true"
                val result = setDnd(previous)
                ActionResult(
                    ok = result.ok,
                    spoken = if (result.ok) {
                        if (previous) "Ne pas déranger réactivé." else "Ne pas déranger désactivé."
                    } else "Je n'ai pas pu rétablir Ne pas déranger.",
                    technical = "undo dnd=$previous · ${result.technical}",
                    verified = result.verified
                )
            }
            else -> ActionResult.failed("Je ne sais pas annuler cette action.", "outil inconnu : $tool")
        }
    }

    fun addNote(text: String): ActionResult {
        if (text.isBlank()) return ActionResult.failed("La note est vide.", "texte vide")
        val ok = NotesStore.add(ctx, text)
        return if (ok) ActionResult.done("Note enregistrée.", "NotesStore.add", verified = true)
        else ActionResult.failed("Je n'ai pas réussi à enregistrer la note.", "écriture refusée")
    }

    fun listNotes(): ActionResult {
        val notes = NotesStore.all(ctx)
        if (notes.isEmpty()) return ActionResult.done("Aucune note enregistrée.", "0 note", verified = true)
        return ActionResult.done(
            notes.takeLast(3).joinToString(". ") { it.text } + ".",
            "${notes.size} note(s)",
            verified = true
        )
    }

    fun clearNotes(): ActionResult {
        NotesStore.clear(ctx)
        return ActionResult.done("Notes effacées.", "clear", verified = NotesStore.all(ctx).isEmpty())
    }

    /** Rappel : texte libre + délai. Devient une notification sonore. */
    fun remindIn(minutes: Int, text: String): ActionResult {
        if (minutes <= 0 || minutes > 7 * 24 * 60) {
            return ActionResult.failed(
                "Je peux rappeler de 1 minute à 7 jours.",
                "durée hors bornes : $minutes"
            )
        }
        val body = text.ifBlank { "Rappel" }
        val ok = ReminderStore.schedule(ctx, minutes * 60_000L, body)
        if (!ok) return ActionResult.failed("Je n'ai pas pu poser le rappel.", "AlarmManager a échoué")
        return ActionResult.done(
            "Je vous rappelle dans $minutes minute${if (minutes > 1) "s" else ""} : $body." +
                    exactAlarmHint(),
            "rappel dans ${minutes}min (exact=${hasExactAlarmAccess()})",
            verified = true
        )
    }

    fun listReminders(): ActionResult {
        val pending = ReminderStore.pendingItems(ctx)
        val note = " Les rappels de l'appli Rappels du téléphone, je ne peux pas les lire : je peux ouvrir l'appli."
        if (pending.isEmpty()) {
            return ActionResult.done("Aucun rappel posé par YANIS.$note", "0 rappel", verified = true)
        }
        val today = java.time.LocalDate.now()
        val hour = SimpleDateFormat("HH:mm", Locale.FRANCE)
        val dayName = java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRANCE)
        val spoken = pending.take(8).joinToString(". ") { item ->
            val day = java.time.Instant.ofEpochMilli(item.at).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
            val label = when (day) {
                today -> "aujourd'hui"
                today.plusDays(1) -> "demain"
                else -> day.format(dayName)
            }
            val prefix = if (item.speak) "Réveil parlé" else item.text
            "$prefix $label à ${hour.format(Date(item.at))}"
        } + "." + note
        return ActionResult.done(spoken, "${pending.size} rappel(s)", verified = true)
    }

    fun cancelReminders(query: String = ""): ActionResult {
        val removed = ReminderStore.cancelMatching(ctx, query)
        if (removed <= 0) {
            val msg = if (query.isBlank()) "Aucun rappel en attente à annuler."
            else "Je ne trouve pas de rappel correspondant à « $query »."
            return ActionResult.failed(msg, "0 rappel supprimé")
        }
        val spoken = if (removed == 1) "Rappel annulé." else "$removed rappels annulés."
        return ActionResult.done(spoken, "removed=$removed", verified = true)
    }

    // ==================================================================
    // v53 — ROUTINES AUTOMATIQUES
    // ==================================================================

    fun addRoutine(trigger: String, scenarioId: String, hour: Int = 22, minute: Int = 0): ActionResult {
        val t = trigger.lowercase().trim()
        if (t !in listOf("charger", "nuit", "casque", "heure")) {
            return ActionResult.failed(
                "Je sais déclencher sur : chargeur, nuit (chargeur après 21 h), casque, ou une heure fixe.",
                "déclencheur inconnu : $trigger"
            )
        }
        val scenario = com.yanis.arc.brain.ScenarioEngine.get(scenarioId)
            ?: return ActionResult.failed(
                "Ce scénario n'existe pas. Je connais : concentration, travail, sommeil, " +
                        "détente, soirée.",
                "scénario inconnu : $scenarioId"
            )
        val routine = Routine(
            id = "r" + System.currentTimeMillis().toString().takeLast(9),
            trigger = t,
            scenarioId = scenario.id,
            hour = hour.coerceIn(0, 23),
            minute = minute.coerceIn(0, 59)
        )
        RoutineStore.add(ctx, routine)
        val saved = RoutineStore.all(ctx).any { it.id == routine.id }
        if (!saved) {
            return ActionResult.failed("Je n'ai pas réussi à enregistrer cette routine.", "écriture refusée")
        }
        return ActionResult.done(
            "Routine enregistrée : ${routine.describe()}. Elle se déclenchera sans que " +
                    "je vous demande confirmation, puisque vous venez de la créer.",
            "routine=${routine.id}",
            verified = true
        )
    }

    fun listRoutines(): ActionResult {
        val list = RoutineStore.all(ctx)
        if (list.isEmpty()) {
            return ActionResult.done(
                "Aucune routine pour l'instant. Dites par exemple : « quand je branche le " +
                        "chargeur, mode concentration ».",
                "0 routine", verified = true
            )
        }
        val spoken = list.joinToString(". ") { it.describe() } + "."
        return ActionResult.done(spoken, "${list.size} routine(s)", verified = true)
    }

    fun removeRoutine(query: String): ActionResult {
        if (!RoutineStore.remove(ctx, query)) {
            return ActionResult.failed(
                "Je ne trouve pas de routine « $query ».",
                "aucune correspondance"
            )
        }
        return ActionResult.done("Routine supprimée.", "remove($query)", verified = true)
    }

    fun clearRoutines(): ActionResult {
        val count = RoutineStore.all(ctx).size
        RoutineStore.clear(ctx)
        return ActionResult.done(
            if (count == 0) "Il n'y avait aucune routine." else "$count routine(s) supprimée(s).",
            "clear", verified = RoutineStore.all(ctx).isEmpty()
        )
    }

    fun routinesStatus(): ActionResult {
        val list = RoutineStore.all(ctx)
        val pending = RoutineStore.pendingCount(ctx)
        val last = RoutineStore.lastRun(ctx)
        val spoken = buildString {
            append("${list.size} routine${if (list.size > 1) "s" else ""} active")
            append(if (list.size > 1) "s." else ".")
            if (pending > 0) append(" $pending en attente d'ouverture de YANIS.")
            if (last > 0) {
                append(" Dernière exécution : ")
                append(SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date(last)))
                append(".")
            }
        }
        return ActionResult.done(spoken, "routines=${list.size}, pending=$pending", verified = true)
    }

    // ==================================================================
    // v52 — PANNEAU COMMS : LIRE, RÉPONDRE, EFFACER, FILTRER
    // ==================================================================

    /** Lit les notifications réelles (filtrées selon les préférences). */
    fun readNotifications(limit: Int = 4, onlyApp: String? = null): ActionResult {
        if (!NotificationAccess.isGranted(ctx)) {
            return ActionResult.rejected(
                "Je ne vois pas vos notifications : il manque l'autorisation « Accès aux notifications ».",
                "NotificationListener non accordé"
            )
        }
        var list = YanisNotificationService.Repo.visible(ctx)
        if (onlyApp != null && onlyApp.isNotBlank()) {
            val needle = onlyApp.lowercase()
            list = list.filter {
                it.pkg.lowercase().contains(needle) || it.appLabel.lowercase().contains(needle)
            }
        }
        if (list.isEmpty()) {
            return ActionResult.done("Aucune notification en attente.", "0 notification", verified = true)
        }
        val spoken = com.yanis.arc.data.NotifUrgency.spoken(
            list.take(12), com.yanis.arc.data.ProactivePrefs.priorityNames(ctx)
        )
        return ActionResult.done(spoken, "${list.size} notifications", verified = true)
    }

    fun clearNotifications(onlyApp: String? = null): ActionResult {
        if (!NotificationAccess.isGranted(ctx)) {
            return ActionResult.rejected(
                "Je n'ai pas l'accès aux notifications, je ne peux rien effacer.",
                "NotificationListener non accordé"
            )
        }
        val done = YanisNotificationService.clearAll(ctx, onlyApp?.takeIf { it.isNotBlank() })
        return when {
            done < 0 -> ActionResult.rejected(
                "Le service de notifications n'est pas actif : ouvrez YANIS une fois, puis redemandez.",
                "instance nulle"
            )
            done == 0 -> ActionResult.done("Il n'y avait rien à effacer.", "0 effacée", verified = true)
            else -> ActionResult.done(
                "$done notification${if (done > 1) "s" else ""} effacée${if (done > 1) "s" else ""}.",
                "cancelNotification x$done",
                verified = true
            )
        }
    }

    /** Répond à une notification par la voix (réponse directe RemoteInput). */
    fun replyNotification(who: String, text: String): ActionResult {
        if (!NotificationAccess.isGranted(ctx)) {
            return ActionResult.rejected(
                "Sans l'accès aux notifications, je ne peux pas répondre à votre place.",
                "NotificationListener non accordé"
            )
        }
        if (who.isBlank() || text.isBlank()) {
            return ActionResult.failed("Il me faut le destinataire et le texte.", "arguments vides")
        }
        val (ok, message) = YanisNotificationService.reply(ctx, who, text)
        return if (ok) ActionResult.done(message, "RemoteInput envoyé", verified = true)
        else ActionResult.rejected(message, "aucune réponse directe disponible")
    }

    /** Restreint la surveillance à une application (ou l'annule si vide). */
    fun setNotificationFilter(app: String?): ActionResult {
        if (app.isNullOrBlank()) {
            NotifPrefs.setAllowedPackages(ctx, emptySet())
            return ActionResult.done("Je surveille de nouveau toutes les applications.", "filtre vidé", true)
        }
        val needle = app.lowercase()
        val matches = YanisNotificationService.Repo.notifications.value
            .map { it.pkg }
            .distinct()
            .filter { pkg ->
                pkg.lowercase().contains(needle) || runCatching {
                    ctx.packageManager.getApplicationLabel(
                        ctx.packageManager.getApplicationInfo(pkg, 0)
                    ).toString().lowercase().contains(needle)
                }.getOrDefault(false)
            }
        if (matches.isEmpty()) {
            return ActionResult.failed(
                "Je ne vois aucune application « $app » dans vos notifications actuelles.",
                "aucun paquet correspondant"
            )
        }
        NotifPrefs.setAllowedPackages(ctx, matches.toSet())
        return ActionResult.done(
            "Je ne surveille plus que ${matches.size} application${if (matches.size > 1) "s" else ""}.",
            "filtre=${matches.joinToString()}",
            verified = true
        )
    }

    fun notificationFilterSummary(): String {
        val allowed = NotifPrefs.allowedPackages(ctx)
        return if (allowed.isEmpty()) "toutes les applications"
        else allowed.joinToString { pkg ->
            runCatching {
                ctx.packageManager.getApplicationLabel(
                    ctx.packageManager.getApplicationInfo(pkg, 0)
                ).toString()
            }.getOrDefault(pkg)
        }
    }

    // ==================================================================
    // v51 — MINUTEUR, ITINÉRAIRE, APPEL, MESSAGE, PHOTO, AGENDA, MUSIQUE
    // ==================================================================

    /** Minuteur réel, avec temps restant et annulation possibles. */
    fun setTimer(minutes: Int, label: String = ""): ActionResult {
        if (minutes <= 0 || minutes > 24 * 60) {
            return ActionResult.failed(
                "Je peux programmer un minuteur de 1 minute à 24 heures.",
                "durée hors bornes : $minutes"
            )
        }
        val ok = TimerStore.schedule(ctx, minutes * 60_000L, label)
        if (!ok) {
            return ActionResult.failed(
                "Je n'ai pas pu poser le minuteur : le service d'alarme refuse.",
                "AlarmManager.setExact a échoué"
            )
        }
        val due = TimerStore.deadline(ctx)
        val spoken = "Minuteur de $minutes minute${if (minutes > 1) "s" else ""} lancé" +
                (if (label.isBlank()) "" else " pour $label") +
                ". Il sonnera à ${TimerStore.clockOf(due)}." +
                exactAlarmHint()
        return ActionResult.done(spoken, "due=$due exact=${hasExactAlarmAccess()}", verified = due > 0L)
    }

    fun cancelTimer(): ActionResult {
        val running = TimerStore.remainingMs(ctx) > 0L
        if (!running) return ActionResult.failed("Aucun minuteur en cours.", "aucun minuteur")
        TimerStore.cancel(ctx)
        val stillThere = TimerStore.remainingMs(ctx) > 0L
        return if (stillThere) {
            ActionResult.failed("Je n'ai pas réussi à annuler le minuteur.", "échéance toujours présente")
        } else {
            ActionResult.done("Minuteur annulé.", "TimerStore.cancel", verified = true)
        }
    }

    fun timerStatus(): ActionResult {
        val left = TimerStore.remainingMs(ctx)
        if (left <= 0L) {
            return ActionResult.done("Aucun minuteur en cours.", "aucun", verified = true)
        }
        return ActionResult.done(
            "Il reste ${TimerStore.humanDuration(left)}.",
            "remaining=${left}ms",
            verified = true
        )
    }

    fun startStopwatch(): ActionResult {
        TimerStore.startStopwatch(ctx)
        return ActionResult.done(
            "Chrono lancé.",
            "stopwatchStart=${System.currentTimeMillis()}",
            verified = TimerStore.stopwatchRunning(ctx)
        )
    }

    fun stopStopwatch(): ActionResult {
        if (!TimerStore.stopwatchRunning(ctx)) {
            return ActionResult.failed("Aucun chrono en cours.", "aucun chrono")
        }
        val elapsed = TimerStore.stopStopwatch(ctx)
        return ActionResult.done(
            "Chrono arrêté : ${TimerStore.humanDuration(elapsed)}.",
            "elapsed=${elapsed}ms",
            verified = true
        )
    }

    fun stopwatchStatus(): ActionResult {
        if (!TimerStore.stopwatchRunning(ctx)) {
            return ActionResult.failed("Aucun chrono en cours.", "aucun chrono")
        }
        return ActionResult.done(
            "Le chrono affiche ${TimerStore.humanDuration(TimerStore.stopwatchElapsedMs(ctx))}.",
            "elapsed",
            verified = true
        )
    }

    /** Ouvre un itinéraire dans l'application de navigation. */
    fun navigateTo(destination: String): ActionResult {
        val dest = destination.trim()
        if (dest.isBlank()) return ActionResult.failed("Je n'ai pas la destination.", "destination vide")
        val encoded = Uri.encode(dest)
        val candidates = listOf(
            // navigation guidée si Google Maps est là
            Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$encoded")),
            // sinon itinéraire générique, pris en charge par tous les plans
            Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$encoded"))
        )
        for (i in candidates) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (i.resolveActivity(ctx.packageManager) != null) {
                return runCatching {
                    ctx.startActivity(i)
                    ActionResult.done("Itinéraire vers $dest.", i.dataString ?: "geo", verified = true)
                }.getOrElse {
                    ActionResult.failed("Je n'ai pas pu ouvrir la navigation.", "${it.javaClass.simpleName}")
                }
            }
        }
        return ActionResult.failed(
            "Aucune application de navigation ne répond sur ce téléphone.",
            "ni google.navigation ni geo"
        )
    }

    /** Compose un numéro : YANIS n'appelle jamais tout seul, il remplit le composeur. */
    fun dial(target: String): ActionResult {
        val t = target.trim()
        if (t.isBlank()) return ActionResult.failed("Je n'ai pas le numéro.", "vide")
        val number = if (t.any { it.isDigit() }) t.replace(Regex("[^0-9+]"), "") else resolveContactNumber(t)
        if (number == null) {
            return ActionResult.rejected(
                if (t.any { it.isDigit() }) {
                    "Je n'ai pas pu composer ce numéro."
                } else {
                    "Je ne peux pas lire vos contacts sans l'autorisation « Contacts ». " +
                            "Accordez-la dans les réglages de YANIS, ou donnez-moi le numéro."
                },
                "Contacts : READ_CONTACTS non accordée"
            )
        }
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            ctx.startActivity(intent)
            ActionResult.done("Composeur ouvert sur $number. Il vous reste à appuyer sur Appeler.",
                "ACTION_DIAL tel:$number", verified = true)
        }.getOrElse {
            ActionResult.failed("Je n'ai pas pu ouvrir le composeur.", "${it.javaClass.simpleName}")
        }
    }

    /** Prépare un SMS, texte compris : jamais envoyé sans ton geste. */
    fun composeSms(target: String, text: String): ActionResult {
        val t = target.trim()
        val body = text.trim()
        if (t.isBlank() || body.isBlank()) {
            return ActionResult.failed("Il me faut un destinataire et un texte.", "arguments vides")
        }
        val number = if (t.any { it.isDigit() }) t.replace(Regex("[^0-9+]"), "") else resolveContactNumber(t)
        if (number == null) {
            return ActionResult.rejected(
                "Je ne peux pas lire vos contacts sans l'autorisation « Contacts ». " +
                        "Donnez-moi le numéro, ou accordez l'autorisation dans les réglages.",
                "READ_CONTACTS non accordée"
            )
        }
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")).apply {
            putExtra("sms_body", body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            ctx.startActivity(intent)
            ActionResult.done("Message prêt pour $number. Vous appuyez sur Envoyer.",
                "ACTION_SENDTO smsto:$number", verified = true)
        }.getOrElse {
            ActionResult.failed("Je n'ai pas pu ouvrir l'application de messages.", "${it.javaClass.simpleName}")
        }
    }

    data class ContactMatch(val name: String, val number: String)

    /** Contacts correspondant au nom (sans doublons de numéro). Vide si l'autorisation manque ou rien trouvé. */
    fun lookupContacts(name: String): List<ContactMatch> {
        if (!hasContactsAccess()) return emptyList()
        return runCatching {
            val found = LinkedHashMap<String, ContactMatch>()
            ctx.contentResolver.query(
                android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI, arrayOf(android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER),
                "${android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?", arrayOf("%$name%"), null
            )?.use { c ->
                while (c.moveToNext() && found.size < 6) {
                    val n = c.getString(1)?.replace(Regex("[^0-9+]"), "").orEmpty()
                    if (n.isNotEmpty()) found.putIfAbsent(n, ContactMatch(c.getString(0).orEmpty(), n))
                }
            }
            found.values.toList()
        }.getOrDefault(emptyList())
    }

    fun hasSmsSendAccess(): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED

    fun hasCallAccess(): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED

    /** Envoi réel. À n'appeler qu'après un « oui » vérifié (voir GeminiConfirmation). */
    @Suppress("DEPRECATION")
    fun sendSmsNow(number: String, text: String): ActionResult {
        val body = text.trim()
        if (number.isBlank() || body.isBlank()) return ActionResult.failed("Il me faut un numéro et un texte.", "arguments vides")
        if (!hasSmsSendAccess()) {
            return ActionResult.rejected(
                "L'autorisation d'envoyer des SMS n'est pas accordée. Activez « SMS (envoi direct) » dans les réglages de YANIS.",
                "SEND_SMS non accordée"
            )
        }
        return runCatching {
            val manager = if (android.os.Build.VERSION.SDK_INT >= 31) ctx.getSystemService(android.telephony.SmsManager::class.java)
            else android.telephony.SmsManager.getDefault()
            val parts = manager.divideMessage(body)
            if (parts.size > 1) manager.sendMultipartTextMessage(number, null, parts, null, null)
            else manager.sendTextMessage(number, null, body, null, null)
            ActionResult.done("SMS confié au réseau pour $number. Je ne peux pas vérifier la réception.", "SmsManager $number", verified = false)
        }.getOrElse { ActionResult.failed("L'envoi du SMS a échoué.", it.javaClass.simpleName) }
    }

    /** Appel réel. À n'appeler qu'après un « oui » vérifié. */
    fun callNow(number: String): ActionResult {
        if (number.isBlank()) return ActionResult.failed("Je n'ai pas le numéro.", "vide")
        if (!hasCallAccess()) {
            return ActionResult.rejected(
                "L'autorisation d'appeler n'est pas accordée. Activez « Téléphone (appel direct) » dans les réglages de YANIS.",
                "CALL_PHONE non accordée"
            )
        }
        return runCatching {
            ctx.startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:$number")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            ActionResult.done("Appel lancé vers $number.", "ACTION_CALL tel:$number", verified = false)
        }.getOrElse { ActionResult.failed("Je n'ai pas pu lancer l'appel.", it.javaClass.simpleName) }
    }

    /** Lien profond vers une appli installée ; si elle ne le gère pas, n'importe quelle appli qui ouvre le lien. */
    private fun viewLink(url: String, pkgGuess: String?, label: String, done: String, resolve: Boolean = true): ActionResult {
        // Le paquet réel est celui de l'appli installée portant ce nom ; le paquet supposé ne sert que de repli.
        val pkg = if (resolve && pkgGuess != null) (AppCatalog.find(ctx, label)?.packageName ?: pkgGuess) else pkgGuess
        fun attempt(withPkg: Boolean): Boolean = runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (withPkg && pkg != null) intent.setPackage(pkg)
            ctx.startActivity(intent)
            true
        }.getOrDefault(false)
        return if (attempt(true) || attempt(false)) ActionResult.done(done, url, verified = true)
        else ActionResult.failed("Je n'ai pas pu ouvrir $label.", "ACTION_VIEW refusé : $url")
    }

    /**
     * Ouvre un site, avec la recherche déjà lancée quand le site l'accepte dans son adresse.
     * Pour arena.ai, Gemini web et Grok (pas de lien de recherche), le texte est saisi par le service
     * d'accessibilité s'il est actif ; sinon la page s'ouvre seule. Jamais de connexion ni d'achat.
     */
    fun webSite(site: String, query: String, browser: String): ActionResult {
        val key = AppCatalog.normalize(site).replace(" ", "")
        val q = query.trim()
        val enc = Uri.encode(q)
        val pkg = if (AppCatalog.normalize(browser).contains("brave") || key.contains("brave")) "com.brave.browser" else null
        fun go(url: String, done: String, label: String = site) = viewLink(url, pkg, label, done, resolve = false)
        fun withSearch(base: String, tmpl: String, name: String) =
            if (q.isEmpty()) go(base, "$name est ouvert.", name) else go(tmpl.replace("{q}", enc), "Recherche « $q » ouverte sur $name.", name)
        return when {
            key.contains("brave") -> withSearch("https://search.brave.com/", "https://search.brave.com/search?q={q}", "Brave Search")
            key.contains("google") && !key.contains("gemini") -> withSearch("https://www.google.com/", "https://www.google.com/search?q={q}", "Google")
            key.contains("youtube") -> withSearch("https://www.youtube.com/", "https://www.youtube.com/results?search_query={q}", "YouTube")
            key.contains("wikipedia") -> withSearch("https://fr.wikipedia.org/", "https://fr.wikipedia.org/w/index.php?search={q}", "Wikipédia")
            key.contains("duckduckgo") -> withSearch("https://duckduckgo.com/", "https://duckduckgo.com/?q={q}", "DuckDuckGo")
            key.contains("perplexity") -> withSearch("https://www.perplexity.ai/", "https://www.perplexity.ai/search?q={q}", "Perplexity")
            key.contains("chatgpt") -> withSearch("https://chatgpt.com/", "https://chatgpt.com/?q={q}", "ChatGPT")
            key.contains("claude") -> withSearch("https://claude.ai/new", "https://claude.ai/new?q={q}", "Claude")
            key.contains("mistral") -> withSearch("https://chat.mistral.ai/chat", "https://chat.mistral.ai/chat?q={q}", "Mistral")
            key.contains("copilot") -> withSearch("https://copilot.microsoft.com/", "https://copilot.microsoft.com/?q={q}", "Copilot")
            key.contains("arena") || key.contains("gemini") || key.contains("grok") -> {
                val (url, name) = when {
                    key.contains("arena") -> "https://arena.ai" to "Arena"
                    key.contains("gemini") -> "https://gemini.google.com/app" to "Gemini"
                    else -> "https://grok.com" to "Grok"
                }
                if (q.isEmpty()) go(url, "$name est ouvert.", name)
                else if (!com.yanis.arc.accessibility.ArenaAccessibilityService.isConnected())
                    go(url, "$name est ouvert, mais je ne peux pas saisir votre demande : le service d'accessibilité YANIS est désactivé (réglages de YANIS, « Saisie Arena »).", name)
                else if (!com.yanis.arc.accessibility.ArenaAccessibilityService.arm(q))
                    ActionResult.failed("Le service d'accessibilité n'est plus actif, rien n'a été saisi.", "arm refusé")
                else go(url, "$name est ouvert. J'essaie de saisir et d'envoyer votre demande : vérifiez le résultat à l'écran.", name).also {
                    if (!it.ok) com.yanis.arc.accessibility.ArenaAccessibilityService.cancel()
                }
            }
            key.contains("suno") -> if (AppCatalog.find(ctx, "Suno") != null) openApp("Suno") else go("https://suno.com/", "Suno est ouvert dans le navigateur.", "Suno")
            key.contains("wyylde") -> go("https://www.wyylde.com/", "Page Wyylde ouverte. La connexion et les recherches restent à vous.", "Wyylde")
            else -> {
                val host = site.trim().removePrefix("https://").removePrefix("http://").substringBefore('/')
                if (host.contains('.') && host.all { it.isLetterOrDigit() || it == '.' || it == '-' }) go("https://$host/", "Page $host ouverte.", host)
                else ActionResult.failed("Je ne connais pas ce site. Donnez-moi son adresse, par exemple exemple.fr.", "site inconnu : $site")
            }
        }
    }

    /** Message préparé dans WhatsApp, Telegram ou Messenger : l'utilisateur appuie lui-même sur Envoyer. */
    fun messageApp(app: String, target: String, text: String): ActionResult {
        val key = AppCatalog.normalize(app).replace(" ", "")
        val body = text.trim().take(1_000)
        val enc = Uri.encode(body)
        val t = target.trim()
        return when {
            key.contains("whatsapp") -> {
                val number = when {
                    t.isEmpty() -> null
                    t.count { it.isDigit() } >= 6 -> t.replace(Regex("[^0-9]"), "")
                    else -> lookupContacts(t).firstOrNull()?.number?.replace(Regex("[^0-9]"), "")
                }
                if (t.isNotEmpty() && number == null) ActionResult.rejected(
                    "Je ne trouve pas « $t » dans les contacts (ou l'autorisation Contacts manque). Donnez-moi le numéro.", "contact introuvable")
                else viewLink("https://wa.me/${number.orEmpty()}?text=$enc", "com.whatsapp", "WhatsApp",
                    "WhatsApp est ouvert avec le message prêt. Vous appuyez sur Envoyer.")
            }
            key.contains("telegram") -> {
                val user = t.removePrefix("@")
                if (user.isNotEmpty() && user.all { it.isLetterOrDigit() || it == '_' } && user.length >= 5)
                    viewLink("https://t.me/$user", "org.telegram.messenger", "Telegram", "Conversation Telegram ouverte. Le texte est à écrire ou coller.")
                else viewLink("tg://msg?text=$enc", "org.telegram.messenger", "Telegram",
                    "Telegram est ouvert : choisissez le contact, le message est prêt. Vous appuyez sur Envoyer.")
            }
            key.contains("messenger") -> {
                val user = t.removePrefix("@")
                if (user.isNotEmpty() && user.all { it.isLetterOrDigit() || it == '.' })
                    viewLink("https://m.me/$user", "com.facebook.orca", "Messenger", "Conversation Messenger ouverte. Le texte est à écrire.")
                else openApp("Messenger")
            }
            else -> ActionResult.failed("Je sais préparer des messages pour WhatsApp, Telegram et Messenger.", "app inconnue : $app")
        }
    }

    /** Recherche ou page précise dans une appli connue. Jamais d'achat, de paiement ni de publication. */
    fun appSearch(app: String, query: String): ActionResult {
        val key = AppCatalog.normalize(app).replace(" ", "")
        val q = query.trim()
        val enc = Uri.encode(q)
        fun need(): ActionResult? = if (q.isEmpty()) ActionResult.failed("Il me faut quoi chercher.", "requête vide") else null
        return when {
            key.contains("spotify") -> need() ?: viewLink("spotify:search:$enc", "com.spotify.music", "Spotify", "Recherche « $q » ouverte dans Spotify.")
            key.contains("ytmusic") || key.contains("youtubemusic") -> need() ?: viewLink("https://music.youtube.com/search?q=$enc",
                "com.google.android.apps.youtube.music", "YouTube Music", "Recherche « $q » ouverte dans YouTube Music.")
            key.contains("netflix") -> need() ?: viewLink("https://www.netflix.com/search?q=$enc", "com.netflix.mediaclient", "Netflix", "Recherche « $q » ouverte dans Netflix.")
            key.contains("instagram") -> need() ?: viewLink("https://www.instagram.com/${q.removePrefix("@").replace(" ", "")}/",
                "com.instagram.android", "Instagram", "Profil Instagram « $q » ouvert.")
            key.contains("facebook") -> need() ?: viewLink("https://www.facebook.com/search/top?q=$enc", "com.facebook.katana", "Facebook", "Recherche « $q » ouverte dans Facebook.")
            key.contains("aliexpress") -> need() ?: viewLink("https://www.aliexpress.com/wholesale?SearchText=$enc",
                "com.alibaba.aliexpresshd", "AliExpress", "Recherche « $q » ouverte dans AliExpress. Aucun achat n'est fait.")
            key.contains("uber") -> need() ?: viewLink(
                "https://m.uber.com/ul/?action=setPickup&pickup=my_location&dropoff[formatted_address]=$enc",
                "com.ubercab", "Uber", "Course vers « $q » préparée dans Uber. Rien n'est commandé : vous validez vous-même.")
            key.contains("chatgpt") -> viewLink(if (q.isEmpty()) "https://chatgpt.com/" else "https://chatgpt.com/?q=$enc", "com.openai.chatgpt", "ChatGPT",
                "ChatGPT est ouvert" + if (q.isEmpty()) "." else " avec la question prête.")
            key.contains("claude") -> viewLink(if (q.isEmpty()) "https://claude.ai/new" else "https://claude.ai/new?q=$enc", "com.anthropic.claude", "Claude",
                "Claude est ouvert" + if (q.isEmpty()) "." else " avec la question prête.")
            key.contains("suno") -> openApp("Suno")
            else -> ActionResult.failed(
                "Je sais chercher dans Spotify, YouTube Music, Netflix, Instagram, Facebook, AliExpress, Uber, ChatGPT et Claude.", "app inconnue : $app")
        }
    }

    /** Recherche d'un contact (seulement si l'autorisation est accordée). */
    private fun resolveContactNumber(name: String): String? {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS)
            != PackageManager.PERMISSION_GRANTED
        ) return null
        return runCatching {
            val uri = android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI
            val projection = arrayOf(
                android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER
            )
            ctx.contentResolver.query(
                uri, projection,
                "${android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$name%"), null
            )?.use { c ->
                if (c.moveToFirst()) c.getString(1) else null
            }
        }.getOrNull()
    }

    fun openCamera(video: Boolean): ActionResult {
        val action = if (video) android.provider.MediaStore.ACTION_VIDEO_CAPTURE
        else android.provider.MediaStore.ACTION_IMAGE_CAPTURE
        val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (intent.resolveActivity(ctx.packageManager) == null) {
            return ActionResult.failed(
                "Aucune application d'appareil photo ne répond.",
                action
            )
        }
        return runCatching {
            ctx.startActivity(intent)
            ActionResult.done(
                if (video) "Caméra vidéo ouverte." else "Appareil photo ouvert.",
                action, verified = true
            )
        }.getOrElse {
            ActionResult.failed("Je n'ai pas pu ouvrir la caméra.", "${it.javaClass.simpleName}")
        }
    }

    /** Prochains rendez-vous de l'agenda. */
    fun calendarNext(days: Int = 7): ActionResult {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALENDAR)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return ActionResult.rejected(
                "Je ne lis pas votre agenda sans l'autorisation « Calendrier ». " +
                        "Accordez-la dans les réglages de YANIS, puis redemandez-moi.",
                "READ_CALENDAR non accordée"
            )
        }
        val from = System.currentTimeMillis()
        val to = from + days.coerceIn(1, 60) * 24L * 3600_000L
        val events = runCatching {
            val uri = android.provider.CalendarContract.Events.CONTENT_URI
            val projection = arrayOf(
                android.provider.CalendarContract.Events.TITLE,
                android.provider.CalendarContract.Events.DTSTART
            )
            val out = ArrayList<Pair<String, Long>>()
            ctx.contentResolver.query(
                uri, projection,
                "${android.provider.CalendarContract.Events.DTSTART} BETWEEN ? AND ?",
                arrayOf(from.toString(), to.toString()),
                "${android.provider.CalendarContract.Events.DTSTART} ASC"
            )?.use { c ->
                while (c.moveToNext() && out.size < 5) {
                    val title = c.getString(0) ?: continue
                    out.add(title to c.getLong(1))
                }
            }
            out
        }.getOrElse { emptyList() }

        if (events.isEmpty()) {
            return ActionResult.done(
                "Rien dans votre agenda sur les $days prochains jours.",
                "0 événement", verified = true
            )
        }
        val fmt = SimpleDateFormat("EEEE d MMMM à HH:mm", Locale.FRANCE)
        val spoken = "À venir : " + events.joinToString(", puis ") { "${it.first}, ${fmt.format(Date(it.second))}" } + "."
        return ActionResult.done(spoken, "${events.size} événements", verified = true)
    }

    /**
     * « Joue <titre> » : ouvre l'application de musique sur la RECHERCHE du
     * titre. Android interdit à une application d'écrire dans une autre ; le
     * lien profond est le maximum honnête. Tu appuies sur le résultat.
     */
    fun playSearch(query: String): ActionResult {
        val q = query.trim()
        if (q.isBlank()) return ActionResult.failed("Je n'ai pas le titre.", "vide")
        val encoded = Uri.encode(q)
        val candidates = listOf(
            "spotify:search:$encoded" to "Spotify",
            "https://music.youtube.com/search?q=$encoded" to "YouTube Music",
            "https://open.spotify.com/search/$encoded" to "Spotify (web)",
            "https://www.deezer.com/search/$encoded" to "Deezer"
        )
        for ((url, label) in candidates) {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (intent.resolveActivity(ctx.packageManager) != null) {
                return runCatching {
                    ctx.startActivity(intent)
                    ActionResult.done(
                        "Recherche de « $q » ouverte dans $label. Touchez le titre pour l'écouter.",
                        url, verified = true
                    )
                }.getOrElse {
                    ActionResult.failed("Je n'ai pas pu ouvrir $label.", "${it.javaClass.simpleName}")
                }
            }
        }
        return webSearch("$q musique")
    }

    // --- demandes d'autorisation (depuis l'écran de réglages) ------------

    fun hasCalendarAccess(): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALENDAR) ==
                PackageManager.PERMISSION_GRANTED

    fun hasContactsAccess(): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) ==
                PackageManager.PERMISSION_GRANTED

    fun hasExactAlarmAccess(): Boolean = TimerStore.canScheduleExact(ctx)

    fun requestExactAlarmAccess() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        try {
            startSafe(
                Intent("android.settings.REQUEST_SCHEDULE_EXACT_ALARM", Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
            try {
                startSafe(
                    Intent("android.settings.REQUEST_SCHEDULE_EXACT_ALARM")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {
                try {
                    startSafe(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun exactAlarmHint(): String =
        if (hasExactAlarmAccess()) ""
        else " Pour que ça sonne à la seconde près écran éteint, autorisez « Alarmes et rappels précis » dans les réglages de YANIS."

    fun openAccessibilitySettings() {
        runCatching {
            startSafe(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun requestPermission(id: String) {
        runCatching {
            activity?.requestPermissions(arrayOf(id), 7311)
        }
    }

    fun permissionReport(): List<Pair<String, Boolean>> = listOf(
        "Microphone" to hasMicPermission(),
        "Alarmes et rappels précis" to hasExactAlarmAccess(),
        "Modifier les paramètres système" to Settings.System.canWrite(ctx),
        "Accès Ne pas déranger" to hasDndAccess(),
        "Accès à l'usage" to hasUsageAccess(),
        "Administrateur (verrouillage)" to isDeviceAdmin(),
        "Calendrier (lecture)" to hasCalendarAccess(),
        "Contacts (appels et SMS)" to hasContactsAccess(),
        "Caméra (vision)" to CameraSnap.hasPermission(ctx),
        "Contrôle de l'écran (accessibilité)" to com.yanis.arc.accessibility.YanisControlService.isConnected(),
        "SMS (envoi direct)" to hasSmsSendAccess(),
        "Téléphone (appel direct)" to hasCallAccess()
    )

    // Utilitaire : lire une action sans effet de bord (utilisé par les scénarios)
    fun hasAlarmApp(): Boolean =
        Intent(AlarmClock.ACTION_SET_ALARM).resolveActivity(ctx.packageManager) != null

    @Suppress("unused")
    private fun alarmManager(): AlarmManager? =
        ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
}

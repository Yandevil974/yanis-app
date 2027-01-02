package com.yanis.arc.voice

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.yanis.arc.MainActivity
import com.yanis.arc.R

/**
 * ÉCOUTE DU MOT D'ACTIVATION « YANIS »
 *
 * ┌ Ce qui est vrai ────────────────────────────────────────────────────────┐
 * │ • Service de premier plan (obligatoire pour garder le micro).           │
 * │ • Une notification permanente est affichée : Android l'exige, et c'est  │
 * │   aussi la garantie que rien n'écoute en secret.                        │
 * │ • Les sessions de reconnaissance expirent (silence, réseau, économie    │
 * │   d'énergie) : le service les relance en boucle.                        │
 * │ • La consommation est réelle : c'est pour cela que la fonction est      │
 * │   désactivée par défaut et s'arrête quand l'écran s'éteint (option).    │
 * └────────────────────────────────────────────────────────────────────────┘
 *
 * Le service ne conserve AUCUN audio : seul le texte transcrit par le moteur
 * du téléphone est comparé localement au prénom.
 */
class WakeWordService : Service() {

    companion object {
        const val ACTION_START = "com.yanis.arc.action.WAKE_START"
        const val ACTION_STOP = "com.yanis.arc.action.WAKE_STOP"
        const val ACTION_STATE = "com.yanis.arc.action.WAKE_STATE"

        /** Diffusé quand « Yanis » est entendu. */
        const val ACTION_WAKE = "com.yanis.arc.action.WAKE_DETECTED"
        const val EXTRA_TEXT = "wake_text"

        private const val CHANNEL_ID = "yanis_wake"
        private const val NOTIFICATION_ID = 4211
        private const val TAG = "YanisWake"

        /** Endormi après une détection : on laisse la main à l'assistant. */
        private const val HANDOVER_MS = 25_000L

        /** Diagnostic pour l'écran des réglages : ce que le moteur entend vraiment. */
        @Volatile var lastHeard: String = ""
        @Volatile var lastRms: Float = 0f
        @Volatile var lastHeardAt: Long = 0L

        internal fun publishHeard(text: String) {
            if (text.isNotBlank()) {
                lastHeard = text
                lastHeardAt = System.currentTimeMillis()
            }
        }

        internal fun publishRms(rms: Float) {
            lastRms = rms
        }

        private val RESTART_FAST = 250L
        private val RESTART_SLOW = 2_500L

        /** Vrai si le service tourne (lu par l'interface pour afficher l'état). */
        @Volatile
        var running: Boolean = false
            private set

        /** Dernier message d'état lisible (affiché dans les réglages). */
        @Volatile
        var status: String = "Arrêté"
            private set

        /** L'activité est-elle visible ? (évite de la relancer pour rien) */
        @Volatile
        var activityVisible: Boolean = false

        /** Coupe l'écoute en cours ; la boucle reprend quand VoiceBusy retombe. */
        @Volatile
        var releaseMic: (() -> Unit)? = null
            private set

        fun start(context: Context) {
            val intent = Intent(context, WakeWordService::class.java).setAction(ACTION_START)
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                Log.w(TAG, "startForegroundService refusé : ${e.message}")
                status = "Refusé par Android : ouvrez YANIS au premier plan"
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, WakeWordService::class.java))
            } catch (_: Exception) {
                // Rien à faire : le service n'était pas lancé.
            }
            running = false
            status = "Arrêté"
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var stopped = true
    private var pausedUntil = 0L
    private var consecutiveErrors = 0
    private var offlineMode = true
    private var sensitivity = WakeWordMatcher.LARGE
    private var noMatchStreak = 0
    private var screenOn = true
    private var lastFragment = ""
    private var partialHadWake = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            when (i?.action) {
                Intent.ACTION_SCREEN_OFF -> screenOn = false
                Intent.ACTION_SCREEN_ON -> {
                    screenOn = true
                    if (running && !WakePrefs.load(this@WakeWordService).listenWhenScreenOff) {
                        scheduleRestart(200)
                    }
                }
                Intent.ACTION_USER_PRESENT -> screenOn = true
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        releaseMic = {
            handler.removeCallbacks(forceFinish)
            partialHadWake = false
            cancelRecognizer()
            scheduleRestart(500)
        }
        val prefs = WakePrefs.load(this)
        offlineMode = prefs.preferOffline
        sensitivity = prefs.sensitivity
        screenOn = (getSystemService(POWER_SERVICE) as PowerManager).isInteractive

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(
            this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                shutdown()
                return START_NOT_STICKY
            }
            else -> {
                startInForeground()
                if (stopped) startLoop()
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        releaseMic = null
        shutdown()
        try {
            unregisterReceiver(screenReceiver)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    // ------------------------------------------------------------------
    // Cycle de vie
    // ------------------------------------------------------------------

    private fun startInForeground() {
        val notification = buildNotification("Dites « Yanis » pour me parler.")
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
            )
        } catch (e: Exception) {
            // Android 14 : le type microphone exige que l'app soit visible au
            // démarrage. Si ça échoue ici, on remonte l'information.
            Log.w(TAG, "startForeground refusé : ${e.message}")
            status = "Écoute refusée par Android — ouvre YANIS puis réactive"
            stopSelf()
        }
    }

    private fun startLoop() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status = "Aucun moteur de reconnaissance vocale installé"
            publishStatus()
            stopSelf()
            return
        }
        stopped = false
        running = true
        status = "Écoute du mot d'activation"
        publishStatus()
        scheduleRestart(0)
    }

    private fun shutdown() {
        stopped = true
        running = false
        status = "Arrêté"
        handler.removeCallbacksAndMessages(null)
        cancelRecognizer()
        publishStatus()
        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {
        }
        stopSelf()
    }

    private fun publishStatus() {
        sendBroadcast(Intent(ACTION_STATE).setPackage(packageName))
    }

    // ------------------------------------------------------------------
    // Boucle d'écoute
    // ------------------------------------------------------------------

    private fun scheduleRestart(delayMs: Long) {
        if (stopped) return
        handler.removeCallbacks(restartRunnable)
        handler.postDelayed(restartRunnable, delayMs)
    }

    private val restartRunnable = object : Runnable {
        override fun run() {
            maybeStartSession()
        }
    }

    private fun maybeStartSession() {
        if (stopped) return
        val prefs = WakePrefs.load(this)

        // L'utilisateur a coupé le mot d'activation entre-temps.
        if (!prefs.enabled) {
            shutdown()
            return
        }
        // Écran éteint et option désactivée : on économise la batterie.
        if (!screenOn && !prefs.listenWhenScreenOff) {
            status = "En pause (écran éteint)"
            publishStatus()
            scheduleRestart(3_000)
            return
        }
        // v56 — MUSIQUE : le micro et le lecteur se disputent l'audio, et le
        // lecteur se met en pause. Par défaut YANIS laisse la musique tranquille
        // et reprend l'écoute dès qu'elle s'arrête.
        if (!prefs.listenDuringMusic && AudioGuard.isMusicActive(this)) {
            status = "En pause (musique en cours)"
            publishStatus()
            scheduleRestart(2_000)
            return
        }
        // L'assistant tient déjà le micro (écoute, réflexion, réponse).
        if (VoiceBusy.active || System.currentTimeMillis() < pausedUntil) {
            scheduleRestart(500)
            return
        }
        if (listening) return
        beginSession()
    }

    private fun beginSession() {
        val engine = recognizer ?: try {
            SpeechRecognizer.createSpeechRecognizer(this).also {
                it.setRecognitionListener(listener)
                recognizer = it
            }
        } catch (e: Exception) {
            Log.w(TAG, "createSpeechRecognizer : ${e.message}")
            scheduleRestart(RESTART_SLOW)
            return
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-FR")
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, offlineMode)
            // v57 : des fenêtres plus longues = moins de redémarrages, donc moins
            // de trous où la première syllabe de « Yanis » se perdait.
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1_400L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1_100L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 700L)
        }

        try {
            partialHadWake = false
            lastFragment = ""
            listening = true
            engine.startListening(intent)
            status = if (offlineMode) "Écoute « Yanis » (hors ligne)" else "Écoute « Yanis » (réseau)"
            publishStatus()
        } catch (e: Exception) {
            listening = false
            scheduleRestart(RESTART_SLOW)
        }
    }

    private fun cancelRecognizer() {
        listening = false
        try {
            recognizer?.cancel()
        } catch (_: Exception) {
        }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            consecutiveErrors = 0
            lastHeard = ""
        }


        override fun onBeginningOfSpeech() {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {
            listening = false
        }

        override fun onRmsChanged(rmsdB: Float) {
            publishRms(rmsdB)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val text = first(partialResults) ?: return
            lastFragment = text
            publishHeard(text)
            if (WakeWordMatcher.contains(text, sensitivity)) {
                // « Yanis … » : on laisse la phrase se terminer pour capter la
                // commande complète, mais on garde la main courte.
                if (!partialHadWake) {
                    partialHadWake = true
                    handler.postDelayed(forceFinish, 1_800)
                }
            }
        }

        override fun onResults(results: Bundle?) {
            listening = false
            val text = first(results) ?: lastFragment
            if (text.isNullOrBlank()) {
                scheduleRestart(RESTART_FAST)
                return
            }
            publishHeard(text)
            if (WakeWordMatcher.contains(text, sensitivity)) {
                triggerWake(WakeWordMatcher.commandAfterWake(text, sensitivity))
            } else {
                scheduleRestart(RESTART_FAST)
            }
        }

        override fun onError(error: Int) {
            listening = false
            consecutiveErrors++
            when (error) {
                SpeechRecognizer.ERROR_CLIENT -> scheduleRestart(RESTART_FAST)
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                    if (partialHadWake) {
                        triggerWake("")
                    } else {
                        // v57 : la reconnaissance hors ligne est nettement moins
                        // bonne — c'était une cause du « il faut crier ». Après
                        // plusieurs échecs d'affilée, on tente le moteur réseau.
                        noMatchStreak++
                        if (offlineMode && noMatchStreak >= 4 && hasNetwork()) {
                            offlineMode = false
                            status = "Écoute « Yanis » (réseau, plus sensible)"
                            publishStatus()
                        }
                        scheduleRestart(RESTART_FAST)
                    }
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    status = "Micro occupé ou autorisation manquante"
                    publishStatus()
                    scheduleRestart(RESTART_SLOW)
                }
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                SpeechRecognizer.ERROR_SERVER -> {
                    // Le moteur hors ligne manque peut-être : on tente en ligne.
                    if (offlineMode && consecutiveErrors >= 2) {
                        offlineMode = false
                        status = "Écoute « Yanis » (réseau, hors ligne indisponible)"
                    }
                    if (partialHadWake) triggerWake("")
                    else scheduleRestart(RESTART_SLOW)
                }
                else -> {
                    if (partialHadWake) triggerWake("") else scheduleRestart(RESTART_SLOW)
                }
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    /** Si la phrase « Yanis … » ne se termine jamais, on rend la main. */
    private val forceFinish = Runnable {
        if (partialHadWake) triggerWake("")
    }

    private fun hasNetwork(): Boolean = try {
        val cm = getSystemService(CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        caps != null && caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } catch (_: Exception) {
        false
    }

    private fun triggerWake(command: String) {
        noMatchStreak = 0
        handler.removeCallbacks(forceFinish)
        partialHadWake = false
        cancelRecognizer()
        pausedUntil = System.currentTimeMillis() + HANDOVER_MS
        lastFragment = ""

        status = "« Yanis » détecté"
        publishStatus()

        // 1) Toujours diffuser : l'interface déjà ouverte réagit instantanément.
        sendBroadcast(
            Intent(ACTION_WAKE)
                .setPackage(packageName)
                .putExtra(EXTRA_TEXT, command)
        )

        // 2) Si l'application n'est pas visible, on tente de la ramener au
        //    premier plan. Android l'autorise quand YANIS est le lanceur ou
        //    quand « Affichage par-dessus les autres applications » est accordé.
        if (!activityVisible) {
            try {
                val open = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(MainActivity.EXTRA_VOICE, true)
                    putExtra(MainActivity.EXTRA_WAKE_TEXT, command)
                }
                startActivity(open)
            } catch (e: Exception) {
                Log.w(TAG, "startActivity refusé : ${e.message}")
                status = "Dites « Yanis » : ouvrez YANIS pour continuer"
                publishStatus()
            }
        }
        scheduleRestart(HANDOVER_MS + 500)
    }

    private fun first(bundle: Bundle?): String? =
        bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()

    // ------------------------------------------------------------------
    // Notification
    // ------------------------------------------------------------------

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.wake_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.wake_channel_desc)
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, WakeWordService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.wake_notification_title))
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, getString(R.string.wake_notification_stop), stop)
            .build()
    }
}

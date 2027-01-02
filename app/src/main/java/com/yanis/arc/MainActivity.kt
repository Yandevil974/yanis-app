package com.yanis.arc

import com.yanis.arc.ui.hud.u
import com.yanis.arc.ui.hud.ud
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.view.WindowManager
import androidx.lifecycle.repeatOnLifecycle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.yanis.arc.assistant.YanisAssistant
import com.yanis.arc.control.AndroidController
import com.yanis.arc.voice.VoiceBusy
import com.yanis.arc.voice.WakeWordService
import com.yanis.arc.data.*
import com.yanis.arc.ui.hud.*
import com.yanis.arc.ui.hud.YanisAssistantOverlay
import com.yanis.arc.ui.hud.YanisSettingsScreen
import com.yanis.arc.ui.screens.BootScreen
import com.yanis.arc.ui.screens.ReactorLockScreen
import com.yanis.arc.ui.theme.LocalYanis
import com.yanis.arc.ui.theme.Palettes
import com.yanis.arc.ui.theme.YanisTheme
import com.yanis.arc.ui.theme.YanisType
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import java.util.Locale

enum class Phase { BOOT, LOCK, HOLO }

fun zoneAnnouncement(z: BodyZone, sys: SystemSnapshot, w: WeatherNow, m: MusicNow, n: List<YanisNotif>): String = when (z) {
    BodyZone.HEAD -> "Menu communication, Yanis. Appels, messages, assistant."
    BodyZone.CHEST -> "Réacteur à ${sys.batteryPct} pour cent. Paramètres système."
    BodyZone.ARM_R -> "Menu web et communications. Chrome, Gmail, réseaux."
    BodyZone.ARM_L -> "Outils et sécurité. Appareil photo, galerie, calculatrice."
    BodyZone.WAIST -> "Accès au centre de commande, Yanis."
    BodyZone.LEG_R -> "Navigation voiture, Yanis. Google Maps et Waze."
    BodyZone.LEG_L -> "Déplacements et météo. ${w.tempC} degrés à ${w.city.uppercase()}."
    BodyZone.BACK -> "Multimédia. ${if (m.active) m.title else "Aucune lecture en cours"}."
}

class MainActivity : ComponentActivity() {
    /** Assistant courant, pour arrêter la voix Gemini quand YANIS passe en arrière-plan. */
    @Volatile var assistantRef: com.yanis.arc.assistant.YanisAssistant? = null

    private val phaseState = mutableStateOf(Phase.BOOT)
    private var receiverRegistered = false
    private var tts: TextToSpeech? = null
    private var ttsReady = mutableStateOf(false)
    internal val replySpeechTracker = com.yanis.arc.voice.ReplySpeechTracker()
    // Préparation non visuelle, sans avatar approuvé ni changement de scène.
    internal val awakeAvatarState = MutableStateFlow(
        com.yanis.arc.avatar.AwakeAvatarRules.resolve(
            com.yanis.arc.assistant.AssistantState.IDLE,
            com.yanis.arc.voice.ReplySpeechState.IDLE, false, false
        )
    )
    internal var voiceSelectionStatus by mutableStateOf("")
        private set
    internal val isVoiceEngineReady: Boolean get() = ttsReady.value

    private fun voicePreferences() = getSharedPreferences("yanis_voice_choice", Context.MODE_PRIVATE)

    internal fun frenchVoiceChoices(): List<android.speech.tts.Voice> {
        if (!ttsReady.value) return emptyList()
        return runCatching {
            tts?.voices.orEmpty().filter { it.locale.language.equals("fr", ignoreCase = true) }
                .sortedWith(compareBy<android.speech.tts.Voice>(
                    { it.isNetworkConnectionRequired }, { it.locale.country != "FR" }, { it.name }
                ))
        }.getOrDefault(emptyList())
    }

    private fun restoreVoiceChoice(engine: TextToSpeech) {
        val prefs = voicePreferences()
        val saved = prefs.getString("voice", null) ?: return
        val savedEngine = prefs.getString("engine", null)
        val voices = runCatching { engine.voices.orEmpty() }.getOrDefault(emptySet())
            .filter { it.locale.language.equals("fr", ignoreCase = true) }
        val usable = com.yanis.arc.voice.VoiceSelectionRules.canRestore(
            savedEngine, engine.defaultEngine, saved, voices.map { it.name }.toSet()
        )
        val result = if (usable) runCatching { engine.setVoice(voices.first { it.name == saved }) }.getOrNull() else null
        voiceSelectionStatus = if (result == TextToSpeech.SUCCESS) {
            "Voix choisie : $saved"
        } else {
            "Voix choisie indisponible dans le moteur actuel : voix du téléphone utilisée. Choisissez à nouveau si nécessaire."
        }
    }

    /** Uniquement après un choix explicite : écouter en appliquant et conservant cette voix. */
    internal fun chooseAndPreviewVoice(name: String): String {
        val engine = tts ?: return "Le moteur vocal n'est pas prêt."
        val choice = frenchVoiceChoices().firstOrNull { it.name == name }
            ?: return "Cette voix n'est plus disponible. Actualise la liste."
        val engineName = engine.defaultEngine
        if (engineName.isNullOrBlank()) return "Impossible d'identifier le moteur vocal : choix non enregistré."
        if (runCatching { engine.setVoice(choice) }.getOrNull() != TextToSpeech.SUCCESS) {
            return "Le moteur n'a pas accepté cette voix. Essayez-en une autre."
        }
        voicePreferences().edit().putString("voice", choice.name).putString("engine", engineName).apply()
        replySpeechTracker.clear()
        com.yanis.arc.voice.AudioGuard.capture(applicationContext)
        val result = runCatching {
            engine.speak("Bonjour Yanis. Je suis prêt à vous accompagner. Comment puis-je vous aider ?",
                TextToSpeech.QUEUE_FLUSH, null, "voice-preview-${java.util.UUID.randomUUID()}")
        }.getOrNull()
        if (result != TextToSpeech.SUCCESS) {
            com.yanis.arc.voice.AudioGuard.resumeIfInterrupted(applicationContext)
        } else {
            Handler(Looper.getMainLooper()).postDelayed({
                com.yanis.arc.voice.AudioGuard.resumeIfInterrupted(applicationContext)
            }, 12_000L)
        }
        voiceSelectionStatus = if (result == TextToSpeech.SUCCESS) {
            "Voix choisie : ${choice.name}. Écoutez l'extrait pour savoir si elle vous convient."
        } else {
            "Voix choisie : ${choice.name}, mais l'extrait n'a pas pu être lancé."
        }
        return voiceSelectionStatus
    }

    internal fun useSystemVoice(): String {
        val engine = tts ?: return "Le moteur vocal n'est pas prêt."
        val result = runCatching { engine.setLanguage(Locale.FRANCE) }.getOrNull()
        if (result == null || result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            return "La voix française du téléphone est indisponible ; le choix enregistré n'a pas été effacé."
        }
        voicePreferences().edit().remove("voice").remove("engine").apply()
        voiceSelectionStatus = "Voix française par défaut du téléphone."
        return voiceSelectionStatus
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.yanis.arc.ui.hud.HoloLook.load(this)
        runCatching { com.yanis.arc.data.VoiceJournal.installCrashGuard(applicationContext) }

        // v23 — mode immersif : barres Android masquées (terminal futuriste)
        runCatching {
            androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
            val ic = androidx.core.view.WindowInsetsControllerCompat(window, window.decorView)
            ic.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            ic.systemBarsBehavior =
                androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        runCatching {
            if (Build.VERSION.SDK_INT >= 27) {
                setShowWhenLocked(true)
                setTurnScreenOn(true)
                val km = getSystemService(KEYGUARD_SERVICE) as KeyguardManager
                if (Build.VERSION.SDK_INT >= 26) runCatching { km.requestDismissKeyguard(this, null) }
            } else {
                @Suppress("DEPRECATION")
                window.addFlags(
                    WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                            WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                            WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
                )
            }
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            WindowCompat.setDecorFitsSystemWindows(window, false)
            WindowInsetsControllerCompat(window, window.decorView).let {
                it.hide(WindowInsetsCompat.Type.systemBars())
                it.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }

        // Accès rapide « Parler à YANIS » ou réglages (raccourci, tuile, widget, mot d'activation)
        if (intent?.getBooleanExtra(EXTRA_SPORT, false) == true) {
            YanisQuickAccess.skipGreeting = true
            YanisQuickAccess.sportRequested = true
        } else if (wantsVoice(intent)) {
            YanisQuickAccess.skipGreeting = true
            YanisQuickAccess.pendingWakeText = intent?.getStringExtra(EXTRA_WAKE_TEXT)
            YanisQuickAccess.voiceRequested = true
        } else if (intent?.getBooleanExtra(EXTRA_OPEN_SETTINGS, false) == true) {
            YanisQuickAccess.settingsRequested = true
        }
        intent?.getStringExtra(com.yanis.arc.briefing.MorningBriefing.EXTRA_TEXT)?.takeIf { it.isNotBlank() }?.let {
            YanisQuickAccess.skipGreeting = true
            YanisQuickAccess.pendingBriefText = it
            YanisQuickAccess.briefRequested = true
        }

        // Lot A (v59) : restaure/vérifie minuteur, rappels, réveils parlés et
        // routines au cas où One UI aurait bloqué le signal de démarrage.
        YanisBootReceiver.restoreAllSchedules(applicationContext)

        registerScreenReceiver()
        com.yanis.arc.ui.hud.ReactorPhoto.preload(resources)

        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                // v15 : fr-FR d'abord, repli sur FRENCH si le pack voix manque
                val r = runCatching { tts?.setLanguage(Locale.FRANCE) }.getOrNull()
                if (r == null || r == TextToSpeech.LANG_MISSING_DATA
                    || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.language = Locale.FRENCH
                }
                tts?.setPitch(1.05f)
                tts?.setSpeechRate(1.0f)
                tts?.let { restoreVoiceChoice(it) }
                // v56 : présentée comme une annonce d'assistant, la voix fait
                // « baisser » la musique plutôt que l'arrêter, sur les lecteurs
                // qui gèrent l'atténuation.
                runCatching {
                    tts?.setAudioAttributes(com.yanis.arc.voice.AudioGuard.speechAttributes())
                }
                tts?.setOnUtteranceProgressListener(
                    object : android.speech.tts.UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) { replySpeechTracker.started(utteranceId) }
                        override fun onDone(utteranceId: String?) {
                            replySpeechTracker.finished(utteranceId)
                            com.yanis.arc.voice.AudioGuard.resumeIfInterrupted(this@MainActivity)
                        }
                        @Deprecated("conservé pour les anciens moteurs")
                        override fun onError(utteranceId: String?) { replySpeechTracker.finished(utteranceId) }
                        override fun onError(utteranceId: String?, errorCode: Int) { replySpeechTracker.finished(utteranceId) }
                        override fun onStop(utteranceId: String?, interrupted: Boolean) { replySpeechTracker.finished(utteranceId) }
                    }
                )
                ttsReady.value = true
            }
        }

        setContent { YanisApp(this, phaseState, tts, ttsReady) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Bouton Accueil : on quitte Mon 2027.
        if (intent.hasCategory(Intent.CATEGORY_HOME)) com.yanis.arc.data.Plan2027Store.view.value = null
        if (intent?.getBooleanExtra(EXTRA_SPORT, false) == true) {
            YanisQuickAccess.skipGreeting = true
            YanisQuickAccess.sportRequested = true
        } else if (wantsVoice(intent)) {
            YanisQuickAccess.skipGreeting = true
            YanisQuickAccess.pendingWakeText = intent.getStringExtra(EXTRA_WAKE_TEXT)
            YanisQuickAccess.voiceRequested = true
        } else if (intent.getBooleanExtra(EXTRA_OPEN_SETTINGS, false)) {
            YanisQuickAccess.settingsRequested = true
        }
        intent.getStringExtra(com.yanis.arc.briefing.MorningBriefing.EXTRA_TEXT)?.takeIf { it.isNotBlank() }?.let {
            YanisQuickAccess.skipGreeting = true
            YanisQuickAccess.pendingBriefText = it
            YanisQuickAccess.briefRequested = true
        }
    }

    /** Le raccourci transmet l'extra en booléen ou en chaîne selon le lanceur. */
    private fun wantsVoice(intent: Intent?): Boolean {
        if (intent == null) return false
        if (intent.getBooleanExtra(EXTRA_VOICE, false)) return true
        return intent.getStringExtra(EXTRA_VOICE)?.equals("true", ignoreCase = true) == true
    }

    companion object {
        const val EXTRA_VOICE = "yanis_voice"
        /** Fitness appelle YANIS pour la séance. */
        const val EXTRA_SPORT = "yanis_sport"
        const val EXTRA_WAKE_TEXT = "yanis_wake_text"
        const val EXTRA_OPEN_SETTINGS = "yanis_settings"
    }

    /** Le service de mot d'activation a besoin de savoir si l'écran est déjà à nous. */
    override fun onStart() {
        super.onStart()
        WakeWordService.activityVisible = true
        Thread { runCatching { com.yanis.arc.data.Atelier.refresh(applicationContext); com.yanis.arc.data.Atelier.watch(applicationContext) } }.start()
        // Bilan de la semaine : une minute après l'ouverture, pour ne pas ralentir l'accueil.
        Thread { runCatching { Thread.sleep(60_000); if (WakeWordService.activityVisible) com.yanis.arc.control.WeeklyReview.maybe(applicationContext) } }.apply { isDaemon = true; start() }
    }

    override fun onStop() {
        if (ActivityProvider.current === this) ActivityProvider.current = null
        // Une autre copie de l'écran vient de prendre la place : YANIS est toujours visible.
        WakeWordService.activityVisible = ActivityProvider.current != null
        assistantRef?.onHostStopped()
        super.onStop()
    }

    /** Récepteur du mot d'activation : « Yanis » -> écoute immédiate. */
    private val wakeReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            if (i?.action != WakeWordService.ACTION_WAKE) return
            // Même chemin que le raccourci vocal : l'interface bascule sur la
            // console, puis l'écoute démarre immédiatement.
            YanisQuickAccess.pendingWakeText = i.getStringExtra(WakeWordService.EXTRA_TEXT) ?: ""
            YanisQuickAccess.voiceRequested = true
        }
    }

    private fun registerWakeReceiver() {
        if (wakeReceiverRegistered) return
        wakeReceiverRegistered = true
        ContextCompat.registerReceiver(
            this,
            wakeReceiver,
            android.content.IntentFilter(WakeWordService.ACTION_WAKE),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    private fun unregisterWakeReceiver() {
        if (!wakeReceiverRegistered) return
        wakeReceiverRegistered = false
        runCatching { unregisterReceiver(wakeReceiver) }
    }

    private var wakeReceiverRegistered = false

    override fun onResume() {
        super.onResume()
        // v53 — les routines ont besoin d'une Activity pour agir (Android l'exige).
        ActivityProvider.current = this
        registerWakeReceiver()
        YanisWidgetProvider.refreshAll(applicationContext)
        runCatching {
            WindowInsetsControllerCompat(window, window.decorView).let {
                it.hide(WindowInsetsCompat.Type.systemBars())
                it.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
    }

    override fun onDestroy() {
        unregisterWakeReceiver()
        assistantRef = null
        VoiceBusy.active = false
        replySpeechTracker.clear()
        tts?.stop(); tts?.shutdown(); tts = null
        super.onDestroy()
    }

    private fun registerScreenReceiver() {
        if (receiverRegistered) return
        receiverRegistered = true
        val recv = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
                when (i?.action) {
                    Intent.ACTION_SCREEN_OFF -> phaseState.value = Phase.LOCK
                    Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                        if (phaseState.value != Phase.BOOT) phaseState.value = Phase.LOCK
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        val flags = if (Build.VERSION.SDK_INT >= 33) 2 else 0
        ContextCompat.registerReceiver(this, recv, filter, flags)
    }
}

@Composable
fun YanisApp(
    activity: ComponentActivity,
    phaseHolder: MutableState<Phase> = remember { mutableStateOf(Phase.BOOT) },
    tts: TextToSpeech? = null,
    ttsReady: State<Boolean> = remember { mutableStateOf(false) }
) {
    val ctx = LocalContext.current
    val palette = Palettes.YanisCore
    var phase by phaseHolder
    var zone by remember { mutableStateOf<BodyZone?>(null) }
    var torchOn by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var autoCloseJob by remember { mutableStateOf<Job?>(null) }

    val sys by rememberSystemSnapshot()
    val weather by rememberWeather()
    val (musicState, musicBridge) = rememberMusic()
    val music by musicState
    val clock by rememberClock()
    val notifs by YanisNotificationService.Repo.stream.collectAsState()
    val comms by YanisNotificationService.Repo.comms.collectAsState()
    // Entre l'appui sur le cœur et le début de la conversation : on montre déjà YANIS, pas la vidéo.
    var opening by remember { mutableStateOf(false) }

    // Mode dashboard SHIELD plein écran (ouvert par la ceinture)
    var shieldDashboard by remember { mutableStateOf(false) }

    // v23 — portrait ET paysage supportés : plus de verrou d'orientation

    // TIROIR D'APPLICATIONS (App Drawer — liste complète des applis installées)
    var appDrawer by remember { mutableStateOf(false) }

    // v39 : une puce qui pointe vers une appli absente -> le tiroir s'ouvre
    // tout seul (décision Yanis : jamais bloqué, jamais de message sec)
    LaunchedEffect(Unit) { onAppMissing = { appDrawer = true } }
    // Cahier : Android demande une seule fois le droit d'écrire dans l'agenda.
    val agendaActivity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
    val agendaAsk by com.yanis.arc.voice.gemini.AgendaBookVoice.askPermission.collectAsState()
    LaunchedEffect(agendaAsk) {
        if (agendaAsk && agendaActivity != null) {
            com.yanis.arc.voice.gemini.AgendaBookVoice.askPermission.value = false
            runCatching { agendaActivity.requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR), 7312) }
        }
    }

    // v17 — panneau COMMS (notifications réelles)
    var commsOpen by remember { mutableStateOf(false) }
    var reactorPinPrompt by remember { mutableStateOf(false) }
    var reactorLockEpoch by remember { mutableStateOf(0) }
    LaunchedEffect(phase) {
        if (phase != Phase.HOLO) commsOpen = false
        if (phase != Phase.LOCK) reactorPinPrompt = false
    }

    // Flag pour éviter que le retour d'une appli nous verrouille
    // (v18 : supprimé — jamais lu, le verrouillage ne se déclenche que sur
    //  extinction/rallumage d'écran, comme le veut le brief)

    // Contexte utilisable depuis les lambdas de ce composable.
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext

    fun speak(text: String, assistantReply: Boolean = false) {
        val tracker = (activity as? MainActivity)?.replySpeechTracker
        // QUEUE_FLUSH interrompt toute réponse précédente, même pour une annonce de menu.
        tracker?.clear()
        if (ttsReady.value) {
            // v56 : la voix ne doit pas laisser la musique arrêtée.
            com.yanis.arc.voice.AudioGuard.capture(appContext)
            val id = "yanis-${java.util.UUID.randomUUID()}"
            if (assistantReply) tracker?.requested(id)
            val result = runCatching { tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) }.getOrNull()
            if (result != TextToSpeech.SUCCESS) {
                tracker?.finished(id)
            } else if (assistantReply) {
                // Certains moteurs omettent leurs callbacks : ne jamais laisser
                // un futur effet visuel allumé indéfiniment. Un délai n'est pas
                // une preuve de fin : le suivi passe à UNKNOWN, pas à IDLE.
                Handler(Looper.getMainLooper()).postDelayed({ tracker?.timedOut(id) }, 120_000L)
            }
            // Filet de sécurité : si le moteur n'appelle pas onDone (certains
            // moteurs ne le font pas), on relance la musique au bout de 12 s.
            Handler(Looper.getMainLooper()).postDelayed({
                com.yanis.arc.voice.AudioGuard.resumeIfInterrupted(appContext)
            }, 12_000L)
        }
    }

    fun stopSpeak() {
        (activity as? MainActivity)?.replySpeechTracker?.clear()
        runCatching { tts?.stop() }
    }

    /* ================================================================
       YANIS — assistant vocal intelligent
       Une seule instance par activité. Elle porte l'état réel
       (écoute / réflexion / exécution / réponse) que l'interface affiche.
       ================================================================ */
    val assistant = remember {
        YanisAssistant(
            activity = activity,
            speakFn = { text -> speak(text, assistantReply = true) },
            stopSpeakFn = { stopSpeak() }
        )
    }
    androidx.compose.runtime.SideEffect { (activity as? MainActivity)?.assistantRef = assistant }

    // Combiner les états réels sans activer de rendu : aucun personnage n'est
    // encore approuvé, donc la vidéo et les zones tactiles restent inchangées.
    LaunchedEffect(assistant, activity) {
        val host = activity as? MainActivity ?: return@LaunchedEffect
        combine(
            snapshotFlow { assistant.state to (phase == Phase.HOLO) },
            host.replySpeechTracker.state
        ) { (assistantState, visible), speech ->
            com.yanis.arc.avatar.AwakeAvatarRules.resolve(
                assistantState, speech, visible, avatarReadyAndApproved = false
            )
        }.collect { host.awakeAvatarState.value = it }
    }

    // Le service a pu démarrer avant l'interface : on relit son état réel.
    LaunchedEffect(assistant) {
        assistant.refreshWakeStatus()
    }

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) assistant.startListening() else assistant.reportMicDenied()
    }

    assistant.onRequestMic = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* refusé : l'écoute reste possible, seule la notification est masquée */ }

    assistant.onRequestNotifications = {
        if (Build.VERSION.SDK_INT >= 33) {
            notifLauncher.launch("android.permission.POST_NOTIFICATIONS")
        }
    }

    assistant.onRequestPermission = { label ->
        when {
            label.contains("Micro", ignoreCase = true) ->
                micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            label.contains("Alarmes", ignoreCase = true) ->
                assistant.controller.requestExactAlarmAccess()
            label.contains("système", ignoreCase = true) ->
                assistant.controller.requestWriteSettings()
            label.contains("déranger", ignoreCase = true) ->
                assistant.controller.requestDndAccess()
            label.contains("usage", ignoreCase = true) ->
                assistant.controller.requestUsageAccess()
            label.contains("Administrateur", ignoreCase = true) ->
                assistant.controller.requestDeviceAdmin()
            label.contains("notification", ignoreCase = true) ->
                assistant.controller.requestNotificationAccess()
            // v51 : agenda et contacts (appels, messages préparés)
            label.contains("Calendrier", ignoreCase = true) ->
                assistant.controller.requestPermission(Manifest.permission.READ_CALENDAR)
            label.contains("Caméra", ignoreCase = true) ->
                assistant.controller.requestPermission(Manifest.permission.CAMERA)
            label.contains("écran", ignoreCase = true) ->
                assistant.controller.openAccessibilitySettings()
            label.contains("SMS", ignoreCase = true) ->
                assistant.controller.requestPermission(Manifest.permission.SEND_SMS)
            label.contains("Téléphone", ignoreCase = true) ->
                assistant.controller.requestPermission(Manifest.permission.CALL_PHONE)
            label.contains("Contacts", ignoreCase = true) ->
                assistant.controller.requestPermission(Manifest.permission.READ_CONTACTS)
            else -> assistant.openSettings()
        }
    }

    // « ferme cette fenêtre » : YANIS ferme ce qu'il a ouvert, et le dit.
    assistant.onClosePanels = {
        val wasOpen = commsOpen || appDrawer || shieldDashboard || zone != null ||
                assistant.conversationOpen
        val hadPage = com.yanis.arc.data.Pages.open.value != null
        com.yanis.arc.data.Pages.open.value = null
        commsOpen = false
        appDrawer = false
        shieldDashboard = false
        zone = null
        if (assistant.conversationOpen) assistant.toggleConversation()
        if (wasOpen) {
            // Recomposition naturelle : l'état Compose suffit.
        }
        wasOpen || hadPage
    }

    DisposableEffect(Unit) { onDispose { assistant.dispose() } }

    // Accès rapide vocal (raccourci d'application, tuile, intention externe)
    // v53 : à chaque retour au premier plan, les routines en attente repartent.
    LaunchedEffect(Unit) {
        val report = assistant.runPendingRoutines()
        if (report.isNotBlank()) {
            speak("Routine rattrapée : $report")
        }
    }

    LaunchedEffect(YanisQuickAccess.voiceRequested) {
        if (YanisQuickAccess.voiceRequested) {
            YanisQuickAccess.voiceRequested = false
            val pendingText = YanisQuickAccess.pendingWakeText
            YanisQuickAccess.pendingWakeText = null
            if (phase != Phase.HOLO) {
                phase = Phase.HOLO
                delay(if (pendingText.isNullOrBlank()) 900 else 350)
            }
            assistant.onWakeDetected(pendingText)
        }
    }

    LaunchedEffect(YanisQuickAccess.sportRequested) {
        if (YanisQuickAccess.sportRequested) {
            if (phase != Phase.HOLO) phase = Phase.HOLO
            // Dans un scope à part : remettre la demande à faux relance cet effet et l'annulerait.
            scope.launch { assistant.joinSport() }
            YanisQuickAccess.sportRequested = false
        }
    }

    // Briefing du matin : bouton « Écouter » de la notification → la voix Gemini lit le résumé.
    LaunchedEffect(YanisQuickAccess.briefRequested) {
        if (YanisQuickAccess.briefRequested) {
            YanisQuickAccess.briefRequested = false
            val text = YanisQuickAccess.pendingBriefText
            YanisQuickAccess.pendingBriefText = null
            if (!text.isNullOrBlank()) {
                if (phase != Phase.HOLO) phase = Phase.HOLO
                // Dans un scope à part : remettre briefRequested à false relance cet effet et annulerait le délai ci-dessous,
                // donc la lecture ne partait jamais (la notification s'ouvrait en silence).
                scope.launch {
                    delay(1800) // laisse passer la phrase d'accueil, que Gemini coupe de toute façon
                    assistant.speakBriefing(text)
                }
            }
        }
    }

    LaunchedEffect(YanisQuickAccess.settingsRequested) {
        if (YanisQuickAccess.settingsRequested) {
            YanisQuickAccess.settingsRequested = false
            if (phase != Phase.HOLO) {
                phase = Phase.HOLO
            }
            assistant.openSettings()
        }
    }

    // v17 — ouvre le panneau COMMS et lit la dernière communication
    fun openComms() {
        commsOpen = true
        val last = notifs.firstOrNull()
        speak(
            if (last == null) "Aucune communication active, Yanis."
            else "${notifs.size} communications. La plus récente : ${last.appLabel}. ${last.title}."
        )
    }

    fun closeMenu() {
        zone = null
        autoCloseJob?.cancel()
        autoCloseJob = null
    }

    // v29 — EXTINCTION EN DOUCEUR (symétrique du flash de déverrouillage) :
    // un voile bleu-blanc monte, la bascule au verrouillage se fait SOUS le
    // voile, puis il se dissipe en révélant le réacteur endormi (spin-down)
    val lockFlash = remember { Animatable(0f) }
    fun requestLock(bye: String) {
        if (bye.isNotEmpty()) speak(bye)
        if (phase == Phase.LOCK || lockFlash.isRunning) return
        scope.launch {
            lockFlash.snapTo(0f)
            lockFlash.animateTo(1f, tween(420))
            phase = Phase.LOCK
            lockFlash.animateTo(0f, tween(750))
        }
    }

    fun launchApp(app: EdithApp) {
        // Fermer le menu mais NE PAS toucher à la phase/activité : l'appli reste en HOLO derrière
        autoCloseJob?.cancel()
        autoCloseJob = null
        val msg = when {
            app.packages == listOf("lock") -> { closeMenu(); requestLock(""); "Verrouillage." }
            app.packages == listOf("torch") -> {
                runCatching {
                    val mgr = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                    val id = mgr.cameraIdList.firstOrNull() ?: return@runCatching
                    torchOn = !torchOn
                    mgr.setTorchMode(id, torchOn)
                }
                if (torchOn) "Lampe allumée." else "Lampe éteinte."
            }
            else -> {
                zone = null  // on ferme juste le menu SANS détruire l'activity
                app.launch(ctx)
            }
        }
        speak(msg)
    }

    fun selectZone(z: BodyZone) {
        // Ceinture = ouvre le dashboard SHIELD PLEIN ÉCRAN
        if (z == BodyZone.WAIST) {
            zone = null
            shieldDashboard = true
            speak("Accès au centre de commande S.H.I.E.L.D. Tableau de bord principal activé.")
            return
        }
        zone = if (zone == z) null else z
        if (zone != null) {
            speak(zoneAnnouncement(z, sys, weather, music, notifs))
            // auto-close au bout de 10 secondes
            autoCloseJob?.cancel()
            autoCloseJob = scope.launch {
                delay(10_000)
                closeMenu()
            }
        } else {
            autoCloseJob?.cancel()
        }
    }

    fun closeShield() {
        shieldDashboard = false
        speak("Retour à l'hologramme.")
    }

    // Une réponse demandée (Claude, atelier, réflexion) est dite sans toucher de notification tant que cet écran est ouvert.
    DisposableEffect(phase) {
        val say: (String) -> Unit = { text -> scope.launch { assistant.speakBriefing(text) } }
        // Écran d'entrée sans code : même chemin que la notification, YANIS s'ouvre et parle. Avec un code : gardé jusqu'au déverrouillage.
        val enter: (String) -> Unit = { text -> scope.launch {
            YanisQuickAccess.skipGreeting = true; YanisQuickAccess.pendingBriefText = text; YanisQuickAccess.briefRequested = true
        } }
        val locked = PinLockStore.isEnabled(ctx) && PinLockStore.lockReactor(ctx)
        val sink = when { phase == Phase.HOLO -> say; phase == Phase.LOCK && !locked -> enter; else -> null }
        val screen = com.yanis.arc.briefing.SpeakNow.Screen(
            front = { activity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) },
            talking = { assistant.geminiActive }, say = sink)
        com.yanis.arc.briefing.SpeakNow.add(screen)
        onDispose { com.yanis.arc.briefing.SpeakNow.remove(screen) }
    }

    // Filet de sécurité : quoi qu'il se soit passé à l'arrivée d'une réponse, elle est dite dès que cet écran est devant et libre.
    LaunchedEffect(Unit) {
        while (true) {
            delay(3_000)
            val speakNow = com.yanis.arc.briefing.SpeakNow
            if (!assistant.geminiActive && assistant.state in setOf(com.yanis.arc.assistant.AssistantState.IDLE, com.yanis.arc.assistant.AssistantState.ERROR) &&
                activity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) speakNow.retry(ctx)
        }
    }

    // Écran d'entrée : rendez-vous, séance et atelier, relus chaque minute tant que cet écran est visible.
    var idleLines by remember { mutableStateOf(emptyList<com.yanis.arc.data.IdleLines.Line>()) }
    val workshop by com.yanis.arc.data.Atelier.project.collectAsState()
    LaunchedEffect(phase, workshop) {
        // Relu dès que l'écran revient : avant, il fallait parfois attendre une minute devant un écran vide.
        if (phase == Phase.LOCK) activity.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            suspend fun read(askSport: Boolean) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { com.yanis.arc.data.IdleLines.load(ctx, askSport) }.getOrNull()
            }?.let { idleLines = it }
            var pass = 0
            read(false) // l'agenda n'attend pas la réponse de l'appli de sport
            while (true) {
                read(pass++ % 5 == 0)
                delay(60_000)
            }
        }
    }

    LaunchedEffect(phase) {
        if (phase == Phase.HOLO) {
            delay(if (opening) 250 else 500)
            // v82 : salut + heure et date en français naturel AVANT la température/météo
            val nowCal = java.util.Calendar.getInstance()
            val hour = nowCal.get(java.util.Calendar.HOUR_OF_DAY)
            val minute = nowCal.get(java.util.Calendar.MINUTE)
            val timeSpoken = if (minute == 0) "$hour heures" else "$hour heures $minute"
            val dayName = java.text.SimpleDateFormat("EEEE", java.util.Locale.FRENCH).format(nowCal.time)
            val dayNum = nowCal.get(java.util.Calendar.DAY_OF_MONTH)
            val daySpoken = if (dayNum == 1) "premier" else dayNum.toString()
            val monthName = java.text.SimpleDateFormat("MMMM", java.util.Locale.FRENCH).format(nowCal.time)
            val greeting = "Bonjour Yanis. Il est $timeSpoken, nous sommes le $dayName $daySpoken $monthName. " +
                    "${weather.tempC} degrés à ${weather.city}, ${weather.condition}. " +
                    (if (comms.isNotEmpty()) "${comms.size} communication${if (comms.size > 1) "s" else ""} en attente. " else "") +
                    "Tous les systèmes sont en ligne."
            if (YanisQuickAccess.skipGreeting) YanisQuickAccess.skipGreeting = false
            else if (com.yanis.arc.data.MessageAlert.mode(ctx) == "quiet") Unit // mode discret : aucun accueil parlé
            else assistant.speakGreeting(greeting) // voix Gemini si possible, sinon voix du téléphone
            opening = false // la conversation a pris le relais, ou Gemini n'est pas disponible : écran habituel
        } else {
            closeMenu()
        }
    }

    // Back : d'abord COMMS, puis le drawer, puis le dashboard SHIELD, puis le menu
    BackHandler(enabled = phase == Phase.HOLO) {
        when {
            com.yanis.arc.data.Creations.open.value != null -> com.yanis.arc.data.Creations.open.value = null
            com.yanis.arc.data.Pages.open.value != null -> com.yanis.arc.data.Pages.open.value = null
            commsOpen -> commsOpen = false
            appDrawer -> appDrawer = false
            shieldDashboard -> closeShield()
            zone != null -> closeMenu()
        }
    }

    DisposableEffect(Unit) { onDispose { autoCloseJob?.cancel() } }

    YanisTheme(palette = palette) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AnimatedContent(
                targetState = phase,
                transitionSpec = {
                    (fadeIn(tween(600)) + scaleIn(tween(800), initialScale = .92f)) togetherWith
                            (fadeOut(tween(400)) + scaleOut(tween(500), targetScale = 1.08f))
                },
                label = "phase"
            ) { p ->
                when (p) {
                    Phase.BOOT -> BootScreen { phase = Phase.LOCK }
                    Phase.LOCK -> key(reactorLockEpoch) {
                        ReactorLockScreen(
                            sys = sys, clock = clock,
                            notifCount = comms.size, lastNotif = comms.firstOrNull(),
                            weather = weather,
                            lines = idleLines,
                            onSay = ::speak,
                            onRingAction = { actionId ->
                                when (actionId) {
                                    "MÉTÉO" -> speak(
                                        "${weather.tempC} degrés à ${weather.city}, ${weather.condition}. " +
                                            "Humidité ${weather.humidity} pour cent."
                                    )
                                    "LAMPE" -> {
                                        runCatching {
                                            val mgr = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                                            val id = mgr.cameraIdList.firstOrNull() ?: return@runCatching
                                            torchOn = !torchOn
                                            mgr.setTorchMode(id, torchOn)
                                        }
                                        speak(if (torchOn) "Lampe allumée." else "Lampe éteinte.")
                                    }
                                    else -> {
                                        if (PinLockStore.isEnabled(ctx) && PinLockStore.lockReactor(ctx)) {
                                            reactorPinPrompt = true
                                        } else {
                                            when (actionId) {
                                                "VOIX" -> {
                                                    phase = Phase.HOLO
                                                    scope.launch { delay(650); assistant.startListening() }
                                                }
                                                "SHIELD" -> {
                                                    phase = Phase.HOLO
                                                    shieldDashboard = true
                                                }
                                                "APPS" -> {
                                                    phase = Phase.HOLO
                                                    appDrawer = true
                                                }
                                                "COMMS" -> {
                                                    phase = Phase.HOLO
                                                    openComms()
                                                }
                                                "RÉGLAGES" -> {
                                                    phase = Phase.HOLO
                                                    assistant.openSettings()
                                                }
                                                else -> {
                                                    val res = AndroidController(ctx).openApp(actionId)
                                                    speak(res.spoken)
                                                }
                                            }
                                        }
                                    }
                                }
                            },
                            onUnlock = {
                                if (PinLockStore.isEnabled(ctx) && PinLockStore.lockReactor(ctx)) {
                                    reactorPinPrompt = true
                                } else {
                                    opening = true
                                    phase = Phase.HOLO
                                }
                            }
                        )
                    }
                    Phase.HOLO -> EdithHoloScreen(
                        sys = sys, weather = weather, music = music, clock = clock,
                        notifs = notifs, zone = zone, ctx = ctx,
                        onZone = ::selectZone,
                        onApp = ::launchApp,
                        onClose = ::closeMenu,
                        onLock = { closeMenu(); requestLock("Verrouillage. À bientôt, Yanis.") },
                        shieldDashboard = shieldDashboard,
                        onCloseShield = ::closeShield,
                        onOpenAppDrawer = { appDrawer = true },
                        onOpenComms = ::openComms,
                        onPowerOff = {
                            shieldDashboard = false
                            closeMenu()
                            requestLock("Extinction de l'interface. À bientôt, Yanis.")
                        },
                        onRestart = {
                            speak("Redémarrage du système.")
                            activity.recreate()
                        },
                        onSay = ::speak,
                        appDrawer = appDrawer,
                        onCloseAppDrawer = { appDrawer = false },
                        onPickAppFromDrawer = { a ->
                            a.launch(ctx)
                            speak("Ouverture de ${a.label}.")
                        },
                        musicBridge = musicBridge,
                        assistant = assistant,
                        opening = opening
                    )
                }
            }

            // Page comparative gardée sur le téléphone : au-dessus du réacteur, sous la console vocale.
            val page by com.yanis.arc.data.Pages.open.collectAsState()
            val pages by com.yanis.arc.data.Pages.all.collectAsState()
            if (phase == Phase.HOLO) page?.let { shown ->
                com.yanis.arc.ui.hud.PagePanel(shown, pages, onLink = { url -> com.yanis.arc.data.Pages.openUrl(ctx, url)?.let { speak(it) } },
                    onPick = { com.yanis.arc.data.Pages.open.value = it }, modifier = Modifier.fillMaxSize())
            }

            val creation by com.yanis.arc.data.Creations.open.collectAsState()
            if (phase == Phase.HOLO) creation?.let { made ->
                com.yanis.arc.ui.hud.CreationPanel(made, onLink = { url -> com.yanis.arc.data.Pages.openUrl(ctx, url)?.let { speak(it) } })
            }

            // v17 — PANNEAU COMMS : vraies notifications du téléphone
            if (phase == Phase.HOLO && commsOpen) {
                CommsPanel(
                    notifs = notifs,
                    granted = NotificationAccess.isGranted(ctx),
                    onGrant = { runCatching { ctx.startActivity(NotificationAccess.requestIntent()) } },
                    onClose = { commsOpen = false }
                )
            }

            if (phase == Phase.LOCK && reactorPinPrompt) {
                PinPadScreen(
                    title = "DÉVERROUILLAGE YANIS",
                    subtitle = "Saisis ton code à 4 chiffres pour ouvrir l'interface YANIS.",
                    onUnlocked = {
                        reactorPinPrompt = false
                        opening = true
                        phase = Phase.HOLO
                    },
                    onCancel = {
                        reactorPinPrompt = false
                        reactorLockEpoch++
                    }
                )
            }

            // ---- YANIS : console vocale + réglages (état réel du moteur) ----
            if (phase == Phase.HOLO) {
                // Le centre de commande affiche sa propre console en haut :
                // on masque celle du bas pour ne pas la doubler.
                YanisAssistantOverlay(
                    assistant,
                    Modifier.fillMaxSize(),
                    showConsole = !shieldDashboard,
                    standby = !shieldDashboard,
                    // écran extérieur + centre de commande : le cockpit a déjà
                    // son orbe et ses boutons, la console du bas ferait doublon
                    compactConsole = shieldDashboard && isCoverDisplay()
                )
            }
            val settingsPinNeeded = remember(assistant.settingsOpen) {
                assistant.settingsOpen && PinLockStore.isEnabled(ctx)
            }
            var settingsPinVerified by remember(assistant.settingsOpen) {
                mutableStateOf(!settingsPinNeeded)
            }
            if (assistant.settingsOpen) {
                if (!settingsPinVerified) {
                    PinPadScreen(
                        title = "ACCÈS RÉGLAGES YANIS",
                        subtitle = "Code à 4 chiffres requis pour ouvrir les réglages et le coffre de clés.",
                        onUnlocked = { settingsPinVerified = true },
                        onCancel = { assistant.closeSettings() }
                    )
                } else {
                    YanisSettingsScreen(assistant, onClose = { assistant.closeSettings() })
                }
            }

            // Hologramme en réalité augmentée, au-dessus des réglages
            if (YanisQuickAccess.arOpen) {
                com.yanis.arc.ar.ArHoloScreen(
                    level = assistant.level,
                    speaking = assistant.state == com.yanis.arc.assistant.AssistantState.SPEAKING,
                    onMic = { assistant.onMicTap() },
                    onSpeak = { assistant.speakAnalysis(it) },
                    agendaText = { assistant.controller.calendarNext(2).spoken },
                    onClose = { YanisQuickAccess.arOpen = false }
                )
            }

            // Analyse de données, au-dessus des réglages
            if (YanisQuickAccess.analysisOpen) {
                com.yanis.arc.analysis.AnalysisScreen(
                    onSpeak = { assistant.speakAnalysis(it) },
                    onClose = { YanisQuickAccess.analysisOpen = false }
                )
            }

            // v29 — voile d'extinction au-dessus de tout
            if (lockFlash.value > 0.001f) {
                Box(
                    Modifier.fillMaxSize()
                        .background(Color(0xFFBFEFFF).copy(alpha = lockFlash.value * 0.85f))
                )
            }
        }
    }
}

@Composable
private fun EdithHoloScreen(
    sys: SystemSnapshot, weather: WeatherNow, music: MusicNow,
    clock: Triple<String, String, String>, notifs: List<YanisNotif>,
    zone: BodyZone?, ctx: Context, onZone: (BodyZone) -> Unit,
    onApp: (EdithApp) -> Unit, onClose: () -> Unit,
    onLock: () -> Unit,
    shieldDashboard: Boolean,
    onCloseShield: () -> Unit,
    onOpenAppDrawer: () -> Unit,
    appDrawer: Boolean,
    onCloseAppDrawer: () -> Unit,
    onPickAppFromDrawer: (EdithApp) -> Unit,
    onOpenComms: () -> Unit,
    onPowerOff: () -> Unit,
    onRestart: () -> Unit,
    onSay: (String) -> Unit,
    musicBridge: MusicBridge,
    assistant: YanisAssistant? = null,
    opening: Boolean = false
) {
    val y = LocalYanis.current
    val scan by rememberScan()

    // v34 — paysage détecté par les CONTRAINTES RÉELLES (BoxWithConstraints), PAS par
    // LocalConfiguration (valeur FIGÉE sur le Fold à cause de android:configChanges dans
    // le manifest — bug v33 : portrait rétréci, paysage inchangé). Même méthode que le
    // dashboard ceinture, qui fonctionne.
    BoxWithConstraints(Modifier.fillMaxSize()
        .background(y.bg0)
        .drawWithContent {
            drawContent()
            // v85 : trame horizontale fixe retirée pour une netteté maximale des polices
            // et du visage, tout en conservant le balayage lumineux vertical animé.
            val h = 110.dp.toPx()
            val top = -h + (size.height + h) * scan
            drawRect(
                Brush.verticalGradient(
                    listOf(Color.Transparent, y.holo.copy(alpha = 0.07f), Color.Transparent),
                    startY = top, endY = top + h
                ),
                topLeft = Offset(0f, top), size = Size(size.width, h)
            )
        }
    ) {
        val landscape = maxWidth > maxHeight
        // v50 — ÉCRAN EXTÉRIEUR : écran étroit (≈330 dp de large) et très haut.
        // Les panneaux à position fixe (logo, RAM, jauges, cadran, météo,
        // musique) s'y chevauchaient. On garde l'essentiel — l'hologramme, le
        // nœud YANIS et la barre du haut — et on masque le reste, qui reste
        // accessible depuis le centre de commande.
        val compact = maxHeight > maxWidth * 1.6f
        val projectTop = maxHeight * 0.48f
        // v35 — paysage : barres du haut et du bas MASQUÉES par défaut ;
        // un tap ailleurs sur l'écran les révèle, elles s'effacent seules après 5 s.
        // (portrait : toujours visibles, rien ne change)
        var chromeOn by remember { mutableStateOf(false) }
        var chromeEpoch by remember { mutableStateOf(0) }
        LaunchedEffect(chromeEpoch) {
            if (landscape && chromeOn) { delay(5000); chromeOn = false }
        }
        val showChrome = !landscape || chromeOn
        // couche tactile de fond : ne reçoit que les taps qu'aucun élément au-dessus
        // (armure/zones, panneaux, barres) n'a consommés
        Box(
            Modifier.matchParentSize().pointerInput(landscape) {
                detectTapGestures {
                    if (landscape) { chromeOn = !chromeOn; chromeEpoch++ }
                }
            }
        ) { }
        if (!shieldDashboard) {
        // LOGO SHIELD en haut à gauche
        if (!compact) Box(Modifier.align(Alignment.TopStart).padding(start = 86.dp, top = 10.dp)) {
            ShieldLogo()
        }

        // Panneau RAM sous le logo
        if (!compact) Box(Modifier.align(Alignment.TopStart).padding(start = if (landscape) 30.dp else 86.dp, top = 70.dp)) {
            RamPanel(sys)
        }

        // Panneau SYSTEM STATUS sous les jauges verticales
        if (!compact) Box(Modifier.align(Alignment.TopStart).padding(start = 8.dp, top = 340.dp)) {
            SystemBars(sys)
        }

        // Barre haute (déjà présente) — v35 : masquée en paysage, tap pour révéler 5 s
        androidx.compose.animation.AnimatedVisibility(
            visible = showChrome,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(320)),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
        Row(
            Modifier.padding(top = 14.dp)
                .background(Brush.horizontalGradient(listOf(y.bg2.copy(.8f), y.bg0.copy(.7f))), RoundedCornerShape(2.dp))
                .padding(horizontal = 10.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!compact) BasicText("◈ YANIS", style = YanisType.labelSm.copy(color = y.holo))
            BasicText(clock.second, style = YanisType.labelSm.copy(color = y.ink))
            if (!compact) BasicText("${sys.tempC}°C", style = YanisType.labelSm.copy(color = y.inkDim))
            Spacer(Modifier.width(10.dp))
            BasicText("▦ APPS",
                Modifier.clickable { onOpenAppDrawer() }
                    .background(y.holo.copy(.15f), RoundedCornerShape(2.dp))
                    .border(1.dp, y.holo.copy(.5f), RoundedCornerShape(2.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                style = YanisType.labelSm.copy(color = y.holo))
            BasicText("⚙ RÉGLAGES",
                Modifier.clickable { assistant?.openSettings() }
                    .background(y.holo.copy(.15f), RoundedCornerShape(2.dp))
                    .border(1.dp, y.holo.copy(.5f), RoundedCornerShape(2.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                style = YanisType.labelSm.copy(color = y.holo))
        }
        }

        // Grand cadran droit
        if (!compact) Box(
            Modifier.align(Alignment.CenterEnd).fillMaxHeight(0.65f).fillMaxWidth(0.38f).padding(end = 12.dp, top = 60.dp),
            contentAlignment = Alignment.Center
        ) { BigDial(sys = sys, music = music, weather = weather, notifCount = notifs.size) }

        // Conversation vocale en cours : la vidéo s'arrête (elle quitte la composition), fond noir et hologramme 3D.
        val live = assistant?.geminiLive == true || (opening && assistant != null)
        val atelier by com.yanis.arc.data.Atelier.project.collectAsState()
        val planView by com.yanis.arc.data.Plan2027Store.view.collectAsState()
        LaunchedEffect(Unit) {
            com.yanis.arc.data.Plan2027Store.load(ctx)
            // une mise à jour efface les alarmes : on réarme le check du jour
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { com.yanis.arc.briefing.InitiativeAlarm.schedule(ctx) }; runCatching { com.yanis.arc.briefing.Plan2027Reminder.schedule(ctx) } }
        }
        if (!live && planView == null) Box(
            Modifier
                .fillMaxWidth(if (compact) 0.94f else 0.55f)
                .fillMaxHeight(if (compact) 0.52f else if (landscape) 0.74f else 0.88f)
                .align(Alignment.Center)
        ) {
            // Hologramme central + CADRE DE VISÉE high-tech (v32)
            ArmorFrame(Modifier.matchParentSize())
            IronHologram(
                Modifier.fillMaxSize(),
                selected = zone, onZone = onZone
            )
        }
        val talkLook by com.yanis.arc.ui.hud.HoloLook.talk.collectAsState()
        var holoFailed by remember(talkLook) { mutableStateOf(false) }
        // Fin de conversation : l'hologramme reste quelques secondes à l'écran, le temps de se refermer.
        val holoClock = remember { com.yanis.arc.ui.hud.HoloClock() }
        holoClock.update(live, System.nanoTime())
        var holoClosed by remember { mutableStateOf(0) }
        val closing = !live && holoClock.id != holoClosed && !holoFailed && atelier?.shown != true &&
            talkLook != com.yanis.arc.ui.hud.HoloLook.Look.CURRENT
        LaunchedEffect(closing, holoClock.id) {
            if (closing) {
                kotlinx.coroutines.delay((com.yanis.arc.ui.hud.HoloIntroTime.CLOSE_LENGTH * 1000).toLong())
                holoClosed = holoClock.id
            } else if (!live) holoClosed = holoClock.id
        }
        if ((live || closing) && assistant != null) {
            // Projet affiché : le cœur (ou la maquette) laisse la place à la tâche en cours ; sinon, écran habituel.
            val shownProject = atelier?.takeIf { it.shown }
            val heartArea = when {
                shownProject == null -> Modifier.fillMaxSize()
                landscape -> Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(0.5f)
                else -> Modifier.align(Alignment.TopCenter).fillMaxWidth().fillMaxHeight(0.46f)
            }
            if (shownProject != null) Box(Modifier.fillMaxSize().background(Color.Black))
            if (shownProject != null && shownProject.mock && shownProject.waiting) com.yanis.arc.ui.hud.ProjectMock(shownProject, heartArea)
            else {
                if (talkLook == com.yanis.arc.ui.hud.HoloLook.Look.CURRENT || holoFailed) com.yanis.arc.ui.hud.ReactorVoiceHologram(
                    speaking = assistant.state == com.yanis.arc.assistant.AssistantState.SPEAKING,
                    level = assistant.level,
                    onTap = { assistant.onMicTap() },
                    modifier = heartArea
                ) else com.yanis.arc.ui.hud.HoloIntro(
                    talkLook, com.yanis.arc.ui.hud.HoloLook.mode(assistant.state), assistant.level, holoClock.start, holoClock.end,
                    onTap = { assistant.onMicTap() }, modifier = heartArea, weather = weather
                ) { holoFailed = true }
            }
            if (shownProject == null) com.yanis.arc.ui.hud.TaskPills(Modifier.align(Alignment.Center))
            else com.yanis.arc.ui.hud.ProjectPanel(shownProject,
                if (landscape) Modifier.align(Alignment.CenterEnd).fillMaxWidth(0.5f)
                else Modifier.align(Alignment.TopCenter).padding(top = projectTop))
        }
        atelier?.takeIf { (it.running || it.waiting || it.step == com.yanis.arc.data.Atelier.Step.READY) && !(live && it.shown) }?.let {
            com.yanis.arc.ui.hud.ProjectPill(it, Modifier.align(Alignment.TopCenter).padding(top = 52.dp))
        }

        // Panneau MÉTÉO en bas à gauche
        if (!compact && !live && !closing) Box(Modifier.align(Alignment.BottomStart).padding(start = if (landscape) 30.dp else 86.dp, bottom = 96.dp)) {
            WeatherPanel(weather)
        }
        // Mon 2027 centré, juste au-dessus du bouton YANIS
        if (!live && !closing) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = if (compact) 170.dp else 130.dp)) {
            com.yanis.arc.ui.hud.Plan2027Box()
        }

        // Panneau MUSIC en bas à droite
        if (!compact && !live && !closing) Box(Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = 96.dp)) {
            MusicPanel(music)
        }

        // v45 — la barre d'outils du bas (cadre rouge) est supprimée.
        // À sa place : la console vocale de YANIS, rendue par YanisAssistantOverlay.

        AnimatedVisibility(
            visible = zone != null,
            enter = fadeIn(tween(250)) + slideInHorizontally(tween(320)) {
                if (zone != null) it * anchorFor(zone).slideFrom else it
            },
            exit = fadeOut(tween(200)) + slideOutHorizontally(tween(220)) {
                if (zone != null) it * anchorFor(zone).slideFrom else it
            },
            modifier = Modifier
                .let { m ->
                    val a = zone?.let { anchorFor(it) }
                    if (a != null) {
                        m.align(a.align)
                            .padding(
                                start = a.offsetStart.dp,
                                end = a.offsetEnd.dp,
                                top = a.offsetTop.dp,
                                bottom = a.offsetBottom.dp
                            )
                    } else m
                }
        ) {
            zone?.let { z -> AppMenu(z, onApp, onClose) }
        }

        // Panneau Mon 2027 : ouvert et fermé à la voix
        planView?.let {
            com.yanis.arc.ui.hud.Plan2027Panel(it,
                Modifier.fillMaxSize().padding(top = 52.dp).padding(bottom = if (compact) 150.dp else 176.dp))
        }
        }

        // === DASHBOARD S.H.I.E.L.D. PLEIN ÉCRAN (activé par la CEINTURE) ===
        if (shieldDashboard) {
            Box(Modifier.fillMaxSize()) {
                ShieldFullScreen(
                    sys = sys, weather = weather, music = music, clock = clock,
                    notifs = notifs, ctx = ctx,
                    musicBridge = musicBridge,
                    onClose = onCloseShield,
                    onPowerOff = onPowerOff,
                    onRestart = onRestart,
                    onOpenComms = onOpenComms,
                    onOpenDrawer = onOpenAppDrawer,
                    onSay = onSay,
                    assistant = assistant
                )
            }
        }

        // === TIROIR D'APPLICATIONS (liste complète) ===
        if (appDrawer) {
            AppDrawer(
                onClose = onCloseAppDrawer,
                onPickApp = onPickAppFromDrawer
            )
        }
    }
}

/* v32 — CADRE DE VISÉE autour de l'armure : chanfreins + double liseré +
   coins renforcés + ticks de précision + ONDE RADAR douce qui balaie la
   photo toutes les 8 s. Dessiné PAR-DESSUS, la photo n'est jamais modifiée. */
@Composable
private fun ArmorFrame(m: Modifier) {
    val y = LocalYanis.current
    val inf = rememberInfiniteTransition()
    val wave by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(8000, easing = LinearEasing)))
    val blink by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1700, easing = LinearEasing), RepeatMode.Reverse))
    Canvas(m) {
        val cut = size.minDimension * 0.05f
        fun platePath(inset: Float): Path {
            val p = Path()
            val k = cut * (1f - inset / (size.minDimension * 0.5f))
            p.moveTo(inset + k, inset); p.lineTo(size.width - inset - k, inset)
            p.lineTo(size.width - inset, inset + k); p.lineTo(size.width - inset, size.height - inset - k)
            p.lineTo(size.width - inset - k, size.height - inset); p.lineTo(inset + k, size.height - inset)
            p.lineTo(inset, size.height - inset - k); p.lineTo(inset, inset + k); p.close()
            return p
        }
        // double liseré (extérieur marqué + intérieur fin)
        drawPath(platePath(0f), y.holo.copy(alpha = 0.55f), style = Stroke(u(1.2f)))
        drawPath(platePath(u(5f)), y.holo.copy(alpha = 0.25f), style = Stroke(u(0.8f)))
        // 4 équerres de coin renforcées
        val L = size.minDimension * 0.10f
        val corners = listOf(
            Triple(Offset(0f, 0f), 1f, 1f),
            Triple(Offset(size.width, 0f), -1f, 1f),
            Triple(Offset(0f, size.height), 1f, -1f),
            Triple(Offset(size.width, size.height), -1f, -1f)
        )
        corners.forEach { (p0, sx, sy) ->
            drawLine(y.holo.copy(alpha = .85f), p0, Offset(p0.x + L * sx, p0.y), u(2f))
            drawLine(y.holo.copy(alpha = .85f), p0, Offset(p0.x, p0.y + L * sy), u(2f))
        }
        // rail de ticks en haut + filet en bas avec point cible rouge
        for (i in 0..8) {
            val x = size.width * (0.16f + 0.085f * i)
            drawLine(y.holo.copy(alpha = .4f), Offset(x, u(10f)), Offset(x, u(16f)), u(1.2f))
        }
        val fy = size.height - u(12f)
        drawLine(y.holo.copy(alpha = .25f), Offset(size.width * .2f, fy), Offset(size.width * .8f, fy), u(0.8f))
        drawCircle(y.alert.copy(alpha = .55f + .3f * blink), u(2.2f), Offset(size.width / 2f, fy))
        // ONDE RADAR : bande douce qui balaie de gauche à droite toutes les 8 s
        clipPath(platePath(0f)) {
            val bw = size.width * 0.22f
            val bx = size.width * wave
            drawRect(
                Brush.horizontalGradient(listOf(Color.Transparent, y.holo.copy(alpha = .10f), Color.Transparent)),
                Offset(bx - bw / 2f, 0f), Size(bw, size.height)
            )
            drawLine(y.holo.copy(alpha = .30f), Offset(bx, 0f), Offset(bx, size.height), u(1.2f))
        }
        // carré d'état clignotant au bord droit
        drawRect(y.holo.copy(alpha = .35f + .35f * blink), Offset(size.width - u(7f), size.height * .5f), Size(u(3f), u(3f)))
    }
}


/* ================================================================
   ACCÈS RAPIDE VOCAL
   Permet à un raccourci d'application ou à une intention externe
   d'ouvrir YANIS directement en écoute, sans navigation.
   ================================================================ */
object YanisQuickAccess {
    /** Demande d'ouverture en écoute (raccourci, tuile, widget, mot d'activation). */
    var voiceRequested by mutableStateOf(false)

    /** Fitness appelle : une séance attend ou un chrono tourne. */
    var sportRequested by mutableStateOf(false)

    /** Demande d'ouverture directe des réglages (widget). */
    var settingsRequested by mutableStateOf(false)

    /** Ce que l'utilisateur a dit après « Yanis », s'il a enchaîné. */
    var pendingWakeText: String? = null

    /** Briefing du matin à lire (bouton « Écouter » de la notification). */
    var briefRequested by mutableStateOf(false)

    /** Écran d'analyse de données ouvert (bouton des réglages). */
    var analysisOpen by mutableStateOf(false)

    /** Écran de réalité augmentée ouvert (bouton des réglages). */
    var arOpen by mutableStateOf(false)

    /** Une demande vocale ou un briefing prend la place de la phrase d'accueil. */
    var skipGreeting = false
    var pendingBriefText: String? = null
}

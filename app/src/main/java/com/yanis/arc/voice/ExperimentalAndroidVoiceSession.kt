package com.yanis.arc.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.ContextCompat
import com.yanis.arc.ai.AiConfigStore
import com.yanis.arc.brain.YanisBrain
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Essai Android facultatif dans les réglages, distinct du parcours habituel.
 * Le propriétaire doit appeler ces méthodes depuis le thread principal et
 * fermer la session lorsqu'il quitte l'écran. Il doit aussi éviter qu'un autre
 * assistant n'utilise simultanément le micro ou le moteur TTS.
 *
 * Le cerveau fourni est celui de YANIS : une commande peut exécuter une action
 * réelle. L'annulation d'une réponse ne peut pas annuler une action déjà partie.
 */
internal class ExperimentalAndroidVoiceSession(
    context: Context,
    private val brain: YanisBrain,
    private val scope: CoroutineScope,
    private val onPhase: (ConversationTurn.Phase) -> Unit,
    private val onActive: (Boolean) -> Unit,
    private val onError: (String) -> Unit,
    private val onHeard: (String) -> Unit,
    private val onReply: (String) -> Unit,
    private val onTiming: (VoiceTurnTiming.Durations) -> Unit
) : ExperimentalVoicePorts {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val timing = VoiceTurnTiming()
    private var recognizer: VoiceEngine? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var ttsGeneration = 0L
    private var pendingSpeech: Pair<Long, String>? = null
    private var brainJob: Job? = null
    private var ownsVoice = false
    private var conversationActive = false
    private var rearmPending = false
    private var closed = false
    private val coordinator = ExperimentalVoiceOrchestrator(
        ports = this,
        voiceEnabled = { AiConfigStore.load(app).voiceReplies },
        onPhase = { phase ->
            if (phase == ConversationTurn.Phase.ERROR || (phase == ConversationTurn.Phase.IDLE && !rearmPending)) {
                setConversationActive(false)
                releaseVoice()
            }
            onPhase(phase)
        },
        onError = onError
    )

    fun start() {
        checkMainThread()
        if (closed) return
        if (coordinator.phase != ConversationTurn.Phase.IDLE && coordinator.phase != ConversationTurn.Phase.ERROR) return
        if (brainJob?.isActive == true) {
            onError("Une demande précédente est encore en cours.")
            return
        }
        if (VoiceBusy.active && !ownsVoice) {
            onError("Le micro ou la voix de YANIS sont déjà utilisés.")
            return
        }
        // Le service peut déjà écouter même si VoiceBusy vient de passer à true.
        // Éviter de lui disputer le micro sans modifier ses réglages.
        if (WakeWordService.running) {
            onError("Pour cet essai, désactive temporairement le mot d'activation dans les réglages, puis réactive-le après si tu le souhaites.")
            return
        }
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            onError("Autorise le microphone pour cet essai.")
            return
        }
        ownsVoice = true
        setConversationActive(true)
        VoiceBusy.active = true
        AudioGuard.capture(app)
        // Préparer le moteur pendant l’écoute, sans émettre de son.
        if (AiConfigStore.load(app).voiceReplies) prepareSpeechEngine()
        coordinator.start()
    }

    fun cancel() {
        checkMainThread()
        if (!closed) {
            rearmPending = false
            setConversationActive(false)
            timing.clear()
            coordinator.cancel()
        }
    }

    fun close() {
        checkMainThread()
        if (closed) return
        rearmPending = false
        setConversationActive(false)
        coordinator.close()
        timing.clear()
        closed = true
        recognizer?.destroy()
        recognizer = null
        pendingSpeech = null
        resetSpeechEngine()
        releaseVoice()
        // On ne prétend pas annuler une action déjà lancée par le cerveau.
    }

    override fun listen(turn: Long) {
        recognizer?.destroy()
        val voice = VoiceEngine(app)
        recognizer = voice
        timing.start(turn)
        voice.onSpeechEnd = { timing.speechEnded(turn, android.os.SystemClock.elapsedRealtime()) }
        voice.onFinal = { text ->
            timing.recognized(turn, android.os.SystemClock.elapsedRealtime())
            voice.destroy()
            if (recognizer === voice) recognizer = null
            if (!closed && coordinator.currentTurn == turn && coordinator.phase == ConversationTurn.Phase.LISTENING) onHeard(text)
            coordinator.recognized(turn, text)
        }
        voice.onError = { message ->
            voice.destroy()
            if (recognizer === voice) recognizer = null
            coordinator.failed(turn, ConversationTurn.Phase.LISTENING, message)
        }
        try {
            voice.start(allowLongerPauses = true)
        } catch (_: Exception) {
            voice.destroy()
            if (recognizer === voice) recognizer = null
            coordinator.failed(turn, ConversationTurn.Phase.LISTENING, "Le micro n'a pas pu démarrer.")
        }
        main.postDelayed({
            if (!closed && coordinator.currentTurn == turn && coordinator.phase == ConversationTurn.Phase.LISTENING) {
                voice.onError = null
                voice.onFinal = null
                voice.cancel()
                voice.destroy()
                if (recognizer === voice) recognizer = null
                coordinator.failed(turn, ConversationTurn.Phase.LISTENING, "L'écoute a expiré sans résultat. Réessaie.")
            }
        }, 60_000L)
    }

    override fun cancelListening() {
        // Retirer les callbacks avant cancel pour ignorer les retours tardifs.
        recognizer?.onError = null
        recognizer?.onFinal = null
        recognizer?.cancel()
        recognizer?.destroy()
        recognizer = null
    }

    override fun requestReply(turn: Long, text: String) {
        brainJob = scope.launch {
            try {
                val result = brain.handle(text, AiConfigStore.load(app))
                if (coordinator.currentTurn == turn && coordinator.phase == ConversationTurn.Phase.THINKING && !closed) {
                    timing.replyReady(turn, android.os.SystemClock.elapsedRealtime())
                    onReply(result.spoken)
                    coordinator.replyReady(turn, result.spoken)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                coordinator.failed(turn, ConversationTurn.Phase.THINKING, "La réponse n'a pas pu être préparée.")
            }
        }
    }

    /** Précharge le moteur sans parler et le conserve pour les prochains tours. */
    private fun prepareSpeechEngine() {
        if (closed || tts != null) return
        val generation = ++ttsGeneration
        ttsReady = false
        var instance: TextToSpeech? = null
        instance = try {
            TextToSpeech(app) { status ->
                main.post {
                    val current = instance
                    if (closed || generation != ttsGeneration || current == null || current !== tts) {
                        runCatching { current?.shutdown() }
                        return@post
                    }
                    if (status != TextToSpeech.SUCCESS || !configureSpeechEngine(current)) {
                        speechEngineFailed(generation, "Le moteur vocal français n'est pas disponible.")
                        return@post
                    }
                    ttsReady = true
                    pendingSpeech?.let { (turn, text) -> playSpeech(turn, text) }
                }
            }
        } catch (_: Exception) {
            speechEngineFailed(generation, "Le moteur vocal n'a pas pu être lancé.")
            return
        }
        tts = instance
        main.postDelayed({
            if (!closed && generation == ttsGeneration && !ttsReady) {
                speechEngineFailed(generation, "Le moteur vocal ne répond pas.")
            }
        }, 15_000L)
    }

    private fun configureSpeechEngine(engine: TextToSpeech): Boolean {
        val language = runCatching { engine.setLanguage(Locale.FRANCE) }.getOrNull()
        if (language == null || language == TextToSpeech.LANG_MISSING_DATA || language == TextToSpeech.LANG_NOT_SUPPORTED) return false
        runCatching { engine.setAudioAttributes(AudioGuard.speechAttributes()) }
        val status = runCatching { engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) { main.post {
                val turn = id(utteranceId)
                if (!closed && coordinator.currentTurn == turn && coordinator.phase == ConversationTurn.Phase.PREPARING_REPLY) {
                    timing.speechStarted(turn, android.os.SystemClock.elapsedRealtime())?.let(onTiming)
                }
                coordinator.speechStarted(turn)
            } }
            override fun onDone(utteranceId: String?) { main.post { onSpeechDone(id(utteranceId)) } }
            @Deprecated("Anciens moteurs Android")
            override fun onError(utteranceId: String?) { speechError(utteranceId) }
            override fun onError(utteranceId: String?, errorCode: Int) { speechError(utteranceId) }
            override fun onStop(utteranceId: String?, interrupted: Boolean) { main.post { coordinator.speechFinished(id(utteranceId)) } }
            private fun speechError(utteranceId: String?) { main.post {
                val token = id(utteranceId)
                coordinator.failed(token, ConversationTurn.Phase.PREPARING_REPLY, "La réponse vocale a échoué.")
                coordinator.failed(token, ConversationTurn.Phase.SPEAKING, "La réponse vocale a été interrompue.")
            } }
        }) }.getOrNull()
        return status == TextToSpeech.SUCCESS
    }

    override fun speak(turn: Long, text: String) {
        pendingSpeech = turn to text
        if (ttsReady) playSpeech(turn, text) else prepareSpeechEngine()
    }

    private fun playSpeech(turn: Long, text: String) {
        val current = tts ?: return
        if (closed || !ttsReady || coordinator.currentTurn != turn || coordinator.phase != ConversationTurn.Phase.PREPARING_REPLY) return
        pendingSpeech = null
        // Reprend la voix choisie dans les réglages sans recréer le moteur.
        runCatching { restoreVoiceChoice(current) }
        val result = runCatching { current.speak(text, TextToSpeech.QUEUE_FLUSH, null, turn.toString()) }.getOrNull()
        if (result != TextToSpeech.SUCCESS) {
            coordinator.failed(turn, ConversationTurn.Phase.PREPARING_REPLY, "La voix n'a pas pu démarrer.")
            resetSpeechEngine()
            return
        }
        main.postDelayed({
            if (!closed && coordinator.currentTurn == turn &&
                (coordinator.phase == ConversationTurn.Phase.PREPARING_REPLY || coordinator.phase == ConversationTurn.Phase.SPEAKING)) {
                runCatching { current.stop() }
                coordinator.failed(turn, coordinator.phase, "Fin de parole non confirmée par le téléphone.")
            }
        }, 120_000L)
    }

    private fun speechEngineFailed(generation: Long, message: String) {
        if (generation != ttsGeneration) return
        val waiting = pendingSpeech?.first
        pendingSpeech = null
        resetSpeechEngine()
        if (waiting != null) coordinator.failed(waiting, ConversationTurn.Phase.PREPARING_REPLY, message)
    }

    private fun resetSpeechEngine() {
        ttsGeneration++
        ttsReady = false
        val old = tts
        tts = null
        runCatching { old?.stop() }
        runCatching { old?.shutdown() }
    }

    override fun stopSpeaking() {
        pendingSpeech = null
        runCatching { tts?.stop() }
    }

    private fun onSpeechDone(turn: Long) {
        if (closed || coordinator.currentTurn != turn ||
            (coordinator.phase != ConversationTurn.Phase.PREPARING_REPLY && coordinator.phase != ConversationTurn.Phase.SPEAKING)) return
        val shouldRearm = VoiceAutoRearm.shouldRearm(conversationActive, coordinator.currentTurn, turn, coordinator.phase)
        rearmPending = shouldRearm
        coordinator.speechFinished(turn)
        if (!shouldRearm) return
        // Laisser au haut-parleur le temps de s'arrêter avant de rouvrir le micro.
        main.postDelayed({
            if (!closed && conversationActive && rearmPending && coordinator.currentTurn == turn &&
                coordinator.phase == ConversationTurn.Phase.IDLE) {
                rearmPending = false
                coordinator.start()
            }
        }, 650L)
    }

    private fun setConversationActive(active: Boolean) {
        if (conversationActive != active) {
            conversationActive = active
            onActive(active)
        }
    }

    private fun restoreVoiceChoice(engine: TextToSpeech) {
        val prefs = app.getSharedPreferences("yanis_voice_choice", Context.MODE_PRIVATE)
        val saved = prefs.getString("voice", null) ?: return
        val savedEngine = prefs.getString("engine", null)
        val voices = runCatching { engine.voices.orEmpty() }.getOrDefault(emptySet())
            .filter { it.locale.language.equals("fr", ignoreCase = true) }
        if (VoiceSelectionRules.canRestore(savedEngine, engine.defaultEngine, saved, voices.map { it.name }.toSet())) {
            voices.firstOrNull { it.name == saved }?.let { engine.setVoice(it) }
        }
    }

    private fun releaseVoice() {
        if (ownsVoice) {
            ownsVoice = false
            VoiceBusy.active = false
            AudioGuard.resumeIfInterrupted(app)
        }
    }

    private fun id(value: String?): Long = value?.toLongOrNull() ?: Long.MIN_VALUE
    private fun checkMainThread() = check(Looper.myLooper() == Looper.getMainLooper())
}

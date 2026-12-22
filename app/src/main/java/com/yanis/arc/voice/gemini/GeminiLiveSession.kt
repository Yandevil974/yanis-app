package com.yanis.arc.voice.gemini

import android.os.Handler
import android.os.Looper

/** Orchestration d'un essai isolé ; l'interface devra arrêter la session en arrière-plan. */
class GeminiLiveSession(
    private val audioManager: android.media.AudioManager? = null,
    private val tools: GeminiToolHost? = null,
    private val onState: (State, String?) -> Unit
) {
    enum class State { IDLE, CONNECTING, LISTENING, ERROR }

    private val main = Handler(Looper.getMainLooper())
    private var generation = 0L
    @Volatile private var connection: GeminiLiveConnection? = null
    private var audio: GeminiLiveAudio? = null
    private var state = State.IDLE
    private var connectionTimeout: Runnable? = null
    private var interruptions = 0
    private val streamStats = GeminiStreamStats()
    private val evidence = GeminiPlaybackEvidence()
    private var toolThread: java.util.concurrent.ExecutorService? = null

    init { tools?.attachImageSink { jpeg -> connection?.sendImage(jpeg) == true } }
    private val guard = GeminiToolGuard()
    private val cancelledCalls = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    /** Ouverture (application, brouillon) en attente de la fin de la réponse parlée. */
    private var pendingLaunch: (() -> String?)? = null
    private val heardSinceLaunch = StringBuilder()
    private var launchTimer: Runnable? = null

    private data class StartParams(
        val secret: String, val model: String, val voice: String,
        val smooth: Boolean, val reduce: Boolean, val comm: Boolean, val noise: Boolean
    )
    /** Texte du téléphone que Gemini dit à voix haute dès l'ouverture (briefing du matin) ; envoyé une seule fois. */
    var openingText: String? = null
    /** Fin d'un tour : ce que l'utilisateur a dit et ce que YANIS a répondu (affichage de la conversation). */
    var onTurn: ((String, String) -> Unit)? = null
    private val heard = StringBuilder()
    private val said = StringBuilder()

    private fun flushTurn() {
        val user = heard.toString().trim()
        val reply = said.toString().trim()
        heard.setLength(0); said.setLength(0)
        if (user.isNotEmpty() || reply.isNotEmpty()) onTurn?.invoke(user, reply)
    }
    private var lastStart: StartParams? = null
    private var resumeHandle: String? = null
    private var extras = true
    private var extrasRetried = false
    private var reconnects = 0
    private var readyAt = 0L

    data class Diagnostics(
        val interruptions: Int, val queuedMs: Long, val maxAudioGapMs: Long,
        val androidUnderruns: Int, val underrunsDuringGeneration: Int,
        val interruptionsWithQueuedAudio: Int, val lastQueuedMsAtInterruption: Long, val echoStatus: String
    )

    /** Compteurs en mémoire seulement ; pas de contenu de conversation. */
    /** Niveaux sonores 0..1 du micro et de la voix de YANIS, pour animer l'interface. */
    fun micLevel(): Float = audio?.micLevel() ?: 0f
    fun outputLevel(): Float = audio?.outputLevel() ?: 0f

    fun diagnostics(): Diagnostics {
        requireMain()
        val underruns = audio?.platformUnderruns() ?: 0
        evidence.sample(underruns)
        return Diagnostics(interruptions, audio?.queuedMilliseconds() ?: 0L, streamStats.longestGapMs,
            underruns, evidence.underrunsDuringGeneration, evidence.interruptionsWithQueuedAudio,
            evidence.lastQueuedMsAtInterruption, audio?.echoStatus() ?: "non vérifié")
    }

    /** À appeler au premier plan après accord explicite et permission micro. */
    fun start(token: String, model: String, voice: String) = startInternal(token, model, voice, false, false, false, false, false)

    fun startDirect(apiKey: String, model: String, voice: String, smoothPlayback: Boolean = false, reduceFalseInterruptions: Boolean = false, communicationAudio: Boolean = false, noiseFilter: Boolean = false) =
        run {
            lastStart = StartParams(apiKey, model, voice, smoothPlayback, reduceFalseInterruptions, communicationAudio, noiseFilter)
            resumeHandle = null; extras = true; extrasRetried = false; reconnects = 0
            startInternal(apiKey, model, voice, true, smoothPlayback, reduceFalseInterruptions, communicationAudio, noiseFilter)
        }

    /** Coupure Gemini : reconnexion automatique (3 essais max) ou, avant le départ, un essai en configuration simple. */
    private fun handleClose(message: String, retryable: Boolean) {
        val p = lastStart
        if (p != null) {
            if (state == State.CONNECTING && extras && !extrasRetried) {
                extras = false; extrasRetried = true; resumeHandle = null
                reconnect(p); return
            }
            if (retryable && state == State.LISTENING) {
                if (android.os.SystemClock.elapsedRealtime() - readyAt > 60_000L) reconnects = 0
                if (reconnects < 3) { reconnects++; reconnect(p); return }
            }
        }
        fail(message)
    }

    /** Envoie un texte à la conversation ouverte (alerte arrivée pendant qu'elle dure). */
    fun sendNow(text: String): Boolean = connection?.sendText(text) == true

    private fun reconnect(p: StartParams) {
        closeResources()
        state = State.IDLE
        startInternal(p.secret, p.model, p.voice, true, p.smooth, p.reduce, p.comm, p.noise)
    }

    private fun startInternal(secret: String, model: String, voice: String, direct: Boolean, smoothPlayback: Boolean, reduceFalseInterruptions: Boolean, communicationAudio: Boolean, noiseFilter: Boolean) {
        requireMain()
        check(state == State.IDLE || state == State.ERROR)
        val id = ++generation
        interruptions = 0
        streamStats.reset()
        evidence.reset()
        val transport = GeminiLiveConnection(object : GeminiLiveConnection.Listener {
            override fun onReady() = post(id) { startAudio(id, smoothPlayback, communicationAudio, noiseFilter) }
            override fun onEvent(event: GeminiLiveProtocol.Event) = post(id) {
                streamStats.event(event.audio.isNotEmpty(), event.turnComplete, event.interrupted, android.os.SystemClock.elapsedRealtime())
                evidence.sample(audio?.platformUnderruns() ?: 0)
                // Mesurer avant flush : une lecture à 0 après flush ne dit pas si la file était vide.
                evidence.event(event.audio.isNotEmpty(), event.turnComplete, event.interrupted,
                    if (event.interrupted) audio?.queuedMilliseconds() ?: 0L else 0L)
                event.resumptionHandle?.let { resumeHandle = it }
                cancelledCalls.addAll(event.cancelledToolCalls)
                if (event.inputText.isNotEmpty()) tools?.heardUser(event.inputText)
                heard.append(event.inputText)
                if (pendingLaunch != null) heardSinceLaunch.append(' ').append(event.inputText)
                said.append(event.outputText)
                if (event.turnComplete || event.interrupted) flushTurn()
                for (call in event.toolCalls) runTool(id, call)
                if (event.turnComplete) {
                    guard.turnEnded()
                    tools?.modelTurnEnded()
                    if (pendingLaunch != null) launchWhenQuiet(id, 0)
                }
                if (event.interrupted) {
                    // Une interruption (bruit, « oui » dit par-dessus) n'annule plus l'ouverture :
                    // seul un refus entendu (« non », « stop », « annule »…) l'annule.
                    guard.turnEnded()
                    tools?.modelTurnEnded()
                    if (pendingLaunch != null) {
                        if (refusal.containsMatchIn(heardSinceLaunch.toString().lowercase())) cancelLaunch()
                        else main.postDelayed({ if (generation == id) launchNow() }, 400L)
                    }
                    interruptions++
                    // Une interruption vide la lecture : ne pas rejouer un éventuel ancien morceau.
                    audio?.interruptPlayback()
                } else {
                    for (chunk in event.audio) {
                        when (audio?.enqueue(chunk)) {
                            GeminiLiveAudio.EnqueueResult.OK -> Unit
                            GeminiLiveAudio.EnqueueResult.INVALID_AUDIO -> {
                                fail("Audio Gemini non reconnu ou trop volumineux."); break
                            }
                            GeminiLiveAudio.EnqueueResult.QUEUE_FULL -> {
                                fail("Le son Gemini arrive trop vite pour la lecture. Réessaie."); break
                            }
                            GeminiLiveAudio.EnqueueResult.STOPPED, null -> {
                                fail("Le micro ou le lecteur audio s'est arrêté avant la réponse Gemini."); break
                            }
                        }
                    }
                }
            }
            override fun onClosed(message: String) = post(id) { handleClose(message, false) }
            override fun onClosed(message: String, retryable: Boolean) = post(id) { handleClose(message, retryable) }
        })
        connection = transport
        update(State.CONNECTING, null)
        if (generation != id) return
        val timeout = Runnable {
            if (generation == id && state == State.CONNECTING) {
                fail("Connexion Gemini trop longue. Vérifie le réseau, le modèle et l'accès à l'API, puis réessaie.")
            }
        }
        connectionTimeout = timeout
        main.postDelayed(timeout, 20_000L)
        try {
            if (direct) transport.connectDirect(
                secret, model, voice, reduceFalseInterruptions,
                tools?.let { GeminiTools.declarations() },
                tools?.let { GeminiTools.instruction(java.time.ZonedDateTime.now(), it.memoryNotes()) },
                extras, resumeHandle, outputTranscript = extras
            )
            else transport.connect(secret, model, voice)
        } catch (_: Exception) {
            fail("Impossible de préparer la connexion Gemini.")
        }
    }

    private fun runTool(id: Long, call: GeminiLiveProtocol.ToolCall) {
        val host = tools
        // Famille d'outils -> outil précis, avant tout contrôle de sécurité.
        val real = GeminiTools.resolve(call.name, call.args)
        if (real.error != null) { reply(call, false, real.error); return }
        if (host == null || !guard.allows(real.name)) {
            reply(call, false, "Action non lancée : demande à l'utilisateur de la redire dans une nouvelle phrase.")
            return
        }
        guard.ran(real.name)
        val thread = toolThread ?: java.util.concurrent.Executors.newSingleThreadExecutor().also { toolThread = it }
        thread.execute {
            if (call.id in cancelledCalls) return@execute
            val outcome = try {
                host.execute(real.name, real.args)
            } catch (_: Exception) {
                GeminiToolHost.Outcome(false, "L'action a échoué.")
            }
            post(id) {
                if (call.id in cancelledCalls) return@post
                val later = outcome.later
                if (later != null && pendingLaunch != null) {
                    reply(call, false, "Une seule ouverture à la fois : celle-ci n'est pas lancée.")
                    return@post
                }
                if (later != null) {
                    pendingLaunch = later
                    heardSinceLaunch.setLength(0)
                    // Filet de sécurité si la fin du tour n'arrive pas.
                    val timer = Runnable { if (generation == id) launchWhenQuiet(id, 0) }
                    launchTimer = timer
                    main.postDelayed(timer, 12_000L)
                }
                reply(call, outcome.ok, outcome.message)
            }
        }
    }

    private fun reply(call: GeminiLiveProtocol.ToolCall, ok: Boolean, message: String) {
        connection?.sendToolResponse(GeminiLiveProtocol.toolResponse(call.id, call.name, ok, message))
    }

    private fun launchWhenQuiet(id: Long, attempt: Int) {
        if (generation != id || pendingLaunch == null) return
        if ((audio?.queuedMilliseconds() ?: 0L) > 0L && attempt < 75) {
            main.postDelayed({ launchWhenQuiet(id, attempt + 1) }, 200L)
            return
        }
        launchNow()
    }

    private fun launchNow() {
        val launch = pendingLaunch ?: return
        cancelLaunch()
        val failure = launch()
        if (failure == null) {
            // Enchaînement : si le contrôle de l'écran est actif, la conversation continue dans l'appli ouverte.
            if (com.yanis.arc.accessibility.YanisControlService.isConnected()) {
                val id = generation
                main.postDelayed({
                    if (generation == id) connection?.sendText("[SYSTÈME] L'appli demandée est ouverte. S'il reste des étapes demandées par l'utilisateur, continue (screen_do(read), puis screen_do(click) ou screen_do(type)). S'il n'en reste aucune, ne dis rien.")
                }, 1800L)
            }
            return
        }
        onState(state, failure)
        // Dire l'échec à voix haute, avec la vraie raison, au lieu de le laisser muet.
        connection?.sendText("[SYSTÈME] L'ouverture a échoué : ${failure.take(300)} Dis-le brièvement à l'utilisateur, sans en inventer la raison.")
    }

    private val refusal = Regex("\\b(non|stop|annule|annuler|laisse tomber|pas maintenant|attends)\\b")

    private fun cancelLaunch() {
        launchTimer?.let { main.removeCallbacks(it) }
        launchTimer = null
        pendingLaunch = null
    }

    private fun startAudio(id: Long, smoothPlayback: Boolean, communicationAudio: Boolean, noiseFilter: Boolean) {
        if (state != State.CONNECTING) return
        connectionTimeout?.let { main.removeCallbacks(it) }
        connectionTimeout = null
        val sound = GeminiLiveAudio(
            send = { pcm -> connection?.sendAudio(pcm) == true },
            onError = { message -> post(id) { fail(message) } },
            smoothPlayback = smoothPlayback,
            audioManager = audioManager,
            communicationAudio = communicationAudio,
            noiseFilter = noiseFilter
        )
        audio = sound
        readyAt = android.os.SystemClock.elapsedRealtime()
        if (sound.start()) {
            update(State.LISTENING, null)
            openingText?.let { text -> openingText = null; connection?.sendText(text) }
        }
    }

    /** Arrêt de la capture, de la lecture et du réseau, sans attendre un tour de parole. */
    fun stop() {
        requireMain()
        closeResources()
        update(State.IDLE, null)
    }

    private fun fail(message: String) {
        closeResources()
        update(State.ERROR, message)
    }

    private fun closeResources() {
        flushTurn()
        generation++ // ignore les callbacks d'une session arrêtée
        cancelLaunch()
        guard.turnEnded()
        cancelledCalls.clear()
        toolThread?.shutdownNow()
        toolThread = null
        connectionTimeout?.let { main.removeCallbacks(it) }
        connectionTimeout = null
        audio?.stop()
        audio = null
        connection?.stop()
        connection = null
    }

    private fun post(id: Long, action: () -> Unit) {
        main.post { if (generation == id) action() }
    }

    private fun update(next: State, message: String?) {
        state = next
        onState(next, message)
    }

    private fun requireMain() {
        check(Looper.myLooper() == Looper.getMainLooper()) { "La session doit être contrôlée sur le thread principal" }
    }
}

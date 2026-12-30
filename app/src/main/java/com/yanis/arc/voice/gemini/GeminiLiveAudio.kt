package com.yanis.arc.voice.gemini

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.max

/** Audio d'un essai au premier plan seulement. L'appelant gère permission, cycle de vie et connexion. */
class GeminiLiveAudio(
    private val send: (ByteArray) -> Boolean,
    private val onError: (String) -> Unit,
    private val smoothPlayback: Boolean = false,
    private val audioManager: AudioManager? = null,
    private val communicationAudio: Boolean = false,
    noiseFilter: Boolean = false
) {
    @Volatile private var noiseGate = if (noiseFilter) GeminiNoiseGate() else null

    /** Sortie choisie, réévaluée quand un appareil arrive ou part. */
    @Volatile private var route = VoiceRoute(VoiceRoute.Kind.SPEAKER)
    private var routed = false
    private val refused = HashSet<Int>()
    /** Le lien d'appel Bluetooth met un instant à s'ouvrir : la voix l'attend, pour ne pas perdre son début. */
    @Volatile private var holdUntil = 0L
    @Volatile private var playingUntil = 0L
    private val routeHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val reroute = Runnable { applyRoute() }
    private val devices = object : android.media.AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = later(500L)
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) { synchronized(refused) { removed.forEach { refused.remove(it.id) } }; later(100L) }
    }
    private fun later(ms: Long) { routeHandler.removeCallbacks(reroute); routeHandler.postDelayed(reroute, ms) }
    companion object {
        /** Voix « Jarvis » (écho léger) ; activée par défaut, réglable dans les réglages Gemini. */
        @Volatile var echoEnabled: Boolean = true

        /** Avant Android 12 : prises filaires seulement ; le Bluetooth passe par le son des médias. */
        val EXTERNAL_OUTPUTS = setOf(AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET)
    }

    private val running = AtomicBoolean(false)
    private val started = AtomicBoolean(false)
    private val outputLock = java.lang.Object()
    private val output = GeminiPlaybackBuffer()
    private val pacer = GeminiPlaybackPacer(smoothPlayback)
    private val accounting = GeminiPlaybackAccounting()
    @Volatile private var record: AudioRecord? = null
    private var track: AudioTrack? = null
    private val jarvisEcho = JarvisEcho(GeminiLiveProtocol.OUTPUT_RATE)

    private var echo: AcousticEchoCanceler? = null
    @Volatile private var echoState = "non vérifié"
    private var noise: NoiseSuppressor? = null
    private var generation = 0L
    @Volatile private var micLevelValue = 0f
    @Volatile private var outLevelValue = 0f
    @Volatile private var outLevelAt = 0L

    /** Niveau 0..1 estimé à partir du dernier morceau : indicatif, pour l'animation seulement. */
    fun micLevel(): Float = micLevelValue
    fun outputLevel(): Float =
        if (android.os.SystemClock.elapsedRealtime() - outLevelAt > 160L) 0f else outLevelValue

    private fun level(pcm: ByteArray, count: Int): Float {
        var sum = 0.0
        var n = 0
        var i = 0
        while (i + 1 < count) {
            val v = ((pcm[i + 1].toInt() shl 8) or (pcm[i].toInt() and 0xFF)).toShort().toInt()
            sum += v.toDouble() * v
            n++
            i += 2
        }
        if (n == 0) return 0f
        return (kotlin.math.sqrt(sum / n) / 32768.0 * 5.0).coerceIn(0.0, 1.0).toFloat()
    }
    private var communicationGuard: CommunicationModeGuard? = null
    private var speakerRoute: CommunicationSpeakerRoute? = null

    /** Usage unique : ne démarrer qu'après permission et confirmation setupComplete. */
    @Suppress("MissingPermission")
    @Synchronized
    fun start(): Boolean {
        check(started.compareAndSet(false, true)) { "Session audio déjà démarrée" }
        if (communicationAudio && (audioManager == null || audioManager.mode != AudioManager.MODE_NORMAL)) {
            onError("Mode communication indisponible : termine l'appel ou l'autre session audio, puis réessaie.")
            return false
        }
        try {
            if (communicationAudio) {
                val manager = audioManager ?: error("Gestionnaire audio absent")
                val guard = CommunicationModeGuard(
                    read = { manager.mode }, write = { manager.mode = it },
                    normal = AudioManager.MODE_NORMAL, communication = AudioManager.MODE_IN_COMMUNICATION
                )
                communicationGuard = guard
                check(guard.enter())
            }
            var routeState = ""
            if (communicationAudio) {
                val manager = audioManager ?: error("Gestionnaire audio absent")
                select(manager, choose(manager))
                routeState = " · " + route.label
            }
            val inMin = AudioRecord.getMinBufferSize(GeminiLiveProtocol.INPUT_RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val outMin = AudioTrack.getMinBufferSize(GeminiLiveProtocol.OUTPUT_RATE,
                AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
            check(inMin > 0 && outMin > 0)
            val mic = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                GeminiLiveProtocol.INPUT_RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, max(inMin, 6400))
            record = mic
            check(mic.state == AudioRecord.STATE_INITIALIZED)
            val speaker = buildTrack(outMin)
            synchronized(outputLock) { track = speaker }
            check(speaker.state == AudioTrack.STATE_INITIALIZED)
            // Effets facultatifs : leur efficacité dépend du téléphone.
            if (AcousticEchoCanceler.isAvailable()) {
                echo = AcousticEchoCanceler.create(mic.audioSessionId)?.apply { enabled = true }
                echoState = if (echo?.enabled == true) "signalé actif" else "non activé"
            } else echoState = "non disponible"
            echoState += routeState
            if (NoiseSuppressor.isAvailable()) {
                noise = NoiseSuppressor.create(mic.audioSessionId)?.apply { enabled = true }
            }
            speaker.play()
            mic.startRecording()
            running.set(true)
            if (communicationAudio) audioManager?.registerAudioDeviceCallback(devices, routeHandler)
            thread(name = "yanis-gemini-micro", isDaemon = true) { capture(mic) }
            thread(name = "yanis-gemini-audio", isDaemon = true) { playback() }
            return true
        } catch (_: Exception) {
            stop()
            onError("Impossible de démarrer le micro ou le son de l'essai Gemini.")
            return false
        }
    }

    private fun buildTrack(outMin: Int): AudioTrack = AudioTrack.Builder()
        .setAudioAttributes(AudioAttributes.Builder()
            .setUsage(if (communicationAudio && route.kind != VoiceRoute.Kind.MEDIA) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setAudioFormat(AudioFormat.Builder().setSampleRate(GeminiLiveProtocol.OUTPUT_RATE)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
        .setBufferSizeInBytes(max(outMin, if (smoothPlayback) 19_200 else 9600))
        .setTransferMode(AudioTrack.MODE_STREAM).build().also { t ->
            if (route.kind == VoiceRoute.Kind.MEDIA) audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.firstOrNull { it.id == route.port?.id }?.let { t.setPreferredDevice(it) }
        }

    private fun choose(manager: AudioManager): VoiceRoute {
        fun ports(l: Iterable<AudioDeviceInfo>) = l.map { VoiceRoute.Port(it.id, it.type, it.productName?.toString().orEmpty()) }
        val calls = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) ports(manager.availableCommunicationDevices) else emptyList()
        return VoiceRoute.choose(ports(manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).asIterable()), calls, synchronized(refused) { refused.toSet() })
    }

    /** Demande la sortie à Android. Un appareil d'appel refusé est écarté, et le choix suivant est essayé. */
    private fun select(manager: AudioManager, first: VoiceRoute) {
        var next = first
        speakerRoute?.release(); speakerRoute = null
        if (next.kind == VoiceRoute.Kind.CALL && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val device = manager.availableCommunicationDevices.firstOrNull { it.id == next.port?.id }
            if (device != null && runCatching { manager.setCommunicationDevice(device) }.getOrDefault(false)) routed = true
            else { next.port?.let { synchronized(refused) { refused.add(it.id) } }; next = choose(manager) }
        }
        if (next.kind != VoiceRoute.Kind.CALL) {
            if (routed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) runCatching { manager.clearCommunicationDevice() }
            routed = false
            if (next.kind == VoiceRoute.Kind.SPEAKER) speakerRoute = speakerRoute(manager).also { it.enter() }
        }
        route = next
        val media = next.kind == VoiceRoute.Kind.MEDIA
        if (media && noiseGate == null) noiseGate = GeminiNoiseGate()
        noiseGate?.echoPath = media
        holdUntil = if (next.wireless) android.os.SystemClock.elapsedRealtime() + 900L else 0L
        com.yanis.arc.data.VoiceJournal.note(com.yanis.arc.data.VoiceJournal.Kind.ROUTE, next.label)
        if (next.wireless) routeHandler.postDelayed({ verifyRoute(next) }, 3_000L)
    }

    /** Le lien d'appel ne s'est pas ouvert : ne pas laisser YANIS muet. */
    private fun verifyRoute(asked: VoiceRoute) {
        if (!running.get() || route != asked || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        if (runCatching { audioManager?.communicationDevice?.id }.getOrNull() == asked.port?.id) return
        asked.port?.let { synchronized(refused) { refused.add(it.id) } }
        applyRoute()
    }

    /** Appareil relié ou parti en pleine conversation : la voix suit, sans couper la connexion. */
    @Synchronized
    private fun applyRoute() {
        val manager = audioManager ?: return
        if (!running.get()) return
        val before = route
        val next = runCatching { choose(manager) }.getOrNull() ?: return
        if (next == before) return
        select(manager, next)
        if ((before.kind == VoiceRoute.Kind.MEDIA) == (route.kind == VoiceRoute.Kind.MEDIA) && route.kind != VoiceRoute.Kind.MEDIA) return
        val fresh = runCatching {
            buildTrack(AudioTrack.getMinBufferSize(GeminiLiveProtocol.OUTPUT_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT))
                .also { check(it.state == AudioTrack.STATE_INITIALIZED); it.play() }
        }.getOrNull() ?: return
        synchronized(outputLock) {
            generation++
            accounting.reset()
            val old = track
            track = fresh
            old?.let { try { it.pause(); it.flush() } catch (_: IllegalStateException) { }; it.release() }
            outputLock.notifyAll()
        }
    }

    @Suppress("DEPRECATION")
    private fun speakerRoute(manager: AudioManager): CommunicationSpeakerRoute {
        var wasSpeakerOn = false
        return CommunicationSpeakerRoute(
            hasExternalOutput = {
                manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in EXTERNAL_OUTPUTS && Build.VERSION.SDK_INT < Build.VERSION_CODES.S }
            },
            selectSpeaker = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    manager.availableCommunicationDevices
                        .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                        ?.let { manager.setCommunicationDevice(it) } == true
                } else {
                    wasSpeakerOn = manager.isSpeakerphoneOn
                    manager.isSpeakerphoneOn = true
                    true
                }
            },
            restore = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) manager.clearCommunicationDevice()
                else manager.isSpeakerphoneOn = wasSpeakerOn
            }
        )
    }

    /** Vrai pendant une annonce du chrono de Fitness. Lu à chaque morceau : doit rester immédiat. */
    @Volatile var clock: () -> Boolean = { false }
    private var ducked = false
    @Volatile private var announceUntil = 0L
    /** Une annonce de séance vient de partir : jusqu'à son premier mot, seule une vraie voix passe, pas un bruit. */
    fun announcing() { announceUntil = android.os.SystemClock.elapsedRealtime() + 3_000L }

    /** Ne jamais appeler sur le thread audio UI pour attendre un réseau. */
    private fun capture(mic: AudioRecord) {
        val buffer = ByteArray(1280) // 40 ms, PCM 16 kHz / 16 bits / mono
        while (running.get()) {
            val count = try { mic.read(buffer, 0, buffer.size) } catch (_: Exception) { -1 }
            if (!running.get()) break
            // Le chrono parle dans le haut-parleur : ce son n'est pas la voix de Yanis. Avec un casque, le micro reste ouvert.
            if (count > 0 && route.kind != VoiceRoute.Kind.CALL && clock()) buffer.fill(0, 0, count)
            if (count > 0) micLevelValue = level(buffer, count)
            val sent = if (count > 0 && count % 2 == 0) {
                try {
                    val chunk = buffer.copyOf(count)
                    val outgoing = noiseGate?.process(chunk, speaking(), android.os.SystemClock.elapsedRealtime() < announceUntil) ?: listOf(chunk)
                    outgoing.all { send(it) }
                } catch (_: Exception) { false }
            } else false
            if (!sent) {
                fail("Le micro ou la connexion Gemini s'est interrompu.")
                break
            }
        }
    }

    /** Le Bluetooth joue avec un léger retard : l'écho dure un peu plus que la file. */
    private fun speaking(): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        if (queuedMilliseconds() > 0L) { playingUntil = now + if (route.kind == VoiceRoute.Kind.MEDIA) 500L else 0L; return true }
        return now < playingUntil
    }

    /** L'interruption invalide également un morceau déjà extrait de la file. */
    private fun playback() {
        // Évite que la lecture audio soit retardée par des tâches non interactives.
        try { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO) }
        catch (_: SecurityException) { /* Certains appareils peuvent refuser cette priorité. */ }
        while (running.get()) {
            if (android.os.SystemClock.elapsedRealtime() < holdUntil) { try { Thread.sleep(20) } catch (_: InterruptedException) { return }; continue }
            val next = synchronized(outputLock) {
                val drained = output.bytes > 0 || accounting.pendingMs(0, track?.playbackHeadPosition ?: 0) <= 20L
                if (pacer.ready(output.bytes, android.os.SystemClock.elapsedRealtime(), drained)) {
                    output.poll()?.let { accounting.beginChunk(it.size); generation to it }
                } else {
                    try { outputLock.wait(10) } catch (_: InterruptedException) { return }
                    null
                }
            }
            if (next == null) continue
            val (epoch, chunk) = next
            // YANIS parlait déjà quand le chrono annonce : sa voix passe derrière, sans rien couper.
            val low = clock()
            if (low != ducked) { ducked = low; synchronized(outputLock) { runCatching { track?.setVolume(if (low) 0.15f else 1f) } } }
            outLevelValue = level(chunk, chunk.size)
            outLevelAt = android.os.SystemClock.elapsedRealtime()
            var offset = 0
            while (running.get() && offset < chunk.size) {
                val written = synchronized(outputLock) {
                    if (generation != epoch) return@synchronized Int.MIN_VALUE
                    val count = track?.write(chunk, offset, chunk.size - offset, AudioTrack.WRITE_NON_BLOCKING) ?: -1
                    if (count > 0) accounting.wrote(count)
                    count
                }
                if (written == Int.MIN_VALUE) break
                if (written < 0) { fail("La lecture de la voix Gemini s'est interrompue."); return }
                if (written == 0) {
                    try { Thread.sleep(10) } catch (_: InterruptedException) { return }
                } else offset += written
            }
        }
    }

    enum class EnqueueResult { OK, STOPPED, INVALID_AUDIO, QUEUE_FULL }

    /** Morceaux limités à 100 ms ; file bornée en durée, pas en nombre de messages réseau. */
    fun enqueue(pcm: ByteArray): EnqueueResult {
        synchronized(outputLock) {
            // L'ordre d'arrivée = l'ordre de lecture : l'écho peut donc être calculé ici, sous le verrou.
            val shaped = if (echoEnabled && pcm.size % 2 == 0) jarvisEcho.process(pcm.copyOf()) else pcm
            val pieces = GeminiAudioChunks.split(shaped) ?: return EnqueueResult.INVALID_AUDIO
            if (!running.get()) return EnqueueResult.STOPPED
            if (!output.offer(pieces)) return EnqueueResult.QUEUE_FULL
            pacer.arrived()
            outputLock.notifyAll()
            return EnqueueResult.OK
        }
    }

    /** Fin d'arrivée du son, ou outil appelé : ce qui reste est joué sans attendre de réserve. */
    fun answerComplete() = synchronized(outputLock) { pacer.answerComplete(); outputLock.notifyAll() }

    /** Trous de lecture en pleine réponse depuis le dernier appel. */
    fun takeDips(): Int = synchronized(outputLock) { pacer.takeDips() }

    /** Estimation locale, comprend le morceau en écriture et le tampon AudioTrack Android. */
    fun queuedMilliseconds(): Long = synchronized(outputLock) {
        val head = track?.playbackHeadPosition ?: 0
        accounting.pendingMs(output.bytes, head)
    }

    /** Indicateur Android, pas une preuve que l'écho est effectivement supprimé. */
    fun echoStatus(): String = echoState

    /** Compteur Android cumulatif ; les silences peuvent aussi causer un manque de données. */
    fun platformUnderruns(): Int = synchronized(outputLock) { track?.underrunCount ?: 0 }

    fun interruptPlayback() {
        synchronized(outputLock) {
            generation++
            output.clear()
            jarvisEcho.reset()
            accounting.reset()
            pacer.reset()
            outputLock.notifyAll()
            track?.let { speaker ->
                try { speaker.pause(); speaker.flush(); if (running.get()) speaker.play() } catch (_: IllegalStateException) { }
            }
        }
    }

    @Synchronized
    fun stop() {
        running.set(false)
        synchronized(outputLock) {
            generation++
            output.clear()
            accounting.reset()
            pacer.reset()
            outputLock.notifyAll()
            track?.let { try { it.pause(); it.flush(); it.release() } catch (_: IllegalStateException) { } }
            track = null
        }
        record?.let { try { it.stop() } catch (_: IllegalStateException) { }; it.release() }
        record = null
        echo?.release(); echo = null
        noise?.release(); noise = null
        // Rendre la sortie audio avant de quitter le mode communication.
        routeHandler.removeCallbacksAndMessages(null)
        if (communicationAudio) runCatching { audioManager?.unregisterAudioDeviceCallback(devices) }
        if (routed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) runCatching { audioManager?.clearCommunicationDevice() }
        routed = false
        speakerRoute?.release()
        speakerRoute = null
        communicationGuard?.release()
        communicationGuard = null
    }

    private fun fail(message: String) {
        if (running.compareAndSet(true, false)) {
            stop()
            onError(message)
        }
    }
}

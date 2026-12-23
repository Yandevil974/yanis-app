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
    private val noiseGate = if (noiseFilter) GeminiNoiseGate() else null
    companion object {
        /** Voix « Jarvis » (écho léger) ; activée par défaut, réglable dans les réglages Gemini. */
        @Volatile var echoEnabled: Boolean = true

        val EXTERNAL_OUTPUTS = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_HEARING_AID,
            AudioDeviceInfo.TYPE_BLE_HEADSET
        )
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
                val route = speakerRoute(audioManager ?: error("Gestionnaire audio absent"))
                speakerRoute = route
                routeState = when (route.enter()) {
                    CommunicationSpeakerRoute.Result.SPEAKER -> " · sortie haut-parleur demandée"
                    CommunicationSpeakerRoute.Result.EXTERNAL -> " · sortie externe conservée"
                    CommunicationSpeakerRoute.Result.FAILED -> " · haut-parleur refusé par Android"
                }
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
            val speaker = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(if (communicationAudio) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(GeminiLiveProtocol.OUTPUT_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setBufferSizeInBytes(max(outMin, if (smoothPlayback) 19_200 else 9600))
                .setTransferMode(AudioTrack.MODE_STREAM).build()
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
            thread(name = "yanis-gemini-micro", isDaemon = true) { capture(mic) }
            thread(name = "yanis-gemini-audio", isDaemon = true) { playback() }
            return true
        } catch (_: Exception) {
            stop()
            onError("Impossible de démarrer le micro ou le son de l'essai Gemini.")
            return false
        }
    }

    @Suppress("DEPRECATION")
    private fun speakerRoute(manager: AudioManager): CommunicationSpeakerRoute {
        var wasSpeakerOn = false
        return CommunicationSpeakerRoute(
            hasExternalOutput = {
                manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in EXTERNAL_OUTPUTS }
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

    /** Ne jamais appeler sur le thread audio UI pour attendre un réseau. */
    private fun capture(mic: AudioRecord) {
        val buffer = ByteArray(1280) // 40 ms, PCM 16 kHz / 16 bits / mono
        while (running.get()) {
            val count = try { mic.read(buffer, 0, buffer.size) } catch (_: Exception) { -1 }
            if (!running.get()) break
            if (count > 0) micLevelValue = level(buffer, count)
            val sent = if (count > 0 && count % 2 == 0) {
                try {
                    val chunk = buffer.copyOf(count)
                    val outgoing = noiseGate?.process(chunk, queuedMilliseconds() > 0L) ?: listOf(chunk)
                    outgoing.all { send(it) }
                } catch (_: Exception) { false }
            } else false
            if (!sent) {
                fail("Le micro ou la connexion Gemini s'est interrompu.")
                break
            }
        }
    }

    /** L'interruption invalide également un morceau déjà extrait de la file. */
    private fun playback() {
        // Évite que la lecture audio soit retardée par des tâches non interactives.
        try { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO) }
        catch (_: SecurityException) { /* Certains appareils peuvent refuser cette priorité. */ }
        while (running.get()) {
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

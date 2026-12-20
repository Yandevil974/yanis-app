package com.yanis.arc.watch

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.yanis.arc.voice.AudioGuard
import com.yanis.arc.voice.VoiceBusy
import com.yanis.arc.voice.VoiceEngine
import com.yanis.arc.voice.WakeWordService
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * v81 — Capture vocale 1-clic déclenchée directement depuis l'Hologramme Gear S3
 * sans ouvrir le clavier Tizen ni tourner 5 crans de lunette.
 *
 * Fonctionnement honnête :
 * - Met en pause temporaire `WakeWordService` (`VoiceBusy.active = true`) pour libérer le micro ;
 * - Sur Android 14 (SDK 34), l'accès au micro est autorisé dès que YANIS est affiché à l'écran
 *   OU que le service de mot d'activation « Yanis » est actif en tâche de fond ;
 * - Option facultative pour router l'entrée vers le micro Bluetooth mains-libres (SCO) de la montre.
 */
object GearWatchVoiceCapture {

    data class ListenOutcome(
        val ok: Boolean,
        val heard: String,
        val error: String? = null
    )

    suspend fun listenOnce(context: Context): ListenOutcome {
        val appCtx = context.applicationContext
        val mainHandler = Handler(Looper.getMainLooper())

        // Laisse 180 ms à WakeWordService pour relâcher proprement son SpeechRecognizer
        VoiceBusy.active = true
        AudioGuard.capture(appCtx)
        delay(180L)

        val audioManager = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val useBtSco = GearWatchPrefs.isBtScoMicEnabled(appCtx)
        var scoStarted = false

        if (useBtSco && audioManager != null) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val scoDev = audioManager.availableCommunicationDevices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                    }
                    if (scoDev != null) {
                        audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                        scoStarted = audioManager.setCommunicationDevice(scoDev)
                    }
                } else {
                    @Suppress("DEPRECATION")
                    if (audioManager.isBluetoothScoAvailableOffCall) {
                        audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                        @Suppress("DEPRECATION")
                        audioManager.startBluetoothSco()
                        @Suppress("DEPRECATION")
                        audioManager.isBluetoothScoOn = true
                        scoStarted = true
                    }
                }
            }
            if (scoStarted) delay(450L)
        }

        return try {
            val outcome = withTimeoutOrNull(10_500L) {
                suspendCancellableCoroutine<ListenOutcome> { cont ->
                    var finished = false
                    var engineRef: VoiceEngine? = null

                    fun finish(res: ListenOutcome) {
                        if (finished) return
                        finished = true
                        mainHandler.post {
                            runCatching { engineRef?.destroy() }
                        }
                        if (cont.isActive) cont.resume(res)
                    }

                    mainHandler.post {
                        val engine = VoiceEngine(appCtx)
                        engineRef = engine
                        engine.onFinal = { text ->
                            finish(ListenOutcome(ok = true, heard = text.trim()))
                        }
                        engine.onError = { errMsg ->
                            val bgHint = if (!WakeWordService.activityVisible && !WakeWordService.running &&
                                (errMsg.contains("permission", ignoreCase = true) || errMsg.contains("microphone", ignoreCase = true))
                            ) {
                                "Android 14 bloque le micro en arrière-plan quand YANIS est fermé : laisse YANIS ouvert ou active le mot d'activation « Yanis » (sinon utilise CLAVIER MONTRE)."
                            } else {
                                errMsg
                            }
                            finish(ListenOutcome(ok = false, heard = "", error = bgHint))
                        }
                        engine.start(preferOffline = false)
                    }

                    cont.invokeOnCancellation {
                        mainHandler.post { runCatching { engineRef?.destroy() } }
                    }
                }
            }

            outcome ?: ListenOutcome(
                ok = false,
                heard = "",
                error = "Temps d'écoute écoulé sans parole détectée."
            )
        } finally {
            if (scoStarted && audioManager != null) {
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        audioManager.clearCommunicationDevice()
                    } else {
                        @Suppress("DEPRECATION")
                        audioManager.isBluetoothScoOn = false
                        @Suppress("DEPRECATION")
                        audioManager.stopBluetoothSco()
                    }
                    audioManager.mode = AudioManager.MODE_NORMAL
                }
            }
            VoiceBusy.active = false
            AudioGuard.resumeIfInterrupted(appCtx)
        }
    }
}

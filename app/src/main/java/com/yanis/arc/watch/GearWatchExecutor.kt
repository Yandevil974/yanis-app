package com.yanis.arc.watch

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.yanis.arc.YanisWidgetProvider
import com.yanis.arc.ai.AiConfigStore
import com.yanis.arc.assistant.AssistantTurn
import com.yanis.arc.assistant.YanisAssistant
import com.yanis.arc.brain.BrainEngine
import com.yanis.arc.brain.MemoryStore
import com.yanis.arc.brain.ToolBridge
import com.yanis.arc.brain.YanisBrain
import com.yanis.arc.control.AndroidController
import com.yanis.arc.data.ActivityLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.lang.ref.WeakReference
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

/**
 * Exécuteur réel des commandes venues de la Samsung Gear S3.
 *
 * v81 : génère également l'audio WAV de la vraie voix française de YANIS
 * (`TextToSpeech.synthesizeToFile` -> `GET /tts.wav`) pour que l'Hologramme
 * sur la Gear S3 parle directement par le haut-parleur de la montre !
 */
object GearWatchExecutor {

    data class WatchReply(
        val ok: Boolean,
        val spoken: String,
        val engine: String,
        val hasAudio: Boolean = false
    )

    @Volatile
    private var liveAssistantRef: WeakReference<YanisAssistant>? = null

    @Volatile
    var latestTtsWav: ByteArray? = null
        private set

    fun attach(assistant: YanisAssistant) {
        liveAssistantRef = WeakReference(assistant)
    }

    fun detach(assistant: YanisAssistant) {
        val current = liveAssistantRef?.get()
        if (current === assistant) {
            liveAssistantRef = null
        }
    }

    suspend fun execute(context: Context, rawText: String, sourceLabel: String): WatchReply =
        withContext(Dispatchers.IO) {
            val appCtx = context.applicationContext
            val clean = rawText.trim()
            if (clean.isEmpty()) {
                return@withContext WatchReply(
                    ok = false,
                    spoken = "Je n'ai reçu aucun texte depuis la montre.",
                    engine = BrainEngine.LOCAL.label,
                    hasAudio = false
                )
            }

            val controller = AndroidController(appCtx)
            val memory = MemoryStore(appCtx)
            val bridge = ToolBridge(controller, memory, appCtx)

            // Voix Gemini d'abord (mêmes sécurités, outils limités). Sinon, ancien cerveau ci-dessous.
            val gemini = runCatching { viaGemini(appCtx, bridge, clean) }.getOrNull()
            if (gemini != null) {
                GearWatchPrefs.recordExchange(appCtx, sourceLabel, clean, gemini.text)
                ActivityLog.record(appCtx, "watch_$sourceLabel", "$clean → ${gemini.text}", true)
                if (gemini.wav != null) latestTtsWav = gemini.wav
                val liveNow = liveAssistantRef?.get()
                if (liveNow != null) withContext(Dispatchers.Main) {
                    runCatching {
                        liveNow.turns.add(AssistantTurn("vous", "⌚ $clean"))
                        liveNow.turns.add(AssistantTurn("yanis", gemini.text, true))
                    }
                }
                return@withContext WatchReply(true, gemini.text, "GEMINI LIVE", gemini.wav != null)
            }

            val brain = YanisBrain(appCtx, bridge, controller, watch = true)
            val settings = AiConfigStore.load(appCtx)

            val result = runCatching {
                brain.handle(clean, settings)
            }.getOrElse { err ->
                val msg = "Erreur lors du traitement de la demande montre : ${err.message ?: err.javaClass.simpleName}"
                GearWatchPrefs.recordExchange(appCtx, sourceLabel, clean, msg)
                ActivityLog.record(appCtx, "watch_$sourceLabel", msg, false)
                return@withContext WatchReply(false, msg, BrainEngine.LOCAL.label, false)
            }

            val allActionsOk = result.actions.all { it.ok }
            val spoken = result.spoken.ifBlank { "Commande traitée." }

            GearWatchPrefs.recordExchange(appCtx, sourceLabel, clean, spoken)
            ActivityLog.record(appCtx, "watch_$sourceLabel", "$clean → $spoken", allActionsOk)
            YanisWidgetProvider.refreshAll(appCtx)

            val live = liveAssistantRef?.get()
            if (live != null) {
                withContext(Dispatchers.Main) {
                    runCatching {
                        live.turns.add(AssistantTurn("vous", "⌚ $clean"))
                        live.turns.add(AssistantTurn("yanis", spoken, allActionsOk))
                    }
                }
            }

            // Synthétise la réponse en WAV pour le haut-parleur de la Gear S3 (/tts.wav)
            val wavBytes = synthesizeToWav(appCtx, spoken)
            if (wavBytes != null && wavBytes.size > 64) {
                latestTtsWav = wavBytes
            }

            // Optionnel : parler aussi sur le haut-parleur du Z Fold 5
            if (GearWatchPrefs.isSpeakOnPhoneEnabled(appCtx)) {
                speakOnceOnPhone(appCtx, spoken)
            }

            WatchReply(
                ok = allActionsOk,
                spoken = spoken,
                engine = result.engine.label,
                hasAudio = (wavBytes != null && wavBytes.size > 64)
            )
        }

    /** Réponse Gemini à une demande de la montre, ou null (pas de clé, échec) pour retomber sur l'ancien cerveau. */
    private fun viaGemini(appCtx: Context, bridge: ToolBridge, text: String): WatchReply2? {
        val key = com.yanis.arc.voice.gemini.GeminiRelayStore.loadApiKey(appCtx) ?: return null
        val ui = appCtx.getSharedPreferences("yanis_gemini_ui", Context.MODE_PRIVATE)
        val model = com.yanis.arc.voice.gemini.GeminiModels.selected(appCtx)
        val host = com.yanis.arc.voice.gemini.AndroidGeminiToolHost(appCtx, bridge)
        val r = com.yanis.arc.voice.gemini.GeminiWatchTurn(host)
            .run(key, model, "Charon", text, ui.getBoolean("echo", true))
        if (!r.ok) return null
        val spoken = r.text.ifBlank { "C'est fait." }
        // Même fil et même portrait que sur le téléphone : la suite peut se faire ici ou là.
        runCatching { com.yanis.arc.data.ConversationLog.record(appCtx, text, spoken, r.hidden, gemini = true, place = com.yanis.arc.data.ConversationLog.WATCH) }
        if (!r.hidden) runCatching { host.told(text); host.toldLast() }
        return WatchReply2(spoken, r.wav)
    }

    private class WatchReply2(val text: String, val wav: ByteArray?)

    private suspend fun synthesizeToWav(appCtx: Context, text: String): ByteArray? {
        val trimmed = text.trim().take(600)
        if (trimmed.isEmpty()) return null
        val outFile = File(appCtx.cacheDir, "yanis_watch_reply_${UUID.randomUUID().toString().take(8)}.wav")
        return try {
            val ok = withTimeoutOrNull(4_200L) {
                suspendCancellableCoroutine<Boolean> { cont ->
                    var done = false
                    fun finish(success: Boolean, tts: TextToSpeech?) {
                        if (done) return
                        done = true
                        runCatching { tts?.shutdown() }
                        if (cont.isActive) cont.resume(success)
                    }

                    Handler(Looper.getMainLooper()).post {
                        var ttsRef: TextToSpeech? = null
                        ttsRef = TextToSpeech(appCtx) { status ->
                            val tts = ttsRef
                            if (tts == null || status != TextToSpeech.SUCCESS) {
                                finish(false, tts)
                                return@TextToSpeech
                            }
                            runCatching { tts.language = Locale.FRANCE }
                            val uttId = "watch_wav_${System.nanoTime()}"
                            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                                override fun onStart(utteranceId: String?) {}
                                override fun onDone(utteranceId: String?) {
                                    finish(true, tts)
                                }
                                @Deprecated("Deprecated in Java")
                                override fun onError(utteranceId: String?) {
                                    finish(false, tts)
                                }
                                override fun onError(utteranceId: String?, errorCode: Int) {
                                    finish(false, tts)
                                }
                            })
                            val rc = tts.synthesizeToFile(trimmed, Bundle(), outFile, uttId)
                            if (rc != TextToSpeech.SUCCESS) {
                                finish(false, tts)
                            }
                        }
                    }
                }
            } ?: false

            if (ok && outFile.exists() && outFile.length() > 64L) {
                outFile.readBytes()
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { outFile.delete() }
        }
    }

    private fun speakOnceOnPhone(appCtx: Context, text: String) {
        Handler(Looper.getMainLooper()).post {
            var ttsRef: TextToSpeech? = null
            ttsRef = TextToSpeech(appCtx) { status ->
                val tts = ttsRef ?: return@TextToSpeech
                if (status == TextToSpeech.SUCCESS) {
                    tts.language = Locale.FRANCE
                    tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {}
                        override fun onDone(utteranceId: String?) {
                            runCatching { tts.shutdown() }
                        }
                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            runCatching { tts.shutdown() }
                        }
                    })
                    tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "yanis_watch_tts")
                } else {
                    runCatching { tts.shutdown() }
                }
            }
        }
    }
}

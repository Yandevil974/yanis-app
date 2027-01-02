package com.yanis.arc.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Reconnaissance vocale en français, via le service de reconnaissance du
 * téléphone (Google / Samsung). Aucun service externe propre à YANIS.
 *
 * Contraintes Android assumées :
 *  - le microphone exige la permission RECORD_AUDIO (demandée au premier usage) ;
 *  - une session d'écoute dure quelques secondes : ce n'est pas une écoute
 *    permanente. Le mode « mot d'activation » est expliqué dans les réglages ;
 *  - tous les appels se font sur le thread principal (exigence d'Android).
 */
class VoiceEngine(private val context: Context) {

    var onReadyForSpeech: (() -> Unit)? = null
    var onSpeechEnd: (() -> Unit)? = null
    var onPartial: ((String) -> Unit)? = null
    var onFinal: ((String) -> Unit)? = null
    var onLevel: ((Float) -> Unit)? = null
    var onError: ((String) -> Unit)? = null
    var onEnd: (() -> Unit)? = null

    private var recognizer: SpeechRecognizer? = null
    private var listening = false

    val isListening: Boolean get() = listening

    fun isAvailable(): Boolean = try {
        SpeechRecognizer.isRecognitionAvailable(context)
    } catch (_: Exception) {
        false
    }

    /** Vrai si un moteur de reconnaissance est installé sur l'appareil. */
    fun hasFrenchEngine(): Boolean = try {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        context.packageManager.queryIntentActivities(intent, 0).isNotEmpty()
    } catch (_: Exception) {
        false
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            onReadyForSpeech?.invoke()
        }

        override fun onBeginningOfSpeech() {}

        override fun onRmsChanged(rmsdB: Float) {
            // rmsdB va environ de -2 à 10 : on normalise pour l'animation.
            val level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            onLevel?.invoke(level)
        }

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            listening = false
            onSpeechEnd?.invoke()
        }

        override fun onError(error: Int) {
            listening = false
            onError?.invoke(describe(error))
        }

        override fun onResults(results: Bundle?) {
            listening = false
            val text = firstResult(results)
            if (text.isNullOrBlank()) {
                onError?.invoke("Je n'ai rien entendu.")
            } else {
                onFinal?.invoke(text)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val text = firstResult(partialResults)
            if (!text.isNullOrBlank()) onPartial?.invoke(text)
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private fun firstResult(bundle: Bundle?): String? {
        val list = bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        return list?.firstOrNull()?.trim()
    }

    private fun describe(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_AUDIO -> "Problème d'accès au microphone."
        SpeechRecognizer.ERROR_CLIENT -> "Écoute interrompue."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
            "Je n'ai pas la permission du microphone."
        SpeechRecognizer.ERROR_NETWORK -> "La reconnaissance a besoin du réseau et il est indisponible."
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "La reconnaissance a expiré."
        SpeechRecognizer.ERROR_NO_MATCH -> "Je n'ai pas compris."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
            "Le service de reconnaissance est occupé, réessayez dans un instant."
        SpeechRecognizer.ERROR_SERVER -> "Le service de reconnaissance a refusé la demande."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Je n'ai rien entendu."
        else -> "Erreur de reconnaissance vocale."
    }

    fun start(preferOffline: Boolean = false, allowLongerPauses: Boolean = false) {
        if (!isAvailable()) {
            onError?.invoke(
                "Aucun service de reconnaissance vocale n'est installé. " +
                        "Installez « Google » ou « Reconnaissance vocale Google », ou utilisez le clavier."
            )
            return
        }
        if (listening) cancel()

        val engine = recognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also {
            it.setRecognitionListener(listener)
            recognizer = it
        }

        val pauseHints = RecognitionPauseHints.forTrial(allowLongerPauses)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-FR")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "fr-FR")
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            // Il s'agit de demandes au moteur : certains services ignorent ces indications.
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, pauseHints.completeMs)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, pauseHints.possibleMs)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, pauseHints.minimumMs)
            if (preferOffline && Build.VERSION.SDK_INT >= 23) {
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            }
        }

        try {
            listening = true
            engine.startListening(intent)
        } catch (e: Exception) {
            listening = false
            onError?.invoke("Je n'ai pas pu démarrer l'écoute : ${e.message}")
        }
    }

    fun stop() {
        try {
            recognizer?.stopListening()
        } catch (_: Exception) {
        }
        listening = false
    }

    fun cancel() {
        try {
            recognizer?.cancel()
        } catch (_: Exception) {
        }
        listening = false
        onEnd?.invoke()
    }

    fun destroy() {
        try {
            recognizer?.destroy()
        } catch (_: Exception) {
        }
        recognizer = null
        listening = false
    }
}

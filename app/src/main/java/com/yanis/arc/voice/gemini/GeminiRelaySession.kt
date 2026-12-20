package com.yanis.arc.voice.gemini

import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Obtention du jeton puis session vocale ; le cycle de vie UI doit appeler stop(). */
class GeminiRelaySession(
    private val scope: CoroutineScope,
    private val onState: (String, String?) -> Unit
) {
    private var generation = 0L
    private var tokenJob: Job? = null
    private var busy = false
    private val session = GeminiLiveSession { state, message ->
        if (state == GeminiLiveSession.State.IDLE || state == GeminiLiveSession.State.ERROR) busy = false
        onState(state.name, message)
    }

    /** À utiliser au premier plan, après permission micro et arrêt des autres moteurs vocaux. */
    fun start(endpoint: String, deviceToken: String, model: String, voice: String) {
        requireMain()
        check(!busy) { "Session déjà en cours" }
        busy = true
        val id = ++generation
        tokenJob = scope.launch(Dispatchers.Main.immediate) {
            onState("TOKEN", null)
            if (id != generation) return@launch
            val token = withContext(Dispatchers.IO) { GeminiTokenClient().obtain(endpoint, deviceToken) }
            if (id != generation) return@launch
            if (token == null) {
                busy = false
                onState("ERROR", "Le relais n'a pas fourni de jeton. Vérifie son adresse, son secret et sa configuration.")
            } else {
                session.start(token, model, voice)
            }
        }
    }

    /** Une requête réseau déjà envoyée peut finir côté relais mais ne démarre pas le micro. */
    fun stop() {
        requireMain()
        generation++
        busy = false
        tokenJob?.cancel()
        tokenJob = null
        session.stop()
    }

    private fun requireMain() {
        check(Looper.myLooper() == Looper.getMainLooper()) { "Contrôle requis sur le thread principal" }
    }
}

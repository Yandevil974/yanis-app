package com.yanis.arc.voice.gemini

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.util.concurrent.TimeUnit

/** Connexion isolée : le fournisseur du jeton et le cycle de vie UI restent à raccorder. */
class GeminiLiveConnection(
    private val listener: Listener,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        // Sans ce contrôle, une connexion morte (changement Wi-Fi/5G) restait muette sans jamais être détectée.
        .pingInterval(20, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false)
        .build()
) {
    interface Listener {
        fun onReady()
        fun onEvent(event: GeminiLiveProtocol.Event)
        /** Texte volontairement générique : une exception peut contenir une URL avec jeton. */
        fun onClosed(message: String)
        /** [retryable] : coupure côté serveur ou réseau, pas un refus de configuration ou de clé. */
        fun onClosed(message: String, retryable: Boolean) = onClosed(message)
    }

    companion object {
        internal fun failureMessage(httpCode: Int?): String = when (httpCode) {
            400 -> "Google a refusé la configuration (HTTP 400). Vérifiez le modèle et la voix."
            401, 403 -> "Google a refusé l'accès (HTTP $httpCode). Vérifiez votre clé et l'accès à Gemini Live dans votre compte."
            404 -> "Service ou modèle Gemini introuvable (HTTP 404). Vérifiez le modèle choisi."
            429 -> "Limite d'utilisation Google atteinte (HTTP 429). Vérifiez les quotas de votre compte."
            500, 502, 503, 504 -> "Service Google momentanément indisponible (HTTP $httpCode)."
            else -> "Connexion Gemini impossible ou interrompue. Vérifiez le réseau et la configuration."
        }
        internal fun closeMessage(code: Int): String = when (code) {
            1008 -> "Google a refusé la session (code 1008). Le modèle, la clé, la voix ou le quota peuvent être en cause."
            1011 -> "Google a interrompu la session (code 1011). Réessayez plus tard."
            else -> "Session Gemini fermée (code $code)."
        }
        internal fun endpoint(secret: String, direct: Boolean): okhttp3.HttpUrl {
            require(secret.isNotBlank())
            val method = if (direct) "BidiGenerateContent" else "BidiGenerateContentConstrained"
            val parameter = if (direct) "key" else "access_token"
            return "https://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.$method"
                .toHttpUrl().newBuilder().addQueryParameter(parameter, secret).build()
        }
    }

    private val lock = Any()
    private var socket: WebSocket? = null
    private var active = false
    private var ready = false
    private var generation = 0L

    /** Le jeton temporaire ne doit jamais être journalisé ni persisté. */
    fun connect(token: String, model: String, voice: String) = connectInternal(token, model, voice, false, false)

    /** La clé personnelle n'est envoyée qu'à Google via TLS. Ne jamais journaliser l'URL. */
    fun connectDirect(
        apiKey: String, model: String, voice: String, reduceFalseInterruptions: Boolean = false,
        tools: org.json.JSONArray? = null, instruction: String? = null,
        sessionExtras: Boolean = false, resumptionHandle: String? = null, outputTranscript: Boolean = false
    ) = connectInternal(apiKey, model, voice, true, reduceFalseInterruptions, tools, instruction, sessionExtras, resumptionHandle, outputTranscript)

    private fun connectInternal(
        secret: String, model: String, voice: String, direct: Boolean, reduceFalseInterruptions: Boolean,
        tools: org.json.JSONArray? = null, instruction: String? = null,
        sessionExtras: Boolean = false, resumptionHandle: String? = null, outputTranscript: Boolean = false
    ) {
        require(secret.isNotBlank())
        val setup = GeminiLiveProtocol.setup(model, voice, reduceFalseInterruptions, tools, instruction, sessionExtras, resumptionHandle, outputTranscript)
        val url = endpoint(secret, direct)
        val id: Long
        synchronized(lock) {
            check(!active) { "Une session est déjà active" }
            active = true
            ready = false
            id = ++generation
            // Créer sous le verrou empêche stop() de perdre le socket naissant.
            socket = client.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    if (!isCurrent(id)) { webSocket.cancel(); return }
                    if (!webSocket.send(setup)) finish(id, "Connexion Gemini interrompue.")
                }
                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    // Google peut envoyer le JSON sous forme de trame binaire UTF-8.
                    onMessage(webSocket, bytes.utf8())
                }
                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (!isCurrent(id)) return
                    val event = try { GeminiLiveProtocol.parse(text) } catch (_: Exception) {
                        finish(id, "Réponse Gemini non reconnue."); return
                    }
                    if (event.goAway) { finish(id, "Session Gemini arrivée à expiration.", retryable = true); return }
                    if (event.setupComplete) {
                        synchronized(lock) { if (active && generation == id) ready = true else return }
                        listener.onReady()
                    }
                    if (isCurrent(id)) listener.onEvent(event)
                }
                // Le serveur peut fermer sans que l'application ait initié la fermeture.
                // Ne jamais afficher `reason` ou l'exception : ils pourraient contenir la clé.
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    finish(id, closeMessage(code), retryable = code == 1011)
                }
                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    finish(id, closeMessage(code), retryable = code == 1011)
                }
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    finish(id, failureMessage(response?.code), retryable = response == null)
                }
            })
        }
    }

    /** Refuse tout audio avant confirmation de la configuration. */
    fun sendAudio(pcm: ByteArray): Boolean {
        val message = GeminiLiveProtocol.audio(pcm)
        return synchronized(lock) {
            val current = socket
            // Ne jamais accumuler du son ancien si le réseau ralentit.
            if (active && ready && current != null && current.queueSize() < 128_000) current.send(message) else false
        }
    }

    fun sendImage(jpeg: ByteArray): Boolean = synchronized(lock) {
        val current = socket
        if (active && ready && current != null) current.send(GeminiLiveProtocol.image(jpeg)) else false
    }

    fun sendText(text: String, answer: Boolean = true): Boolean = synchronized(lock) {
        val current = socket
        if (active && ready && current != null) current.send(GeminiLiveProtocol.clientText(text, answer)) else false
    }

    fun sendToolResponse(message: String): Boolean = synchronized(lock) {
        val current = socket
        if (active && ready && current != null) current.send(message) else false
    }

    fun stop() {
        val old = synchronized(lock) {
            active = false
            ready = false
            generation++
            socket.also { socket = null }
        }
        old?.close(1000, "")
    }

    private fun isCurrent(id: Long): Boolean = synchronized(lock) { active && generation == id }

    private fun finish(id: Long, message: String, retryable: Boolean = false) {
        val old = synchronized(lock) {
            if (!active || generation != id) return
            active = false
            ready = false
            generation++
            socket.also { socket = null }
        }
        old?.cancel()
        listener.onClosed(message, retryable)
    }
}

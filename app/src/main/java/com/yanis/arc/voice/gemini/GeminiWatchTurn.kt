package com.yanis.arc.voice.gemini

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Une demande venue de la montre : le texte est envoyé à Gemini Live, la réponse revient en audio (WAV) et en texte.
 * Aucun micro ni haut-parleur du téléphone. Seuls les outils sans danger sont permis depuis la montre ;
 * tout ce qui envoie, appelle, clique ou lit l'écran est refusé (à demander sur le téléphone).
 */
class GeminiWatchTurn(private val host: GeminiToolHost) {
    data class Result(val ok: Boolean, val text: String, val wav: ByteArray?, val error: String? = null, val hidden: Boolean = false)

    companion object {
        /** Outils permis depuis la montre. Tout le reste est refusé. */
        val allowed = setOf(
            GeminiTools.WEB_SEARCH, GeminiTools.REMIND_AT, GeminiTools.REMIND_IN, GeminiTools.LIST_REMINDERS,
            GeminiTools.LIST_MEMORY, GeminiTools.NEXT_EVENTS, GeminiTools.MEDIA_CONTROL, GeminiTools.SET_VOLUME,
            GeminiTools.FLASHLIGHT, GeminiTools.SET_TIMER, GeminiTools.PHONE_STATUS, GeminiTools.READ_NOTIFICATIONS,
            GeminiTools.MORNING_BRIEF, GeminiTools.HANDISPORT_QUERY,
            GeminiTools.SPORT_STATUS, GeminiTools.AGENDA_FREE, GeminiTools.MEAL_PLAN, GeminiTools.LEAVE_BY,
            GeminiTools.MODE_DO, GeminiTools.ALERT_DO
        )
        const val REFUSAL = "Action refusée depuis la montre : elle n'est faisable que sur le téléphone. Dis-le simplement à l'utilisateur."
        const val INSTRUCTION_SUFFIX =
            " Cette demande vient de la montre de l'utilisateur : réponds en une ou deux phrases courtes. Tu n'as pas le droit d'envoyer un message, " +
                "d'appeler, de répondre à une notification, d'agir sur l'écran, d'ouvrir une application ni de regarder avec la caméra depuis la montre : " +
                "dis alors qu'il faut le demander sur le téléphone."

        fun wav(pcm: ByteArray, rate: Int = GeminiLiveProtocol.OUTPUT_RATE): ByteArray {
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            header.put("RIFF".toByteArray()).putInt(36 + pcm.size).put("WAVE".toByteArray())
                .put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2)
                .putShort(2).putShort(16).put("data".toByteArray()).putInt(pcm.size)
            return header.array() + pcm
        }
    }

    /** Bloquant : à appeler hors du fil principal. */
    fun run(apiKey: String, model: String, voice: String, text: String, echo: Boolean, timeoutMs: Long = 35_000L): Result {
        val pcm = ByteArrayOutputStream()
        val said = StringBuilder()
        val done = CountDownLatch(1)
        val lock = Any()
        var error: String? = null
        var sawAudioOrText = false
        var pendingTools = 0
        var hidden = false
        val executor = Executors.newSingleThreadExecutor()
        val shaper = if (echo) JarvisEcho() else null
        lateinit var connection: GeminiLiveConnection
        connection = GeminiLiveConnection(object : GeminiLiveConnection.Listener {
            override fun onReady() { connection.sendText(text) }
            override fun onEvent(event: GeminiLiveProtocol.Event) {
                synchronized(lock) {
                    for (chunk in event.audio) {
                        sawAudioOrText = true
                        pcm.write(shaper?.process(chunk.copyOf()) ?: chunk)
                    }
                    if (event.outputText.isNotEmpty()) { sawAudioOrText = true; said.append(event.outputText) }
                }
                for (call in event.toolCalls) {
                    synchronized(lock) { pendingTools++ }
                    executor.execute {
                        val real = GeminiTools.resolve(call.name, call.args)
                        val outcome = if (real.name !in allowed && real.error == null) GeminiToolHost.Outcome(false, REFUSAL)
                        else if (real.error != null) GeminiToolHost.Outcome(false, real.error)
                        else try {
                            if (real.name in com.yanis.arc.data.ConversationLog.privateTools) synchronized(lock) { hidden = true }
                            host.execute(real.name, real.args)
                        } catch (_: Exception) { GeminiToolHost.Outcome(false, "L'action a échoué.") }
                        connection.sendToolResponse(GeminiLiveProtocol.toolResponse(call.id, call.name, outcome.ok, if (outcome.ok) PlainNotes.of(outcome.message) else outcome.message))
                        synchronized(lock) { pendingTools-- }
                    }
                }
                if (event.turnComplete) {
                    val finished = synchronized(lock) { pendingTools == 0 && sawAudioOrText }
                    if (finished) done.countDown()
                }
            }
            override fun onClosed(message: String) { synchronized(lock) { if (error == null) error = message }; done.countDown() }
        })
        try {
            connection.connectDirect(
                apiKey, model, voice, false, GeminiTools.declarations(allowed),
                GeminiTools.instruction(java.time.ZonedDateTime.now(), host.memoryNotes(), host.recentTalk(), GeminiModels.label(model)) + INSTRUCTION_SUFFIX,
                false, null, true
            )
            done.await(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (e: Exception) {
            error = "Impossible de préparer la connexion Gemini."
        } finally {
            runCatching { connection.stop() }
            executor.shutdownNow()
        }
        val audio = synchronized(lock) { pcm.toByteArray() }
        val spoken = synchronized(lock) { said.toString().trim() }
        val failure = synchronized(lock) { error }
        if (audio.isEmpty() && spoken.isEmpty()) return Result(false, "", null, failure ?: "Gemini n'a pas répondu à temps.")
        return Result(true, spoken, if (audio.size > 64) wav(audio) else null, hidden = synchronized(lock) { hidden })
    }
}

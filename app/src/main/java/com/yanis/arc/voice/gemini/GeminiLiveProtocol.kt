package com.yanis.arc.voice.gemini

import java.util.Base64
import org.json.JSONArray
import org.json.JSONObject

/** Messages Gemini Live uniquement : aucune connexion, clé, micro ou action Android ici. */
object GeminiLiveProtocol {
    const val INPUT_RATE = 16_000
    const val OUTPUT_RATE = 24_000
    /** Joint à chaque résultat : sans cela, la voix lit la note du téléphone mot pour mot. */
    const val RAW = "notes, pas une réplique : garde chiffres et noms, change les mots"

    fun setup(
        model: String, voice: String, reduceFalseInterruptions: Boolean = false,
        tools: JSONArray? = null, instruction: String? = null,
        sessionExtras: Boolean = false, resumptionHandle: String? = null, outputTranscript: Boolean = false
    ): String {
        require(model.isNotBlank() && voice.isNotBlank())
        val modelName = if (model.startsWith("models/")) model else "models/$model"
        require(!reduceFalseInterruptions || modelName == "models/gemini-2.5-flash-native-audio-preview-12-2025")
        val generation = JSONObject()
                .put("responseModalities", JSONArray().put("AUDIO"))
                .put("speechConfig", JSONObject().put("voiceConfig", JSONObject()
                    .put("prebuiltVoiceConfig", JSONObject().put("voiceName", voice))))
        // Gemini 2.5 réfléchit par défaut avant de répondre : désactivé pour réduire le délai.
        if (modelName.startsWith("models/gemini-2.5-")) {
            generation.put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
        }
        val setup = JSONObject()
            .put("model", modelName)
            .put("generationConfig", generation)
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(
                JSONObject().put("text", instruction ?: "Tu es YANIS, un assistant qui répond naturellement en français. Ne prétends pas avoir effectué une action que tu ne peux pas vérifier.")
            )))
        if (sessionExtras) {
            // Sessions longues et reprise après coupure serveur (champs décrits par Google, à vérifier sur le Fold).
            setup.put("contextWindowCompression", JSONObject().put("slidingWindow", JSONObject()))
            setup.put("sessionResumption", JSONObject().also { if (!resumptionHandle.isNullOrBlank()) it.put("handle", resumptionHandle) })
            // Transcription de ce que dit l'utilisateur : le téléphone vérifie lui-même les « oui » des actions sensibles.
            setup.put("inputAudioTranscription", JSONObject())
        }
        // Texte de ce que dit YANIS : sert à écrire la réponse sur la carte de la montre.
        if (outputTranscript) setup.put("outputAudioTranscription", JSONObject())
        // Gemini 4 lance les outils sans attendre par défaut : YANIS a besoin du résultat avant de parler.
        if (tools != null && GeminiModels.isFour(modelName)) for (i in 0 until tools.length()) tools.getJSONObject(i).put("behavior", "BLOCKING")
        if (tools != null) setup.put("tools", JSONArray().put(JSONObject().put("functionDeclarations", tools)))
        // Détection de fin de parole plus rapide pour réduire l'attente avant la réponse (500 ms de silence).
        // La VAD automatique reste active : une parole détectée peut toujours interrompre.
        val vad = JSONObject()
            .put("endOfSpeechSensitivity", "END_SENSITIVITY_HIGH")
            .put("silenceDurationMs", 500)
        if (reduceFalseInterruptions) vad.put("startOfSpeechSensitivity", "START_SENSITIVITY_LOW")
        setup.put("realtimeInputConfig", JSONObject().put("automaticActivityDetection", vad))
        return JSONObject().put("setup", setup).toString()
    }

    /** Audio PCM mono 16 bits little-endian, déjà capturé à 16 kHz. */
    fun audio(pcm: ByteArray): String {
        require(pcm.isNotEmpty() && pcm.size % 2 == 0)
        return JSONObject().put("realtimeInput", JSONObject().put("audio", JSONObject()
            .put("mimeType", "audio/pcm;rate=$INPUT_RATE")
            .put("data", Base64.getEncoder().encodeToString(pcm)))).toString()
    }

    /** Image fixe (JPEG) envoyée à la voix : photo de l'appareil ou capture d'écran, une seule fois. */
    fun image(jpeg: ByteArray): String = JSONObject().put("realtimeInput", JSONObject().put("video", JSONObject()
        .put("mimeType", "image/jpeg")
        .put("data", Base64.getEncoder().encodeToString(jpeg)))).toString()

    /** Un tour de texte envoyé par le téléphone (jamais par l'écran) : Gemini y répond à voix haute, sauf si [answer] est faux (ajout au fil). */
    fun clientText(text: String, answer: Boolean = true): String = JSONObject().put("clientContent", JSONObject()
        .put("turns", JSONArray().put(JSONObject().put("role", "user")
            .put("parts", JSONArray().put(JSONObject().put("text", text)))))
        .put("turnComplete", answer)).toString()

    fun audioStreamEnd(): String = JSONObject().put("realtimeInput", JSONObject().put("audioStreamEnd", true)).toString()

    fun toolResponse(id: String, name: String, ok: Boolean, message: String): String =
        JSONObject().put("toolResponse", JSONObject().put("functionResponses", JSONArray().put(
            JSONObject().put("id", id).put("name", name)
                .put("response", JSONObject().put("ok", ok).put("result", message).put("usage", RAW))
        ))).toString()

    /** Un message peut contenir plusieurs morceaux audio et un signal d'interruption. */
    fun parse(message: String): Event {
        val root = JSONObject(message)
        val content = root.optJSONObject("serverContent")
        val parts = content?.optJSONObject("modelTurn")?.optJSONArray("parts")
        val audio = mutableListOf<ByteArray>()
        if (parts != null) for (i in 0 until parts.length()) {
            val inline = parts.optJSONObject(i)?.optJSONObject("inlineData") ?: continue
            val mime = inline.optString("mimeType")
            if (mime.startsWith("audio/pcm") && inline.has("data")) {
                audio.add(Base64.getDecoder().decode(inline.getString("data")))
            }
        }
        val heardText = content?.optJSONObject("inputTranscription")?.optString("text").orEmpty()
        val saidText = content?.optJSONObject("outputTranscription")?.optString("text").orEmpty()
        val update = root.optJSONObject("sessionResumptionUpdate")
        val handle = if (update?.optBoolean("resumable", false) == true) update.optString("newHandle").takeIf { it.isNotBlank() } else null
        val calls = mutableListOf<ToolCall>()
        val functionCalls = root.optJSONObject("toolCall")?.optJSONArray("functionCalls")
        if (functionCalls != null) for (i in 0 until functionCalls.length()) {
            val call = functionCalls.optJSONObject(i) ?: continue
            calls.add(ToolCall(call.optString("id"), call.optString("name"), call.optJSONObject("args") ?: JSONObject()))
        }
        val ids = root.optJSONObject("toolCallCancellation")?.optJSONArray("ids")
        val cancelled = if (ids == null) emptyList() else (0 until ids.length()).map { ids.optString(it) }
        return Event(
            setupComplete = root.has("setupComplete"),
            interrupted = content?.optBoolean("interrupted", false) == true,
            turnComplete = content?.optBoolean("turnComplete", false) == true,
            goAway = root.has("goAway"),
            audio = audio,
            toolCalls = calls,
            cancelledToolCalls = cancelled,
            resumptionHandle = handle,
            inputText = heardText,
            outputText = saidText,
            generationComplete = content?.optBoolean("generationComplete", false) == true
        )
    }

    data class Event(
        val setupComplete: Boolean,
        val interrupted: Boolean,
        val turnComplete: Boolean,
        val goAway: Boolean,
        val audio: List<ByteArray>,
        val toolCalls: List<ToolCall> = emptyList(),
        val cancelledToolCalls: List<String> = emptyList(),
        val resumptionHandle: String? = null,
        val inputText: String = "",
        val outputText: String = "",
        /** Tout le son de la réponse est arrivé (la lecture, elle, continue). */
        val generationComplete: Boolean = false
    )

    data class ToolCall(val id: String, val name: String, val args: JSONObject)
}

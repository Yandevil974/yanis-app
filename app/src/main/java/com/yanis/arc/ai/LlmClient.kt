package com.yanis.arc.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/** Un message de la conversation, au format « chat completions ». */
data class ChatMsg(
    val role: String,               // "system" | "user" | "assistant" | "tool"
    val content: String,
    val toolCalls: List<ToolCall>? = null,
    val toolCallId: String? = null
)

data class ToolCall(
    val id: String,
    val name: String,
    val arguments: JSONObject
)

data class LlmReply(
    val content: String,
    val toolCalls: List<ToolCall>,
    val finishReason: String
)

sealed class LlmOutcome {
    data class Ok(val reply: LlmReply) : LlmOutcome()
    data class Failure(val message: String, val technical: String, val httpCode: Int = 0) : LlmOutcome()
}

private const val ANDROID_BROWSER_UA =
    "Mozilla/5.0 (Linux; Android 14; SM-F946B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

/**
 * Client HTTP minimal, compatible avec l'API « chat completions » d'OpenAI / Groq / OpenRouter.
 *
 * v83 :
 *  - En-tête `User-Agent` navigateur Android explicite (évite le blocage Cloudflare 403 / 1010
 *    sur `Dalvik/2.1.0` devant `api.groq.com` et `openrouter.ai`).
 *  - Nettoyage automatique des blocs `<think>…</think>` des modèles Qwen3 / raisonnement.
 *  - Remontée fidèle du code HTTP et du message exact du fournisseur.
 */
class OpenAiCompatClient(
    private val baseUrl: String,
    private val apiKey: String?,
    private val model: String,
    private val temperature: Double,
    private val maxTokens: Int
) {

    private fun endpoint(): String {
        val base = baseUrl.trim().trimEnd('/')
        if (base.endsWith("/chat/completions")) return base
        return "$base/chat/completions"
    }

    suspend fun chat(messages: List<ChatMsg>, tools: JSONArray?): LlmOutcome =
        withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                val urlStr = endpoint()
                val isGroq = urlStr.contains("groq.com", ignoreCase = true)
                val isOpenRouter = urlStr.contains("openrouter.ai", ignoreCase = true)
                val cleanModel = model.trim()
                val cleanKey = apiKey?.let { SecureStore.sanitize(it) }

                val effectiveMaxTokens = if (cleanModel.contains("qwen", ignoreCase = true)) {
                    if (tools != null && tools.length() > 0) maxOf(maxTokens, 1536) else maxOf(maxTokens, 900)
                } else {
                    maxTokens
                }

                val payload = JSONObject()
                    .put("model", cleanModel)
                    .put("messages", messagesToJson(messages))
                    .put("temperature", temperature)
                    .put("max_tokens", effectiveMaxTokens)
                    .put("stream", false)

                // Sur Groq avec les modèles Qwen3, désactive les jetons de pensée cachés
                // pour obtenir une réponse vocale directe, rapide et sans dépassement de quota.
                if (isGroq && cleanModel.equals("qwen/qwen3-32b", ignoreCase = true)) {
                    payload.put("reasoning_effort", "none")
                }

                if (tools != null && tools.length() > 0) {
                    payload.put("tools", tools)
                    payload.put("tool_choice", "auto")
                }

                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15_000
                    readTimeout = 60_000
                    doOutput = true
                    setRequestProperty("User-Agent", ANDROID_BROWSER_UA)
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("Accept", "application/json")
                    if (!cleanKey.isNullOrBlank()) {
                        setRequestProperty("Authorization", "Bearer $cleanKey")
                    }
                    if (isOpenRouter) {
                        setRequestProperty("HTTP-Referer", "https://github.com/Yandevil974/Zfold5-")
                        setRequestProperty("X-Title", "YANIS")
                    }
                }

                connection = conn
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                    it.write(payload.toString())
                }

                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.let { s ->
                    BufferedReader(InputStreamReader(s, Charsets.UTF_8)).use { it.readText() }
                } ?: ""

                if (code !in 200..299) {
                    val apiMessage = extractError(body)
                    val friendly = when {
                        code == 401 ->
                            "Clé d'API refusée (401). Vérifie la clé dans les réglages de YANIS."
                        code == 403 && (body.contains("1010") || body.contains("Cloudflare", ignoreCase = true)) ->
                            "Pare-feu réseau du fournisseur (403 Cloudflare)."
                        code == 403 ->
                            "Accès refusé par le fournisseur (403) : $apiMessage"
                        code == 413 ->
                            "Requête trop volumineuse pour le quota gratuit (413)."
                        code == 429 ->
                            "Quota temporaire atteint sur ce modèle gratuit (429). Réessaie dans quelques secondes."
                        code == 404 ->
                            "Modèle « $cleanModel » introuvable chez ce fournisseur (404)."
                        code >= 500 ->
                            "Service d'intelligence temporairement indisponible ($code)."
                        else -> "Erreur du fournisseur ($code) : $apiMessage"
                    }
                    return@withContext LlmOutcome.Failure(
                        message = friendly,
                        technical = "HTTP $code — $apiMessage",
                        httpCode = code
                    )
                }

                val reply = parseReply(body)
                    ?: return@withContext LlmOutcome.Failure(
                        "Réponse illisible du service d'intelligence.",
                        "Réponse non conforme : ${body.take(300)}",
                        httpCode = code
                    )
                LlmOutcome.Ok(reply)
            } catch (e: java.net.SocketTimeoutException) {
                LlmOutcome.Failure(
                    "Délai d'attente dépassé chez le fournisseur.",
                    "SocketTimeoutException"
                )
            } catch (e: java.net.UnknownHostException) {
                LlmOutcome.Failure(
                    "Aucune connexion Internet vers le fournisseur.",
                    "UnknownHostException: ${e.message}"
                )
            } catch (e: javax.net.ssl.SSLException) {
                LlmOutcome.Failure(
                    "Échec de connexion sécurisée TLS.",
                    "SSLException: ${e.message}"
                )
            } catch (e: Exception) {
                LlmOutcome.Failure(
                    "Connexion impossible (${e.javaClass.simpleName}).",
                    "${e.javaClass.simpleName}: ${e.message}"
                )
            } finally {
                try {
                    connection?.disconnect()
                } catch (_: Exception) {
                }
            }
        }

    private fun messagesToJson(messages: List<ChatMsg>): JSONArray {
        val arr = JSONArray()
        for (m in messages) {
            val o = JSONObject().put("role", m.role)
            when (m.role) {
                "assistant" -> {
                    o.put("content", if (m.content.isEmpty()) JSONObject.NULL else m.content)
                    val calls = m.toolCalls
                    if (!calls.isNullOrEmpty()) {
                        val arrCalls = JSONArray()
                        for (c in calls) {
                            arrCalls.put(
                                JSONObject()
                                    .put("id", c.id)
                                    .put("type", "function")
                                    .put(
                                        "function", JSONObject()
                                            .put("name", c.name)
                                            .put("arguments", c.arguments.toString())
                                    )
                            )
                        }
                        o.put("tool_calls", arrCalls)
                    }
                }
                "tool" -> {
                    o.put("tool_call_id", m.toolCallId ?: "")
                    o.put("content", m.content)
                }
                else -> o.put("content", m.content)
            }
            arr.put(o)
        }
        return arr
    }

    private fun stripThinking(raw: String): String =
        raw.replace(Regex("<think>[\\s\\S]*?</think>", RegexOption.IGNORE_CASE), "")
            .replace(Regex("<think>[\\s\\S]*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("<tool_call>[\\s\\S]*?</tool_call>", RegexOption.IGNORE_CASE), "")
            .trim()

    private fun extractInlineToolCalls(raw: String): List<ToolCall> {
        val out = ArrayList<ToolCall>()
        val rx = Regex("<tool_call>\\s*(\\{[\\s\\S]*?\\})\\s*</tool_call>", RegexOption.IGNORE_CASE)
        var idx = 0
        for (m in rx.findAll(raw)) {
            val jsonStr = m.groupValues[1].trim()
            try {
                val obj = JSONObject(jsonStr)
                val name = obj.optString("name", "").trim()
                if (name.isNotBlank()) {
                    val args = obj.optJSONObject("arguments")
                        ?: obj.optString("arguments", "").takeIf { it.isNotBlank() }?.let { JSONObject(it) }
                        ?: JSONObject()
                    out.add(ToolCall(id = "inline_${idx++}", name = name, arguments = args))
                }
            } catch (_: Exception) {
            }
        }
        return out
    }

    private fun parseReply(body: String): LlmReply? = try {
        val root = JSONObject(body)
        val choices = root.optJSONArray("choices")
        if (choices == null || choices.length() == 0) null
        else {
            val choice = choices.getJSONObject(0)
            val msg = choice.optJSONObject("message")
            val rawContent = if (msg == null || msg.isNull("content")) "" else msg.optString("content", "")
            val content = stripThinking(rawContent)
            val calls = ArrayList<ToolCall>()
            val rawCalls = msg?.optJSONArray("tool_calls")
            if (rawCalls != null) {
                for (i in 0 until rawCalls.length()) {
                    val c = rawCalls.optJSONObject(i) ?: continue
                    val fn = c.optJSONObject("function") ?: continue
                    val name = fn.optString("name", "")
                    if (name.isBlank()) continue
                    val argsRaw = fn.optString("arguments", "{}")
                    val args = try {
                        JSONObject(if (argsRaw.isBlank()) "{}" else argsRaw)
                    } catch (_: Exception) {
                        JSONObject()
                    }
                    calls.add(
                        ToolCall(
                            id = c.optString("id", "call_$i"),
                            name = name,
                            arguments = args
                        )
                    )
                }
            }
            if (calls.isEmpty() && rawContent.contains("<tool_call>", ignoreCase = true)) {
                calls.addAll(extractInlineToolCalls(rawContent))
            }
            LlmReply(
                content = content,
                toolCalls = calls,
                finishReason = choice.optString("finish_reason", "")
            )
        }
    } catch (_: Exception) {
        null
    }

    private fun extractError(body: String): String = try {
        val root = JSONObject(body)
        val err = root.optJSONObject("error")
        if (err != null) err.optString("message", body.take(200))
        else body.take(200)
    } catch (_: Exception) {
        body.take(200)
    }
}

/** Résultat de la lecture de la liste des modèles d'un fournisseur. */
sealed class ModelsOutcome {
    data class Ok(val ids: List<String>) : ModelsOutcome()
    data class Failure(val message: String, val technical: String) : ModelsOutcome()
}

object ModelCatalogApi {

    suspend fun list(baseUrl: String, apiKey: String?): ModelsOutcome =
        withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                var base = baseUrl.trim().trimEnd('/')
                if (base.endsWith("/chat/completions")) {
                    base = base.removeSuffix("/chat/completions")
                }
                val url = "$base/models"
                val cleanKey = apiKey?.let { SecureStore.sanitize(it) }
                val isOpenRouter = url.contains("openrouter.ai", ignoreCase = true)
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 15_000
                    readTimeout = 25_000
                    setRequestProperty("User-Agent", ANDROID_BROWSER_UA)
                    setRequestProperty("Accept", "application/json")
                    if (!cleanKey.isNullOrBlank()) {
                        setRequestProperty("Authorization", "Bearer $cleanKey")
                    }
                    if (isOpenRouter) {
                        setRequestProperty("HTTP-Referer", "https://github.com/Yandevil974/Zfold5-")
                        setRequestProperty("X-Title", "YANIS")
                    }
                }
                connection = conn
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.let { s ->
                    BufferedReader(InputStreamReader(s, Charsets.UTF_8)).use { it.readText() }
                } ?: ""

                if (code !in 200..299) {
                    val friendly = when (code) {
                        401 -> "La clé d'API est refusée par le fournisseur (401)."
                        403 -> "Accès refusé (403)."
                        404 -> "Adresse introuvable : vérifie l'adresse de base (…/v1)."
                        429 -> "Quota atteint : réessaie dans un instant."
                        else -> "Le fournisseur a répondu une erreur ($code)."
                    }
                    return@withContext ModelsOutcome.Failure(friendly, "HTTP $code — ${body.take(200)}")
                }

                val root = JSONObject(body)
                val arr = root.optJSONArray("data") ?: JSONArray()
                val ids = ArrayList<String>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id", "")
                    if (id.isNotBlank()) ids.add(id)
                }
                if (ids.isEmpty()) {
                    ModelsOutcome.Failure(
                        "Le fournisseur n'a renvoyé aucun modèle.",
                        "Réponse : ${body.take(200)}"
                    )
                } else {
                    ModelsOutcome.Ok(ids.sorted())
                }
            } catch (e: java.net.UnknownHostException) {
                ModelsOutcome.Failure(
                    "Pas de connexion à ce fournisseur.",
                    "UnknownHostException: ${e.message}"
                )
            } catch (e: Exception) {
                ModelsOutcome.Failure(
                    "Impossible de lire la liste des modèles.",
                    "${e.javaClass.simpleName}: ${e.message}"
                )
            } finally {
                try {
                    connection?.disconnect()
                } catch (_: Exception) {
                }
            }
        }
}

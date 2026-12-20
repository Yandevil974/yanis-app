package com.yanis.arc.voice.gemini

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** N'envoie que le secret d'appareil au relais choisi, jamais la clé Gemini. */
class GeminiTokenClient {
    private val client = OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false)
        .callTimeout(15, TimeUnit.SECONDS).build()

    companion object {
        fun validEndpoint(value: String): Boolean {
            val url = value.trim().toHttpUrlOrNull() ?: return false
            return url.isHttps && url.username.isEmpty() && url.password.isEmpty() &&
                url.encodedPath == "/v1/live-token" && url.query == null && url.fragment == null
        }
    }

    /** À appeler hors du thread principal. Ne jamais afficher l'exception brute. */
    fun obtain(endpoint: String, deviceToken: String): String? {
        if (!validEndpoint(endpoint) || deviceToken.length !in 32..512 ||
            deviceToken.any { it.code < 33 || it.code > 126 }) return null
        return try {
            val request = Request.Builder().url(endpoint.trim())
                .header("Authorization", "Bearer $deviceToken")
                .post("{}".toRequestBody("application/json".toMediaType())).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body ?: return null
                if (body.contentLength() > 8192) return null
                val data = body.byteStream().use { stream ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(1024)
                    while (true) {
                        val n = stream.read(buffer)
                        if (n < 0) break
                        if (out.size() + n > 8192) return null
                        out.write(buffer, 0, n)
                    }
                    out.toByteArray()
                }
                val token = JSONObject(String(data, Charsets.UTF_8)).optString("token")
                token.takeIf { it.startsWith("auth_tokens/") && it.length <= 4096 }
            }
        } catch (_: Exception) { null }
    }
}

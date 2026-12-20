package com.yanis.arc.ai

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import kotlinx.coroutines.runBlocking
import java.net.URI

/** Suggestions à la demande de Handisport, réservées aux applications signées comme YANIS.
 * Les clés restent dans YANIS ; seules les consignes choisies par l'utilisateur sont envoyées. */
class SessionAiProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val ctx = context ?: return errorResult("YANIS n'est pas disponible.")
        ctx.enforceCallingPermission("com.yanis.arc.permission.SESSION_AI", "Pont IA réservé à YANIS Handisport")
        if (method != "session_suggestion") return errorResult("Demande non prise en charge.")
        val text = extras?.getString("text")?.trim().orEmpty()
        if (text.isEmpty() || text.length > 6000) return errorResult("Texte vide ou trop long (6 000 caractères maximum).")
        val settings = AiConfigStore.load(ctx)
        if (!settings.isConfigured) return errorResult("Active et configure l'IA dans YANIS avant de réessayer.")
        val provider = settings.primaryProvider
        val key = AiConfigStore.apiKeyFor(ctx, provider)
        if (provider != AiProvider.CUSTOM.id && key.isNullOrBlank()) {
            return errorResult("La clé du fournisseur sélectionné manque dans YANIS.")
        }
        val baseUrl = settings.baseUrlFor(provider)
        val uri = runCatching { URI(baseUrl) }.getOrNull()
        if (uri == null || uri.scheme?.lowercase() != "https" || uri.host.isNullOrBlank() || uri.userInfo != null) {
            return errorResult("Le fournisseur IA doit utiliser une adresse HTTPS valide.")
        }
        val instructions = """Tu aides un éducateur handisport à améliorer un atelier existant. Réponds en français de manière courte et lisible : rubriques distinctes Objectif, Matériel, Consignes simples (une action par ligne), Sécurité et Variantes individuelles ou collectives. Propose une progression seulement si utile. L'éducateur choisit lui-même les adaptations. Ne prescris pas de diagnostic, de charge ou d'adaptation médicale. Ne modifie aucune donnée, ne prétends pas avoir effectué d'action ni généré d'image. Le texte est une proposition à relire et valider par l'éducateur."""
        return try {
            val result = runBlocking {
                OpenAiCompatClient(baseUrl, key, settings.model, settings.temperature, settings.maxTokens)
                    .chat(listOf(ChatMsg("system", instructions), ChatMsg("user", text)), null)
            }
            when (result) {
                is LlmOutcome.Ok -> {
                    val answer = result.reply.content.trim().take(8000)
                    if (answer.isBlank()) errorResult("L'IA n'a pas renvoyé de proposition.")
                    else Bundle().apply { putBoolean("ok", true); putString("text", answer) }
                }
                is LlmOutcome.Failure -> errorResult("Échec de l'IA${if (result.httpCode > 0) " (HTTP ${result.httpCode})" else ""}. Vérifie la connexion et les réglages de YANIS.")
            }
        } catch (_: Exception) {
            errorResult("Impossible de contacter l'IA. Vérifie la connexion et les réglages de YANIS.")
        }
    }

    private fun errorResult(message: String) = Bundle().apply { putBoolean("ok", false); putString("error", message) }
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}

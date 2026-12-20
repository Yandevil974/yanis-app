package com.yanis.arc.ai

import android.content.Context

/**
 * Fournisseurs réellement utilisés par la plateforme ARENA//X.
 * Les adresses sont celles de l'API officielle « chat completions ».
 */
data class AiProvider(
    val id: String,
    val label: String,
    val baseUrl: String,
    val keyHint: String,
    val keysUrl: String,
    val free: Boolean
) {
    companion object {
        val OPENROUTER = AiProvider(
            id = "openrouter",
            label = "OpenRouter",
            baseUrl = "https://openrouter.ai/api/v1",
            keyHint = "sk-or-…",
            keysUrl = "https://openrouter.ai/keys",
            free = false
        )
        val GROQ = AiProvider(
            id = "groq",
            label = "Groq",
            baseUrl = "https://api.groq.com/openai/v1",
            keyHint = "gsk_…",
            keysUrl = "https://console.groq.com/keys",
            free = true
        )
        val CUSTOM = AiProvider(
            id = "custom",
            label = "Relais / autre",
            baseUrl = "https://",
            keyHint = "jeton",
            keysUrl = "",
            free = true
        )

        val all = listOf(OPENROUTER, GROQ, CUSTOM)

        fun byId(id: String): AiProvider = all.firstOrNull { it.id == id } ?: OPENROUTER
    }
}

/** Un modèle du catalogue ARENA//X. */
data class ArenaModel(
    val provider: String,
    val id: String,
    val label: String,
    val free: Boolean
) {
    val qualified: String get() = "$provider::$id"
}

/**
 * Catalogue repris de l'ARÈNE (liste de secours), avec les identifiants
 * réellement employés par la plateforme : `openrouter/free`, les modèles
 * `:free`, et les modèles Groq du palier gratuit.
 */
object ArenaCatalog {

    val models: List<ArenaModel> = listOf(
        // --- Gratuit · OpenRouter
        ArenaModel("openrouter", "openrouter/free", "Routeur gratuit · OpenRouter", true),
        ArenaModel("openrouter", "openai/gpt-oss-120b:free", "GPT-OSS 120B · free", true),
        ArenaModel("openrouter", "google/gemma-4-31b-it:free", "Gemma 4 31B · free", true),
        ArenaModel("openrouter", "nvidia/nemotron-3-super-120b-a12b:free", "Nemotron 3 Super · free", true),
        // --- Gratuit · Groq (identifiants officiels SDK Groq 2026)
        ArenaModel("groq", "qwen/qwen3.8-27b", "Qwen3.8 27B · Groq", true),
        ArenaModel("groq", "qwen/qwen3.6-27b", "Qwen3.6 27B · Groq", true),
        ArenaModel("groq", "openai/gpt-oss-120b", "GPT-OSS 120B · Groq", true),
        ArenaModel("groq", "openai/gpt-oss-20b", "GPT-OSS 20B · Groq", true),
        ArenaModel("groq", "meta-llama/llama-4-scout-17b-16e-instruct", "Llama 4 Scout 17B · Groq", true),
        ArenaModel("groq", "moonshotai/kimi-k2-instruct", "Kimi K2 · Groq", true),
        ArenaModel("groq", "openai/gpt-oss-safeguard-20b", "GPT-OSS Safeguard 20B · Groq", true),
        // --- Premium · OpenRouter
        ArenaModel("openrouter", "openai/gpt-4o-mini", "GPT-4o Mini", false),
        ArenaModel("openrouter", "anthropic/claude-3.5-sonnet", "Claude 3.5 Sonnet", false),
        ArenaModel("openrouter", "openai/gpt-4o", "GPT-4o", false),
        ArenaModel("openrouter", "google/gemini-pro-1.5", "Gemini Pro 1.5", false),
        ArenaModel("openrouter", "meta-llama/llama-3.1-405b-instruct", "Llama 3.1 405B", false),
        ArenaModel("openrouter", "qwen/qwen3-235b-a22b", "Qwen3 235B", false),
        ArenaModel("openrouter", "deepseek/deepseek-chat", "DeepSeek Chat", false)
    )

    fun byQualified(q: String): ArenaModel? = models.firstOrNull { it.qualified == q }

    fun byModelId(id: String): ArenaModel? = models.firstOrNull { it.id == id }

    fun freeModels(): List<ArenaModel> = models.filter { it.free }

    /** Modèles d'un fournisseur donné, gratuits d'abord. */
    fun forProvider(providerId: String): List<ArenaModel> =
        models.filter { it.provider == providerId }.sortedByDescending { it.free }

    /** Modèle proposé quand on bascule sur un fournisseur, ou si rien n'est choisi. */
    fun defaultModelFor(providerId: String): String = when (providerId) {
        AiProvider.GROQ.id -> "qwen/qwen3.8-27b"
        AiProvider.OPENROUTER.id -> "openrouter/free"
        else -> "yanis-brain"
    }
}

/**
 * Les deux façons de répondre de la plateforme ARENA//X.
 *
 *  - SOLO          : un seul modèle répond (1 appel).
 *  - COLLABORATION : plusieurs modèles rédigent, puis un synthétiseur fusionne.
 *
 * Dans YANIS, la collaboration ajoute une garantie : les ACTIONS ne sont jamais
 * demandées à plusieurs modèles. Un seul « planificateur » décide et exécute,
 * les autres rédigent, et le synthétiseur rédige la réponse finale à partir des
 * résultats réellement obtenus.
 */
enum class ArenaMode(val label: String, val note: String) {
    LOCAL("MOTEUR LOCAL", "Compréhension française hors ligne, sans clé ni réseau."),
    SOLO("SOLO", "Un seul modèle répond : le plus rapide et le moins coûteux."),
    COLLABORATION("COLLABORATION", "Plusieurs modèles rédigent, un synthétiseur fusionne.")
}

data class AiSettings(
    val enabled: Boolean = false,
    val mode: ArenaMode = ArenaMode.LOCAL,
    val primaryProvider: String = AiProvider.OPENROUTER.id,
    val model: String = "openrouter/free",
    val customBaseUrl: String = "",
    val synthesisProvider: String = AiProvider.OPENROUTER.id,
    val synthesisModel: String = "openrouter/free",
    val drafters: Int = 2,
    val temperature: Double = 0.4,
    val maxTokens: Int = 700,
    val hasOpenRouterKey: Boolean = false,
    val hasGroqKey: Boolean = false,
    val hasCustomKey: Boolean = false,
    val requireConfirmationForSensitive: Boolean = true,
    val voiceReplies: Boolean = true
) {
    val hasKey: Boolean get() = hasOpenRouterKey || hasGroqKey || hasCustomKey

    /** Prêt à interroger un moteur distant ? */
    val isConfigured: Boolean
        get() = enabled && mode != ArenaMode.LOCAL && model.isNotBlank() &&
                (hasKey || primaryProvider == AiProvider.CUSTOM.id)

    fun keyFlag(providerId: String): Boolean = when (providerId) {
        AiProvider.OPENROUTER.id -> hasOpenRouterKey
        AiProvider.GROQ.id -> hasGroqKey
        else -> hasCustomKey
    }

    fun baseUrlFor(providerId: String): String =
        if (providerId == AiProvider.CUSTOM.id) {
            customBaseUrl.ifBlank { "https://" }
        } else {
            AiProvider.byId(providerId).baseUrl
        }

    /** Étiquette concise du moteur réellement actif, affichée en direct sur l'interface. */
    fun activeEngineLabel(): String {
        if (!isConfigured || mode == ArenaMode.LOCAL) return "MOTEUR LOCAL"
        val provLabel = AiProvider.byId(primaryProvider).label.uppercase(java.util.Locale.ROOT)
        if (mode == ArenaMode.COLLABORATION) return "ARÈNE · $provLabel"
        val shortModel = ArenaCatalog.models
            .firstOrNull { it.provider == primaryProvider && it.id == model.trim() }
            ?.label
            ?.substringBefore(" ·")
            ?.uppercase(java.util.Locale.ROOT)
            ?: model.trim().substringAfterLast('/').substringBefore(':').uppercase(java.util.Locale.ROOT)
        return "$provLabel · $shortModel"
    }
}

object AiConfigStore {

    private const val PREFS = "yanis_ai"

    private fun keyName(providerId: String): String = "key_$providerId"

    fun load(context: Context): AiSettings {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val hasOpenRouter = !apiKeyFor(context, AiProvider.OPENROUTER.id).isNullOrBlank()
        val hasGroq = !apiKeyFor(context, AiProvider.GROQ.id).isNullOrBlank()
        val hasCustom = !apiKeyFor(context, AiProvider.CUSTOM.id).isNullOrBlank()

        // v83 — Bascule unique vers Qwen3.8 27B · Groq si une clé Groq est déjà
        // enregistrée sur le téléphone (corrige le blocage en MOTEUR LOCAL dû à
        // l'ancien délai d'enregistrement de 400 ms à la fermeture des réglages).
        if (hasGroq && !p.getBoolean("v83_qwen38_groq_applied", false)) {
            p.edit()
                .putBoolean("v83_qwen38_groq_applied", true)
                .putBoolean("enabled", true)
                .putString("mode", ArenaMode.SOLO.name)
                .putString("primary_provider", AiProvider.GROQ.id)
                .putString("model", "qwen/qwen3.8-27b")
                .putString("synthesis_provider", AiProvider.GROQ.id)
                .putString("synthesis_model", "qwen/qwen3.8-27b")
                .apply()
        }

        val mode = runCatching {
            ArenaMode.valueOf(p.getString("mode", ArenaMode.LOCAL.name) ?: ArenaMode.LOCAL.name)
        }.getOrDefault(ArenaMode.LOCAL)
        return AiSettings(
            enabled = p.getBoolean("enabled", mode != ArenaMode.LOCAL),
            mode = mode,
            primaryProvider = p.getString("primary_provider", AiProvider.OPENROUTER.id)
                ?: AiProvider.OPENROUTER.id,
            model = p.getString("model", "openrouter/free") ?: "openrouter/free",
            customBaseUrl = p.getString("custom_base_url", "") ?: "",
            synthesisProvider = p.getString("synthesis_provider", AiProvider.OPENROUTER.id)
                ?: AiProvider.OPENROUTER.id,
            synthesisModel = p.getString("synthesis_model", "openrouter/free") ?: "openrouter/free",
            drafters = p.getInt("drafters", 2).coerceIn(1, 3),
            temperature = p.getFloat("temperature", 0.4f).toDouble(),
            maxTokens = p.getInt("max_tokens", 700).coerceIn(160, 1200),
            hasOpenRouterKey = hasOpenRouter,
            hasGroqKey = hasGroq,
            hasCustomKey = hasCustom,
            requireConfirmationForSensitive = p.getBoolean("confirm_sensitive", true),
            voiceReplies = p.getBoolean("voice_replies", true)
        )
    }

    fun save(context: Context, settings: AiSettings) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", settings.enabled)
            .putString("mode", settings.mode.name)
            .putString("primary_provider", settings.primaryProvider)
            .putString("model", settings.model.trim())
            .putString("custom_base_url", settings.customBaseUrl.trim())
            .putString("synthesis_provider", settings.synthesisProvider)
            .putString("synthesis_model", settings.synthesisModel.trim())
            .putInt("drafters", settings.drafters.coerceIn(1, 3))
            .putFloat("temperature", settings.temperature.toFloat())
            .putInt("max_tokens", settings.maxTokens.coerceIn(160, 1200))
            .putBoolean("confirm_sensitive", settings.requireConfirmationForSensitive)
            .putBoolean("voice_replies", settings.voiceReplies)
            .commit()
        com.yanis.arc.YanisWidgetProvider.refreshAll(context)
    }

    /**
     * Enregistre la clé d'un fournisseur (chiffrée par le Keystore).
     * Si l'utilisateur colle par erreur une clé `gsk_…` dans la case OpenRouter
     * ou `sk-or-…` dans la case Groq, on la range aussi dans le bon emplacement.
     */
    fun saveKey(context: Context, providerId: String, key: String): Boolean {
        val clean = SecureStore.sanitize(key)
        if (clean.isEmpty()) {
            SecureStore.clear(context, keyName(providerId))
            com.yanis.arc.YanisWidgetProvider.refreshAll(context)
            return true
        }
        val actualProvider = when {
            clean.startsWith("gsk_") -> AiProvider.GROQ.id
            clean.startsWith("sk-or-") -> AiProvider.OPENROUTER.id
            else -> providerId
        }
        val ok = SecureStore.save(context, keyName(actualProvider), clean)
        com.yanis.arc.YanisWidgetProvider.refreshAll(context)
        return ok
    }

    /** Aperçu « sk-or-…a1b2 » de la clé réellement stockée, pour la reconnaître. */
    fun keyPreview(context: Context, providerId: String): String =
        SecureStore.fingerprint(apiKeyFor(context, providerId))

    /** La clé stockée est-elle protégée par le Keystore matériel ? */
    fun keyIsHardwareBacked(context: Context, providerId: String): Boolean =
        SecureStore.hardwareBacked(context, keyName(providerId))

    /** État lisible du coffre, affiché dans les réglages. */
    fun vaultStatus(context: Context): String = SecureStore.vaultStatus(context)

    fun apiKeyFor(context: Context, providerId: String): String? {
        val direct = SecureStore.load(context, keyName(providerId))
            ?.let { SecureStore.sanitize(it) }
            ?.takeIf { it.isNotBlank() }
        // Détection croisée au cas où les deux cases auraient été inversées auparavant
        if (providerId == AiProvider.GROQ.id) {
            if (direct != null && !direct.startsWith("sk-or-")) return direct
            val other = SecureStore.load(context, keyName(AiProvider.OPENROUTER.id))
                ?.let { SecureStore.sanitize(it) }
            if (other != null && other.startsWith("gsk_")) return other
            return direct
        }
        if (providerId == AiProvider.OPENROUTER.id) {
            if (direct != null && !direct.startsWith("gsk_")) return direct
            val other = SecureStore.load(context, keyName(AiProvider.GROQ.id))
                ?.let { SecureStore.sanitize(it) }
            if (other != null && other.startsWith("sk-or-")) return other
            return direct
        }
        return direct
    }

    fun clearKey(context: Context, providerId: String) =
        SecureStore.clear(context, keyName(providerId))

    /** Compatibilité : clé du fournisseur principal. */
    fun apiKey(context: Context): String? {
        val s = load(context)
        return apiKeyFor(context, s.primaryProvider)
    }
}

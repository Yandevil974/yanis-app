package com.yanis.arc.ai

import com.yanis.arc.control.ActionResult
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject

/** Modèle effectivement utilisé pour un appel. */
data class ModelRun(
    val providerId: String,
    val model: String,
    val label: String
)

sealed class ArenaOutcome {
    data class Ok(
        val text: String,
        val actions: List<ActionResult>,
        val models: List<ModelRun>,
        val stage: String
    ) : ArenaOutcome()

    data class Failure(val message: String, val technical: String) : ArenaOutcome()
}

/**
 * Moteur de la plateforme ARENA//X, porté sur Android.
 *
 * v83 :
 *  - Accepte `tools = null` pour les questions de conversation générale (0 jeton d'outil,
 *    évite les dépassements de quota gratuit 6 000 TPM sur Groq).
 *  - Si un appel avec `tools` échoue au 1er tour (`tool_use_failed`, `413`, ou modèle
 *    gratuit sans support `tools`), relance immédiatement sans `tools` avant d'abandonner.
 *  - Remonte la VRAIE erreur HTTP du fournisseur (401, 403, 404, 429…) au lieu du
 *    message générique « n'a pas répondu ».
 */
class ArenaEngine(private val executeTool: suspend (ToolCall) -> ActionResult) {

    suspend fun converse(
        settings: AiSettings,
        apiKeyFor: (String) -> String?,
        systemPrompt: String,
        history: List<ChatMsg>,
        userText: String,
        tools: JSONArray?
    ): ArenaOutcome {
        val roster = chooseRoster(settings, apiKeyFor)
        if (roster.isEmpty()) {
            val provLabel = AiProvider.byId(settings.primaryProvider).label
            return ArenaOutcome.Failure(
                "Aucune clé d'API enregistrée pour $provLabel.",
                "roster vide (clé absente pour ${settings.primaryProvider})"
            )
        }

        val planner = roster.first()
        return if (settings.mode == ArenaMode.SOLO || roster.size == 1) {
            solo(settings, apiKeyFor, planner, systemPrompt, history, userText, tools)
        } else {
            collaborate(settings, apiKeyFor, planner, roster, systemPrompt, history, userText, tools)
        }
    }

    // ------------------------------------------------------------------
    // SOLO
    // ------------------------------------------------------------------

    private suspend fun solo(
        settings: AiSettings,
        apiKeyFor: (String) -> String?,
        planner: ModelRun,
        systemPrompt: String,
        history: List<ChatMsg>,
        userText: String,
        tools: JSONArray?
    ): ArenaOutcome {
        return when (val result = runWithTools(
            settings, apiKeyFor, planner, systemPrompt, history, userText, tools, rounds = 4
        )) {
            is ToolOutcome.Ok -> ArenaOutcome.Ok(
                text = result.run.text,
                actions = result.run.actions,
                models = listOf(planner),
                stage = "solo"
            )
            is ToolOutcome.Err -> {
                // Secours ponctuel sur erreur outil 400 / quota 429 / panne serveur 5xx / modèle 404,
                // SANS jamais modifier le modèle choisi par l'utilisateur dans ses réglages,
                // et EN CONSERVANT `tools` pour que les actions appareil (ex. open_app) s'exécutent vraiment !
                if (result.httpCode in listOf(400, 404, 413, 429, 500, 502, 503, 504)) {
                    val backups = buildList {
                        if (!apiKeyFor(AiProvider.GROQ.id).isNullOrBlank()) {
                            if (planner.model != "qwen/qwen3.8-27b") {
                                add(ModelRun(AiProvider.GROQ.id, "qwen/qwen3.8-27b", "Qwen3.8 27B · Groq"))
                            }
                            if (planner.model != "qwen/qwen3.6-27b") {
                                add(ModelRun(AiProvider.GROQ.id, "qwen/qwen3.6-27b", "Qwen3.6 27B · Groq"))
                            }
                        }
                        if (!apiKeyFor(AiProvider.OPENROUTER.id).isNullOrBlank()) {
                            add(ModelRun(AiProvider.OPENROUTER.id, "openrouter/free", "Routeur gratuit · OpenRouter"))
                        }
                    }
                    for (backup in backups) {
                        val retry = runWithTools(
                            settings, apiKeyFor, backup, systemPrompt, history.takeLast(4), userText, tools, rounds = 3
                        )
                        if (retry is ToolOutcome.Ok) {
                            return ArenaOutcome.Ok(
                                text = retry.run.text,
                                actions = retry.run.actions,
                                models = listOf(backup),
                                stage = "solo-secours"
                            )
                        }
                    }
                }
                ArenaOutcome.Failure(
                    message = result.message,
                    technical = "${planner.providerId}::${planner.model} -> ${result.technical}"
                )
            }
        }
    }

    // ------------------------------------------------------------------
    // COLLABORATION
    // ------------------------------------------------------------------

    private suspend fun collaborate(
        settings: AiSettings,
        apiKeyFor: (String) -> String?,
        planner: ModelRun,
        roster: List<ModelRun>,
        systemPrompt: String,
        history: List<ChatMsg>,
        userText: String,
        tools: JSONArray?
    ): ArenaOutcome {
        val planOutcome = runWithTools(
            settings, apiKeyFor, planner, systemPrompt, history, userText, tools, rounds = 3
        )
        val plan = (planOutcome as? ToolOutcome.Ok)?.run

        // v90 : si la demande exigeait un outil d'action sur le téléphone (ex. open_app)
        // et que le planificateur a échoué, interdiction de laisser des rédacteurs sans outils
        // inventer verbalement que l'application a été ouverte.
        if (plan == null && hasDeviceActionTools(tools)) {
            return ArenaOutcome.Failure(
                (planOutcome as? ToolOutcome.Err)?.message ?: "Le planificateur d'actions n'a pas répondu.",
                (planOutcome as? ToolOutcome.Err)?.technical ?: "planificateur en échec sur action appareil"
            )
        }

        val actions = plan?.actions ?: emptyList()
        val actionSummary = actions.joinToString("\n") { a ->
            (if (a.ok) "OK" else "ÉCHEC") + " : " + a.spoken
        }

        val drafters = roster.drop(1).take(settings.drafters.coerceIn(1, 3))
        val drafts: List<Pair<ModelRun, String>> = coroutineScope {
            drafters.map { model ->
                async {
                    val text = runPlain(
                        settings, apiKeyFor, model, systemPrompt,
                        history, userText, actionSummary
                    )
                    if (text.isNullOrBlank()) null else (model to text)
                }
            }.mapNotNull { it.await() }
        }

        val synthModel = synthesisModelFor(settings, apiKeyFor)
        val synthesised = if (synthModel != null && (drafts.isNotEmpty() || plan != null)) {
            runSynthesis(
                settings, apiKeyFor, synthModel, userText,
                plan?.text ?: "", drafts, actionSummary
            )
        } else null

        val finalText = synthesised
            ?: drafts.firstOrNull()?.second
            ?: plan?.text
            ?: return ArenaOutcome.Failure(
                (planOutcome as? ToolOutcome.Err)?.message ?: "Les modèles n'ont pas répondu.",
                (planOutcome as? ToolOutcome.Err)?.technical ?: "planificateur et rédacteurs en échec"
            )

        if (plan == null && drafts.isEmpty()) {
            return ArenaOutcome.Failure(
                (planOutcome as? ToolOutcome.Err)?.message ?: "Aucun modèle n'a pu répondre.",
                (planOutcome as? ToolOutcome.Err)?.technical ?: "tous les appels ont échoué"
            )
        }

        val used = ArrayList<ModelRun>()
        used.add(planner)
        used.addAll(drafts.map { it.first })
        synthModel?.let { used.add(it) }

        return ArenaOutcome.Ok(
            text = finalText,
            actions = actions,
            models = used,
            stage = if (synthesised != null) "collaboration + synthèse" else "collaboration"
        )
    }

    // ------------------------------------------------------------------
    // Appels unitaires
    // ------------------------------------------------------------------

    private data class ToolRun(val text: String, val actions: List<ActionResult>)

    private sealed class ToolOutcome {
        data class Ok(val run: ToolRun) : ToolOutcome()
        data class Err(val message: String, val technical: String, val httpCode: Int = 0) : ToolOutcome()
    }

    private fun clientFor(
        settings: AiSettings,
        apiKeyFor: (String) -> String?,
        model: ModelRun
    ): OpenAiCompatClient {
        return OpenAiCompatClient(
            baseUrl = settings.baseUrlFor(model.providerId),
            apiKey = apiKeyFor(model.providerId),
            model = model.model,
            temperature = settings.temperature,
            maxTokens = settings.maxTokens
        )
    }

    /** Boucle avec outils : le modèle peut agir, puis répondre (avec repli automatique sans outils). */
    private suspend fun runWithTools(
        settings: AiSettings,
        apiKeyFor: (String) -> String?,
        model: ModelRun,
        systemPrompt: String,
        history: List<ChatMsg>,
        userText: String,
        tools: JSONArray?,
        rounds: Int
    ): ToolOutcome {
        val messages = ArrayList<ChatMsg>()
        messages.add(ChatMsg("system", systemPrompt))
        messages.addAll(history)
        messages.add(ChatMsg("user", userText))

        val actions = ArrayList<ActionResult>()
        var text = ""
        var anySuccess = false
        var failedOpenAppQuery: String? = null
        var activeTools: JSONArray? = if (tools != null && tools.length() > 0) tools else null
        val requiresDeviceAction = hasDeviceActionTools(activeTools)
        val client = clientFor(settings, apiKeyFor, model)

        var round = 0
        while (round < rounds) {
            round++
            var outcome = client.chat(messages, activeTools)

            // Repli sans outils UNIQUEMENT pour les questions d'information / conversation.
            // JAMAIS pour une action appareil (`open_app`, `torch`, `volume`…), sinon le modèle
            // répond « J'ouvre l'application » en texte pur sans pouvoir rien exécuter !
            if (outcome is LlmOutcome.Failure && round == 1 && activeTools != null &&
                !requiresDeviceAction &&
                outcome.httpCode != 401 && outcome.httpCode != 403
            ) {
                activeTools = null
                val compactMsgs = ArrayList<ChatMsg>()
                compactMsgs.add(ChatMsg("system", systemPrompt))
                compactMsgs.addAll(history.takeLast(4))
                compactMsgs.add(ChatMsg("user", userText))
                outcome = client.chat(compactMsgs, null)
            }

            if (outcome !is LlmOutcome.Ok) {
                val err = outcome as LlmOutcome.Failure
                if (actions.isNotEmpty() && text.isBlank()) {
                    return ToolOutcome.Ok(ToolRun(actions.joinToString(" ") { it.spoken }, actions))
                }
                return if (anySuccess && text.isNotBlank()) {
                    ToolOutcome.Ok(ToolRun(text, actions))
                } else {
                    ToolOutcome.Err(err.message, err.technical, err.httpCode)
                }
            }

            anySuccess = true
            val reply = outcome.reply
            if (reply.content.isNotBlank()) text = reply.content
            if (reply.toolCalls.isEmpty()) break

            messages.add(ChatMsg("assistant", reply.content, toolCalls = reply.toolCalls))
            for (call in reply.toolCalls) {
                val requestedApp = if (call.name == "open_app") {
                    call.arguments.optString("app", "").trim()
                } else ""
                val result = if (
                    call.name == "open_app" &&
                    failedOpenAppQuery != null &&
                    requestedApp.isNotEmpty() &&
                    !requestedApp.equals(failedOpenAppQuery, ignoreCase = true)
                ) {
                    ActionResult.failed(
                        spoken = "Je n'ouvre pas « $requestedApp » à la place de « $failedOpenAppQuery » sans votre confirmation.",
                        technical = "ArenaEngine guard: substitute open_app('$requestedApp') blocked after failed '$failedOpenAppQuery'"
                    )
                } else {
                    executeTool(call)
                }
                if (call.name == "open_app" && !result.ok && failedOpenAppQuery == null && requestedApp.isNotEmpty()) {
                    failedOpenAppQuery = requestedApp
                }
                actions.add(result)
                messages.add(ChatMsg("tool", toolJson(result), toolCallId = call.id))
            }
        }

        if (text.isBlank() && actions.isEmpty()) {
            return ToolOutcome.Err(
                "Le modèle a renvoyé une réponse vide.",
                "réponse vide sans action"
            )
        }
        return ToolOutcome.Ok(ToolRun(text, actions))
    }

    /** Rédaction sans outil (étape brouillon). */
    private suspend fun runPlain(
        settings: AiSettings,
        apiKeyFor: (String) -> String?,
        model: ModelRun,
        systemPrompt: String,
        history: List<ChatMsg>,
        userText: String,
        actionSummary: String
    ): String? {
        val messages = ArrayList<ChatMsg>()
        messages.add(ChatMsg("system", systemPrompt + DRAFTER_RULES))
        messages.addAll(history.takeLast(4))
        val prompt = if (actionSummary.isBlank()) userText else {
            "$userText\n\nActions déjà exécutées sur le téléphone (résultats réels) :\n$actionSummary"
        }
        messages.add(ChatMsg("user", prompt))
        val outcome = clientFor(settings, apiKeyFor, model).chat(messages, null)
        return (outcome as? LlmOutcome.Ok)?.reply?.content?.trim()?.takeIf { it.isNotEmpty() }
    }

    /** Synthèse : fusionne les brouillons en une réponse unique. */
    private suspend fun runSynthesis(
        settings: AiSettings,
        apiKeyFor: (String) -> String?,
        model: ModelRun,
        userText: String,
        plannerText: String,
        drafts: List<Pair<ModelRun, String>>,
        actionSummary: String
    ): String? {
        val body = StringBuilder()
        body.append("DEMANDE DE L'UTILISATEUR :\n").append(userText).append("\n\n")
        if (actionSummary.isNotBlank()) {
            body.append("RÉSULTATS RÉELS DES ACTIONS SUR LE TÉLÉPHONE (ne les modifie jamais,\n")
            body.append("ne prétends jamais qu'une action a réussi si elle a échoué) :\n")
            body.append(actionSummary).append("\n\n")
        }
        if (plannerText.isNotBlank()) {
            body.append("BROUILLON DU PLANIFICATEUR :\n").append(plannerText).append("\n\n")
        }
        drafts.forEachIndexed { i, (_, text) ->
            body.append("BROUILLON ").append(i + 1).append(" :\n").append(text).append("\n\n")
        }
        body.append("Rédige maintenant la réponse finale, en français, à voix haute.")
        val messages = listOf(
            ChatMsg("system", SYNTHESIS_RULES),
            ChatMsg("user", body.toString())
        )
        val outcome = clientFor(settings, apiKeyFor, model).chat(messages, null)
        return (outcome as? LlmOutcome.Ok)?.reply?.content?.trim()?.takeIf { it.isNotEmpty() }
    }

    // ------------------------------------------------------------------
    // Choix du roster
    // ------------------------------------------------------------------

    private fun synthesisModelFor(settings: AiSettings, apiKeyFor: (String) -> String?): ModelRun? {
        val provider = settings.synthesisProvider
        if (apiKeyFor(provider).isNullOrBlank() && provider != AiProvider.CUSTOM.id) {
            val fallback = listOf(AiProvider.GROQ.id, AiProvider.OPENROUTER.id)
                .firstOrNull { !apiKeyFor(it).isNullOrBlank() } ?: return null
            return ModelRun(fallback, defaultModelFor(fallback), labelFor(fallback, defaultModelFor(fallback)))
        }
        val model = settings.synthesisModel.ifBlank { defaultModelFor(provider) }
        return ModelRun(provider, model, labelFor(provider, model))
    }

    private fun chooseRoster(settings: AiSettings, apiKeyFor: (String) -> String?): List<ModelRun> {
        val out = ArrayList<ModelRun>()
        val seen = HashSet<String>()

        fun add(provider: String, model: String) {
            if (model.isBlank()) return
            val hasKey = !apiKeyFor(provider).isNullOrBlank() || provider == AiProvider.CUSTOM.id
            if (!hasKey) return
            if (!seen.add("$provider::$model")) return
            out.add(ModelRun(provider, model, labelFor(provider, model)))
        }

        add(settings.primaryProvider, settings.model)

        // Si le fournisseur choisi n'avait pas de clé mais que l'autre en a une :
        if (out.isEmpty()) {
            if (!apiKeyFor(AiProvider.GROQ.id).isNullOrBlank()) {
                add(AiProvider.GROQ.id, defaultModelFor(AiProvider.GROQ.id))
            } else if (!apiKeyFor(AiProvider.OPENROUTER.id).isNullOrBlank()) {
                add(AiProvider.OPENROUTER.id, defaultModelFor(AiProvider.OPENROUTER.id))
            }
        }

        if (settings.mode == ArenaMode.COLLABORATION) {
            add(AiProvider.GROQ.id, "qwen/qwen3.8-27b")
            add(AiProvider.GROQ.id, "openai/gpt-oss-20b")
            add(AiProvider.OPENROUTER.id, "openai/gpt-oss-120b:free")
            add(AiProvider.OPENROUTER.id, "openrouter/free")
        }
        return out
    }

    private fun defaultModelFor(providerId: String): String =
        ArenaCatalog.defaultModelFor(providerId)

    private fun labelFor(providerId: String, model: String): String {
        ArenaCatalog.models.firstOrNull { it.provider == providerId && it.id == model }
            ?.let { return it.label }
        return "$model · ${AiProvider.byId(providerId).label}"
    }

    private fun hasDeviceActionTools(tools: JSONArray?): Boolean {
        if (tools == null || tools.length() == 0) return false
        for (i in 0 until tools.length()) {
            val fn = tools.optJSONObject(i)?.optJSONObject("function") ?: continue
            val name = fn.optString("name", "")
            if (name in DEVICE_ACTION_TOOLS) return true
        }
        return false
    }

    private fun toolJson(result: ActionResult): String = JSONObject()
        .put("ok", result.ok)
        .put("verified", result.verified)
        .put("needs_user_action", result.needsUserAction)
        .put("message", result.spoken)
        .put("technical", result.technical)
        .toString()

    private companion object {
        val DEVICE_ACTION_TOOLS = setOf(
            "open_app", "go_home", "close_window", "open_settings",
            "wifi_panel", "bluetooth_panel",
            "set_brightness", "adjust_brightness",
            "set_volume", "adjust_volume", "mute",
            "set_dnd", "lock_device", "torch",
            "media", "play_search",
            "set_alarm", "spoken_alarm", "set_timer", "cancel_timer",
            "start_stopwatch", "stop_stopwatch",
            "remind_in", "cancel_reminders",
            "dial", "compose_sms", "navigate_to",
            "camera_photo", "camera_video",
            "driving_mode", "send_watch_card", "run_scenario",
            "handisport_record", "handisport_query", "handisport_training",
            "handisport_open", "handisport_undo"
        )
        val DRAFTER_RULES = """

RÔLE : tu rédiges un BROUILLON de réponse. Tu n'exécutes aucune action.
Tu ne dis jamais qu'une action a été faite : les actions sont déjà réalisées
(ou ont échoué) et leurs résultats réels te sont fournis. Appuie-toi dessus.
Réponds en français, en une à deux phrases, sans markdown.
"""

        val SYNTHESIS_RULES = """
Tu es le synthétiseur de l'arène de modèles de YANIS.
Tu reçois une demande et plusieurs brouillons. Tu vérifies les faits, tu corriges
les erreurs, tu fusionnes les apports et tu supprimes les redites.
Tu ne mentionnes JAMAIS les modèles ni le fait qu'il y a des brouillons.
Les résultats d'actions fournis sont la vérité : tu ne contredis pas un échec,
tu ne prétends pas qu'une action a réussi si elle a échoué.
Tu réponds en français, en une à trois phrases, sans markdown ni liste.
"""
    }
}

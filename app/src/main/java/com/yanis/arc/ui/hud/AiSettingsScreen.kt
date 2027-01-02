package com.yanis.arc.ui.hud

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanis.arc.ai.AiConfigStore
import com.yanis.arc.ai.AiProvider
import com.yanis.arc.ai.ArenaCatalog
import com.yanis.arc.ai.ArenaMode
import com.yanis.arc.ai.ChatMsg
import com.yanis.arc.ai.LlmOutcome
import com.yanis.arc.ai.ModelCatalogApi
import com.yanis.arc.ai.ModelsOutcome
import com.yanis.arc.ai.OpenAiCompatClient
import com.yanis.arc.ai.SecureStore
import com.yanis.arc.assistant.YanisAssistant
import com.yanis.arc.data.NotifPrefs
import com.yanis.arc.data.PinLockStore
import com.yanis.arc.data.ReminderStore
import com.yanis.arc.data.RoutineStore
import com.yanis.arc.data.TimerStore
import com.yanis.arc.voice.WakePrefs
import com.yanis.arc.voice.WakeWordMatcher
import com.yanis.arc.voice.WakeWordService
import com.yanis.arc.watch.GearLocalServer
import com.yanis.arc.watch.GearWatchPrefs
import com.yanis.arc.watch.GearWgtInstallerPanel
import com.yanis.arc.ui.theme.LocalYanis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val titleStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontWeight = FontWeight.Bold,
    fontSize = 13.sp,
    letterSpacing = 2.2.sp
)

private val sectionStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontWeight = FontWeight.Bold,
    fontSize = 10.sp,
    letterSpacing = 1.6.sp
)

private val noteStyle = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.Normal,
    fontSize = 12.5.sp,
    lineHeight = 17.sp
)

/**
 * Écran de configuration du cerveau de YANIS.
 *
 * Il reprend la plateforme ARENA//X : deux fournisseurs (OpenRouter, Groq),
 * trois façons de répondre (local, solo, collaboration + synthèse), et rend
 * visibles deux choses que les applications cachent d'habitude : où va la clé,
 * et quelles autorisations sont réellement accordées.
 */
@Composable
fun YanisSettingsScreen(
    assistant: YanisAssistant,
    onClose: () -> Unit
) {
    val y = LocalYanis.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()

    val initial = assistant.aiSettings
    var mode by remember { mutableStateOf(initial.mode) }
    var provider by remember { mutableStateOf(initial.primaryProvider) }
    var model by remember { mutableStateOf(initial.model) }
    var customUrl by remember { mutableStateOf(initial.customBaseUrl) }
    var synthesisModel by remember { mutableStateOf(initial.synthesisModel) }
    var drafters by remember { mutableStateOf(initial.drafters) }
    var voiceReplies by remember { mutableStateOf(initial.voiceReplies) }
    var confirmSensitive by remember { mutableStateOf(initial.requireConfirmationForSensitive) }

    var openRouterKey by remember { mutableStateOf("") }
    var groqKey by remember { mutableStateOf("") }
    var githubKey by remember { mutableStateOf("") }
    var githubPreview by remember { mutableStateOf(SecureStore.fingerprint(SecureStore.load(ctx, com.yanis.arc.data.Atelier.KEY_NAME))) }
    var customKey by remember { mutableStateOf("") }

    var hasOpenRouter by remember { mutableStateOf(initial.hasOpenRouterKey) }
    var hasGroq by remember { mutableStateOf(initial.hasGroqKey) }
    var hasCustom by remember { mutableStateOf(initial.hasCustomKey) }

    // Aperçu des clés réellement rangées sur le téléphone : « sk-or-…a1b2 ».
    var openRouterPreview by remember { mutableStateOf(AiConfigStore.keyPreview(ctx, AiProvider.OPENROUTER.id)) }
    var groqPreview by remember { mutableStateOf(AiConfigStore.keyPreview(ctx, AiProvider.GROQ.id)) }
    var customPreview by remember { mutableStateOf(AiConfigStore.keyPreview(ctx, AiProvider.CUSTOM.id)) }

    // Message propre aux clés : il DIT si l'enregistrement a réussi ou échoué.
    var keyMessage by remember { mutableStateOf<String?>(null) }
    var keyMessageOk by remember { mutableStateOf(true) }

    // État du coffre, testé une fois à l'ouverture de l'écran.
    val vaultLine = remember { AiConfigStore.vaultStatus(ctx) }

    // Liste RÉELLE des modèles du fournisseur, demandée au service.
    // Les catalogues écrits à la main vieillissent vite ; seule cette liste dit
    // quels identifiants la clé de l'utilisateur peut vraiment appeler.
    var liveModels by remember { mutableStateOf<List<String>?>(null) }
    var liveModelsError by remember { mutableStateOf<String?>(null) }
    var loadingModels by remember { mutableStateOf(false) }
    var lastModelMessage by remember { mutableStateOf<String?>(null) }

    var testResult by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var memoryItems by remember { mutableStateOf(assistant.memory.all().entries.map { it.key to it.value }) }
    var permissions by remember { mutableStateOf(assistant.controller.permissionReport()) }

    // v52 — panneau COMMS : notifications persistantes et applications surveillées
    var showPersistent by remember { mutableStateOf(NotifPrefs.showPersistent(ctx)) }
    var notifFilter by remember { mutableStateOf(assistant.controller.notificationFilterSummary()) }

    // v53 — routines automatiques
    var routines by remember { mutableStateOf(RoutineStore.all(ctx)) }
    var routineMessage by remember { mutableStateOf<String?>(null) }

    // Lot A (v59) — minuteurs, chronos et rappels persistants
    var timerRemainingMs by remember { mutableStateOf(TimerStore.remainingMs(ctx)) }
    var stopwatchElapsedMs by remember {
        mutableStateOf(if (TimerStore.stopwatchRunning(ctx)) TimerStore.stopwatchElapsedMs(ctx) else -1L)
    }
    var pendingReminders by remember { mutableStateOf(ReminderStore.pendingItems(ctx)) }
    // Lot B (v60) — widget écran d'accueil
    var widgetMessage by remember { mutableStateOf<String?>(null) }
    // Lot C (v61) — verrouillage à 4 chiffres
    var pinEnabled by remember { mutableStateOf(PinLockStore.isEnabled(ctx)) }
    var pinLockReactor by remember { mutableStateOf(PinLockStore.lockReactor(ctx)) }
    var showPinSetup by remember { mutableStateOf(false) }
    var pinStatusMessage by remember { mutableStateOf<String?>(null) }

    val wakePrefs = remember { WakePrefs.load(ctx) }
    var wakeEnabled by remember { mutableStateOf(assistant.wakeEnabled) }
    var preferOffline by remember { mutableStateOf(wakePrefs.preferOffline) }
    var screenOff by remember { mutableStateOf(wakePrefs.listenWhenScreenOff) }
    var duringMusic by remember { mutableStateOf(wakePrefs.listenDuringMusic) }
    var sensitivity by remember { mutableStateOf(wakePrefs.sensitivity) }
    var wakeMessage by remember { mutableStateOf<String?>(null) }
    var overlayGranted by remember { mutableStateOf(assistant.controller.canDrawOverlays()) }

    // L'état affiché vient du service et du stockage réel, pas d'une intention optimiste.
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(1200)
            wakeEnabled = WakePrefs.enabled(ctx)
            assistant.refreshWakeStatus()
            permissions = assistant.controller.permissionReport()
            timerRemainingMs = TimerStore.remainingMs(ctx)
            stopwatchElapsedMs =
                if (TimerStore.stopwatchRunning(ctx)) TimerStore.stopwatchElapsedMs(ctx) else -1L
            pendingReminders = ReminderStore.pendingItems(ctx)
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = y.holo,
        unfocusedBorderColor = y.line,
        focusedTextColor = y.ink,
        unfocusedTextColor = y.ink,
        cursorColor = y.holo,
        focusedLabelColor = y.holo,
        unfocusedLabelColor = y.inkFaint,
        focusedContainerColor = y.bg1.copy(alpha = 0.6f),
        unfocusedContainerColor = y.bg1.copy(alpha = 0.6f)
    )

    /** Réglages seuls (mode, fournisseur, modèle…). Ne touche pas aux clés. */
    fun persistSettings() {
        AiConfigStore.save(
            ctx,
            assistant.aiSettings.copy(
                enabled = mode != ArenaMode.LOCAL,
                mode = mode,
                primaryProvider = provider,
                model = model.trim(),
                customBaseUrl = customUrl.trim(),
                synthesisProvider = if (provider != AiProvider.CUSTOM.id) provider else assistant.aiSettings.synthesisProvider,
                synthesisModel = synthesisModel.trim(),
                drafters = drafters,
                voiceReplies = voiceReplies,
                requireConfirmationForSensitive = confirmSensitive
            )
        )
        assistant.reloadSettings()
    }

    /**
     * Range UNE clé et vérifie qu'elle est relisible.
     */
    fun saveKeyNow(providerId: String, switchActiveProvider: Boolean = true): Boolean {
        val typed = when (providerId) {
            AiProvider.OPENROUTER.id -> openRouterKey
            AiProvider.GROQ.id -> groqKey
            else -> customKey
        }
        val clean = SecureStore.sanitize(typed)
        val actualProvider = when {
            clean.startsWith("gsk_") -> AiProvider.GROQ.id
            clean.startsWith("sk-or-") -> AiProvider.OPENROUTER.id
            else -> providerId
        }
        val label = AiProvider.byId(actualProvider).label
        if (clean.isEmpty()) {
            keyMessageOk = false
            keyMessage = "Rien à ranger : la case $label est vide."
            return false
        }

        val wrote = AiConfigStore.saveKey(ctx, actualProvider, clean)
        val reread = AiConfigStore.apiKeyFor(ctx, actualProvider) == clean
        if (!wrote || !reread) {
            keyMessageOk = false
            keyMessage = "ÉCHEC $label : le téléphone n'a pas voulu ranger la clé. " +
                    "Vérifie l'espace libre, réessaie, ou passe par le relais serveur (server/)."
            return false
        }

        // Vide la zone de saisie temporaire une fois la clé vérifiée dans le coffre :
        // évite qu'un appui ultérieur sur ENREGISTRER n'écrase le fournisseur choisi.
        when (providerId) {
            AiProvider.OPENROUTER.id -> openRouterKey = ""
            AiProvider.GROQ.id -> groqKey = ""
            else -> customKey = ""
        }

        hasOpenRouter = !AiConfigStore.apiKeyFor(ctx, AiProvider.OPENROUTER.id).isNullOrBlank()
        hasGroq = !AiConfigStore.apiKeyFor(ctx, AiProvider.GROQ.id).isNullOrBlank()
        hasCustom = !AiConfigStore.apiKeyFor(ctx, AiProvider.CUSTOM.id).isNullOrBlank()
        openRouterPreview = AiConfigStore.keyPreview(ctx, AiProvider.OPENROUTER.id)
        groqPreview = AiConfigStore.keyPreview(ctx, AiProvider.GROQ.id)
        customPreview = AiConfigStore.keyPreview(ctx, AiProvider.CUSTOM.id)
        val preview = AiConfigStore.keyPreview(ctx, actualProvider)

        if (switchActiveProvider && actualProvider != AiProvider.CUSTOM.id) {
            if (mode == ArenaMode.LOCAL) mode = ArenaMode.SOLO
            provider = actualProvider
            val chosenProvider = ArenaCatalog.byModelId(model.trim())?.provider
            if (model.isBlank() || (chosenProvider != null && chosenProvider != actualProvider)) {
                model = defaultModelFor(actualProvider)
            }
            val synthProvider = ArenaCatalog.byModelId(synthesisModel.trim())?.provider
            if (synthesisModel.isBlank() || (synthProvider != null && synthProvider != actualProvider)) {
                synthesisModel = defaultModelFor(actualProvider)
            }
        }
        persistSettings()

        val hardware = AiConfigStore.keyIsHardwareBacked(ctx, actualProvider)
        keyMessageOk = true
        keyMessage = "$label rangée et relue ($preview)" +
                if (hardware) " · chiffrement matériel." else " · coffre de secours, sans chiffrement matériel."
        if (actualProvider != providerId) {
            keyMessage = "$keyMessage (reconnue automatiquement comme clé $label)."
        }
        if (actualProvider != AiProvider.CUSTOM.id) {
            keyMessage = "$keyMessage Moteur actif : ${AiProvider.byId(provider).label} · $model"
        }
        return true
    }

    /** Bouton global : réglages + toutes les clés tapées, SANS écraser le fournisseur/modèle choisi. */
    fun persist() {
        var allKeysOk = true
        if (SecureStore.sanitize(openRouterKey).isNotEmpty()) {
            allKeysOk = saveKeyNow(AiProvider.OPENROUTER.id, switchActiveProvider = false) && allKeysOk
        }
        if (SecureStore.sanitize(groqKey).isNotEmpty()) {
            allKeysOk = saveKeyNow(AiProvider.GROQ.id, switchActiveProvider = false) && allKeysOk
        }
        if (SecureStore.sanitize(customKey).isNotEmpty()) {
            allKeysOk = saveKeyNow(AiProvider.CUSTOM.id, switchActiveProvider = false) && allKeysOk
        }
        persistSettings()
        val reloaded = assistant.aiSettings
        hasOpenRouter = reloaded.hasOpenRouterKey
        hasGroq = reloaded.hasGroqKey
        hasCustom = reloaded.hasCustomKey
        openRouterPreview = AiConfigStore.keyPreview(ctx, AiProvider.OPENROUTER.id)
        groqPreview = AiConfigStore.keyPreview(ctx, AiProvider.GROQ.id)
        customPreview = AiConfigStore.keyPreview(ctx, AiProvider.CUSTOM.id)
        status = if (allKeysOk) {
            when {
                reloaded.mode == ArenaMode.LOCAL ->
                    "Réglages enregistrés · mode local, aucune clé utilisée."
                reloaded.isConfigured ->
                    "Réglages enregistrés · moteur prêt : " +
                            "${AiProvider.byId(reloaded.primaryProvider).label} · ${reloaded.model}"
                else ->
                    "Réglages enregistrés · aucune clé rangée pour " +
                            "${AiProvider.byId(reloaded.primaryProvider).label}."
            }
        } else {
            "Attention : une clé n'a pas pu être rangée (détail plus bas)."
        }
    }

    /**
     * Enregistrement IMMÉDIAT des réglages (zéro délai de 400 ms qui perdait
     * le choix si l'utilisateur touchait FERMER aussitôt) + sauvegarde garantie
     * à la fermeture de l'écran.
     */
    var autoSaveArmed by remember { mutableStateOf(false) }
    LaunchedEffect(mode, provider, model, customUrl, synthesisModel, drafters, voiceReplies, confirmSensitive) {
        if (!autoSaveArmed) {
            autoSaveArmed = true
        } else {
            persistSettings()
            if (mode != ArenaMode.LOCAL) {
                lastModelMessage = "Appliqué : ${AiProvider.byId(provider).label} · ${model.trim()}"
            } else {
                lastModelMessage = "Mode local actif."
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            persistSettings()
        }
    }

    fun testConnection() {
        testing = true
        testResult = null
        scope.launch {
            val typed = when (provider) {
                AiProvider.OPENROUTER.id -> openRouterKey
                AiProvider.GROQ.id -> groqKey
                else -> customKey
            }
            val key = SecureStore.sanitize(typed).ifBlank { AiConfigStore.apiKeyFor(ctx, provider) }
            if (key.isNullOrBlank()) {
                testing = false
                testResult = "Aucune clé rangée pour ${AiProvider.byId(provider).label}. " +
                        "Colle-la dans la case, puis appuie sur ENREGISTRER."
                return@launch
            }
            val base = if (provider == AiProvider.CUSTOM.id) customUrl.trim()
            else AiProvider.byId(provider).baseUrl
            val result = withContext(Dispatchers.IO) {
                OpenAiCompatClient(
                    baseUrl = base,
                    apiKey = key,
                    model = model.trim(),
                    temperature = 0.2,
                    maxTokens = 40
                ).chat(listOf(ChatMsg("user", "Réponds uniquement par le mot : prêt")), null)
            }
            testing = false
            testResult = when (result) {
                is LlmOutcome.Ok ->
                    "Connexion réussie (${AiProvider.byId(provider).label}). " +
                            "Réponse : ${result.reply.content.take(60)}"
                is LlmOutcome.Failure ->
                    "Échec : ${result.message} — ${result.technical}"
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(y.bg0.copy(alpha = 0.99f))
    ) {
        // Réglages rangés en 8 cartes. Rien n'est supprimé : chaque réglage est dans une seule carte.
        var page by remember { mutableStateOf<SettingsPage?>(null) }
        val scrolls = remember { HashMap<SettingsPage?, androidx.compose.foundation.ScrollState>() }
        val leave: () -> Unit = { persist(); if (page == null) onClose() else { status = null; page = null } }
        androidx.activity.compose.BackHandler { leave() }

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scrolls.getOrPut(page) { androidx.compose.foundation.ScrollState(0) })
                .padding(horizontal = 18.dp, vertical = 18.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    page?.let { "‹  ${it.title.uppercase()}" } ?: "RÉGLAGES",
                    style = titleStyle, color = y.holo,
                    modifier = Modifier.weight(1f).clickable(enabled = page != null) { leave() }.padding(vertical = 6.dp)
                )
                Text(
                    "FERMER",
                    style = sectionStyle,
                    color = y.alert,
                    modifier = Modifier.clickable {
                        persist()
                        onClose()
                    }.padding(vertical = 6.dp)
                )
            }
            Spacer(Modifier.height(10.dp))

            if (page == null) SettingsHome { page = it }

            if (page != SettingsPage.KEYS) {
                status?.let {
                    Text(it, style = noteStyle, color = y.holo)
                    Spacer(Modifier.height(8.dp))
                }
            }

            if (page == SettingsPage.KEYS) {
            GeminiKeySection()
            Spacer(Modifier.height(16.dp))
            SectionLabel("MOTEUR DE SECOURS (GROQ, OPENROUTER)")

            // v83 — Bandeau d'état réel + bascule directe 1 clic vers Qwen3.8 27B · Groq gratuit
            Column(
                Modifier
                    .fillMaxWidth()
                    .border(BorderStroke(1.dp, Color(0xFFF5B841).copy(alpha = 0.75f)), RoundedCornerShape(4.dp))
                    .background(Color(0xFFF5B841).copy(alpha = 0.08f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(
                    "MOTEUR ACTUELLEMENT ACTIF : ${assistant.engineLabel}",
                    style = sectionStyle,
                    color = if (mode == ArenaMode.LOCAL) y.accent2 else y.holo
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Clé Groq : ${if (hasGroq) "✓ rangée ($groqPreview)" else "absente"}  ·  " +
                            "Clé OpenRouter : ${if (hasOpenRouter) "✓ rangée ($openRouterPreview)" else "absente"}",
                    style = noteStyle,
                    color = y.inkDim
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton("ACTIVER QWEN3.8 27B · GROQ GRATUIT", Color(0xFFF5B841)) {
                        mode = ArenaMode.SOLO
                        provider = AiProvider.GROQ.id
                        model = "qwen/qwen3.8-27b"
                        synthesisModel = "qwen/qwen3.8-27b"
                        persist()
                        testConnection()
                    }
                    ActionButton("TESTER CONNEXION", y.holo) {
                        persist()
                        testConnection()
                    }
                }
                if (testing) {
                    Spacer(Modifier.height(6.dp))
                    Text("Vérification en direct avec ${AiProvider.byId(provider).label}…", style = noteStyle, color = y.holo)
                }
                testResult?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        it,
                        style = noteStyle,
                        color = if (it.startsWith("Connexion")) y.holo else y.alert
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                "En mode local, YANIS comprend les commandes de l'appareil sans réseau. " +
                        "Avec l'arène, il tient une conversation libre et combine plusieurs modèles.",
                style = noteStyle, color = y.inkDim
            )

            // ------------------------------------------------ MODE
            Spacer(Modifier.height(14.dp))
            SectionLabel("FAÇON DE RÉPONDRE")
            ArenaMode.entries.forEach { m ->
                val selected = mode == m
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                        .border(
                            BorderStroke(1.dp, if (selected) y.holo else y.line),
                            RoundedCornerShape(2.dp)
                        )
                        .background(
                            if (selected) y.holo.copy(alpha = 0.10f) else Color.Transparent
                        )
                        .clickable { mode = m }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (selected) "◉" else "○",
                        style = sectionStyle,
                        color = if (selected) y.holo else y.inkFaint
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.label, style = sectionStyle, color = if (selected) y.holo else y.ink)
                        Text(m.note, style = noteStyle, color = y.inkFaint)
                    }
                }
            }

            if (mode != ArenaMode.LOCAL) {
                // ------------------------------------------------ MODÈLE
                Spacer(Modifier.height(18.dp))
                SectionLabel("FOURNISSEUR ET MODÈLE PRINCIPAL")

                Row(Modifier.fillMaxWidth()) {
                    AiProvider.all.forEach { p ->
                        val selected = provider == p.id
                        Box(
                            Modifier
                                .padding(end = 6.dp)
                                .weight(1f)
                                .border(
                                    BorderStroke(1.dp, if (selected) y.holo else y.line),
                                    RoundedCornerShape(2.dp)
                                )
                                .clickable {
                                    provider = p.id
                                    model = defaultModelFor(p.id)
                                    synthesisModel = defaultModelFor(p.id)
                                    // La liste officielle de l'ancien fournisseur
                                    // ne vaut plus rien : on l'efface.
                                    liveModels = null
                                    liveModelsError = null
                                }
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                p.label,
                                style = sectionStyle,
                                color = if (selected) y.holo else y.inkDim
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text("Catalogue ARÈNE — ${AiProvider.byId(provider).label}",
                    style = sectionStyle, color = y.inkFaint)
                Spacer(Modifier.height(6.dp))
                val catalogModels = ArenaCatalog.forProvider(provider).ifEmpty {
                    ArenaCatalog.freeModels()
                }
                catalogModels.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth()) {
                        pair.forEach { m ->
                            val selected = model == m.id
                            Box(
                                Modifier
                                    .padding(end = 6.dp, bottom = 6.dp)
                                    .weight(1f)
                                    .border(
                                        BorderStroke(1.dp, if (selected) y.holo else y.line),
                                        RoundedCornerShape(2.dp)
                                    )
                                    .clickable { model = m.id }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Column {
                                    Text(
                                        m.label,
                                        style = sectionStyle,
                                        color = if (selected) y.holo else y.ink
                                    )
                                    Text(
                                        if (m.free) "gratuit" else "payant",
                                        style = sectionStyle,
                                        color = y.inkFaint
                                    )
                                }
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }

                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text("Identifiant exact du modèle", style = noteStyle) },
                    singleLine = true,
                    textStyle = noteStyle.copy(color = y.ink),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                // Ligne de vérité : ce qui sera réellement envoyé au service.
                Spacer(Modifier.height(6.dp))
                Text(
                    "MODÈLE ACTIF : ${AiProvider.byId(provider).label} · ${model.trim()}",
                    style = sectionStyle,
                    color = y.holo
                )

                // --- Liste réellement servie par le fournisseur ---
                Spacer(Modifier.height(8.dp))
                ActionButton("VOIR LES MODÈLES DISPONIBLES (LISTE OFFICIELLE)", y.accent2) {
                    loadingModels = true
                    liveModels = null
                    liveModelsError = null
                    scope.launch {
                        val typed = when (provider) {
                            AiProvider.OPENROUTER.id -> openRouterKey
                            AiProvider.GROQ.id -> groqKey
                            else -> customKey
                        }
                        val key = SecureStore.sanitize(typed)
                            .ifBlank { AiConfigStore.apiKeyFor(ctx, provider) }
                        val base = if (provider == AiProvider.CUSTOM.id) customUrl.trim()
                        else AiProvider.byId(provider).baseUrl
                        when (val res = ModelCatalogApi.list(base, key)) {
                            is ModelsOutcome.Ok -> {
                                liveModels = res.ids
                                liveModelsError = null
                            }
                            is ModelsOutcome.Failure -> {
                                liveModels = null
                                liveModelsError = "${res.message} ${res.technical}"
                            }
                        }
                        loadingModels = false
                    }
                }
                if (loadingModels) {
                    Spacer(Modifier.height(6.dp))
                    Text("Lecture de la liste…", style = noteStyle, color = y.holo)
                }
                liveModelsError?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, style = noteStyle, color = y.alert)
                }
                liveModels?.let { ids ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Modèles que ta clé peut appeler (${ids.size}) — touche-en un pour le choisir :",
                        style = noteStyle, color = y.inkDim
                    )
                    Spacer(Modifier.height(6.dp))
                    ids.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth()) {
                            pair.forEach { id ->
                                val selected = model.trim() == id
                                Box(
                                    Modifier
                                        .padding(end = 6.dp, bottom = 6.dp)
                                        .weight(1f)
                                        .border(
                                            BorderStroke(1.dp, if (selected) y.holo else y.line),
                                            RoundedCornerShape(2.dp)
                                        )
                                        .clickable { model = id }
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        id,
                                        style = sectionStyle,
                                        color = if (selected) y.holo else y.ink
                                    )
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                lastModelMessage?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(it, style = noteStyle, color = y.inkFaint)
                }

                if (provider == AiProvider.CUSTOM.id) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = customUrl,
                        onValueChange = { customUrl = it },
                        label = { Text("Adresse de base du relais (…/v1)", style = noteStyle) },
                        singleLine = true,
                        textStyle = noteStyle.copy(color = y.ink),
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (mode == ArenaMode.COLLABORATION) {
                    Spacer(Modifier.height(12.dp))
                    Text("Rédacteurs en parallèle", style = sectionStyle, color = y.inkFaint)
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1, 2, 3).forEach { n ->
                            val selected = drafters == n
                            Box(
                                Modifier
                                    .border(
                                        BorderStroke(1.dp, if (selected) y.holo else y.line),
                                        RoundedCornerShape(2.dp)
                                    )
                                    .clickable { drafters = n }
                                    .padding(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    n.toString(),
                                    style = sectionStyle,
                                    color = if (selected) y.holo else y.inkDim
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = synthesisModel,
                        onValueChange = { synthesisModel = it },
                        label = { Text("Modèle synthétiseur (ex. openrouter/free)", style = noteStyle) },
                        singleLine = true,
                        textStyle = noteStyle.copy(color = y.ink),
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Les actions ne sont jamais demandées à plusieurs modèles : " +
                                "un seul planificateur agit, les autres rédigent, " +
                                "puis le synthétiseur rédige la réponse à partir des résultats réels.",
                        style = noteStyle, color = y.inkFaint
                    )
                }

                // ------------------------------------------------ CLÉS
                Spacer(Modifier.height(18.dp))
                SectionLabel("CLÉS DU MOTEUR DE SECOURS")

                // État vrai du coffre : plus de « enregistré » sans preuve.
                Text(vaultLine, style = noteStyle, color = y.holo)
                Spacer(Modifier.height(8.dp))

                KeyField(
                    label = "OpenRouter  (sk-or-…)",
                    value = openRouterKey,
                    onValueChange = { openRouterKey = it },
                    saved = hasOpenRouter,
                    preview = openRouterPreview,
                    colors = fieldColors,
                    onErase = {
                        AiConfigStore.clearKey(ctx, AiProvider.OPENROUTER.id)
                        hasOpenRouter = false
                        openRouterPreview = ""
                        openRouterKey = ""
                        assistant.reloadSettings()
                        status = "Clé OpenRouter effacée du téléphone."
                    },
                    onSave = { saveKeyNow(AiProvider.OPENROUTER.id) }
                )
                KeyField(
                    label = "Groq  (gsk_…)",
                    value = groqKey,
                    onValueChange = { groqKey = it },
                    saved = hasGroq,
                    preview = groqPreview,
                    colors = fieldColors,
                    onErase = {
                        AiConfigStore.clearKey(ctx, AiProvider.GROQ.id)
                        hasGroq = false
                        groqPreview = ""
                        groqKey = ""
                        assistant.reloadSettings()
                        status = "Clé Groq effacée du téléphone."
                    },
                    onSave = { saveKeyNow(AiProvider.GROQ.id) }
                )
                KeyField(
                    label = "GitHub, atelier des projets  (github_pat_…)",
                    value = githubKey,
                    onValueChange = { githubKey = it },
                    saved = githubPreview.isNotEmpty(),
                    preview = githubPreview,
                    colors = fieldColors,
                    onErase = {
                        SecureStore.clear(ctx, com.yanis.arc.data.Atelier.KEY_NAME)
                        githubPreview = ""
                        githubKey = ""
                        status = "Clé GitHub effacée du téléphone."
                    },
                    onSave = {
                        val clean = SecureStore.sanitize(githubKey)
                        if (clean.isEmpty()) {
                            // rien à ranger
                        } else if (!clean.startsWith("github_pat_")) {
                            keyMessage = "Une clé GitHub limitée à l'atelier commence par github_pat_. Celle-ci n'est pas rangée."
                            keyMessageOk = false
                        } else {
                            val ok = SecureStore.save(ctx, com.yanis.arc.data.Atelier.KEY_NAME, clean)
                            if (ok) { githubPreview = SecureStore.fingerprint(clean); githubKey = "" }
                            keyMessage = if (ok) "✓ Clé GitHub rangée." else "La clé GitHub n'a pas pu être rangée."
                            keyMessageOk = ok
                        }
                    }
                )
                if (provider == AiProvider.CUSTOM.id) {
                    KeyField(
                        label = "Jeton du relais YANIS",
                        value = customKey,
                        onValueChange = { customKey = it },
                        saved = hasCustom,
                        preview = customPreview,
                        colors = fieldColors,
                        onErase = {
                            AiConfigStore.clearKey(ctx, AiProvider.CUSTOM.id)
                            hasCustom = false
                            customPreview = ""
                            customKey = ""
                            assistant.reloadSettings()
                            status = "Jeton du relais effacé."
                        },
                        onSave = { saveKeyNow(AiProvider.CUSTOM.id) }
                    )
                }

                keyMessage?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        it,
                        style = noteStyle,
                        color = if (keyMessageOk) y.holo else y.alert
                    )
                }

                Text(
                    "Dès que le champ est rempli, la clé est rangée toute seule après une " +
                            "seconde, et la ligne ✓ RANGÉE confirme qu'elle a bien été relue " +
                            "depuis le téléphone. Quand le Keystore matériel répond, elle y est " +
                            "chiffrée ; sinon YANIS le signale et la garde en secours pour " +
                            "qu'elle reste utilisable. Jamais dans le code, jamais dans un " +
                            "fichier du projet. Le relais serveur (dossier server/) reste la " +
                            "méthode la plus sûre : la clé ne quitte alors jamais le serveur.",
                    style = noteStyle, color = y.inkFaint
                )

                // ------------------------------------------------ TEST
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton("ENREGISTRER", y.holo) { persist() }
                    ActionButton("TESTER LA CONNEXION", y.accent2) { testConnection() }
                }
                if (testing) {
                    Spacer(Modifier.height(8.dp))
                    Text("Test en cours…", style = noteStyle, color = y.holo)
                }
                testResult?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        it,
                        style = noteStyle,
                        color = if (it.startsWith("Connexion")) y.holo else y.alert
                    )
                }
                status?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, style = noteStyle, color = y.inkDim)
                }
            } else {
                Spacer(Modifier.height(10.dp))
                Text(
                    "Aucune clé nécessaire. Les commandes de l'appareil fonctionnent hors ligne. " +
                            "Les cases de clés d'API apparaissent dès que tu choisis SOLO ou " +
                            "COLLABORATION.",
                    style = noteStyle, color = y.inkDim
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Attention : en mode LOCAL, AUCUN modèle n'est utilisé — le modèle choisi " +
                            "plus haut est ignoré. Pour parler à Qwen ou à GPT-OSS, choisis SOLO.",
                    style = noteStyle, color = y.accent2
                )
                ActionButton("ENREGISTRER LE MODE LOCAL", y.holo) { persist() }
                status?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, style = noteStyle, color = y.inkDim)
                }

            }

            } // fin KEYS

            if (page == SettingsPage.VOICE) {
            HologramSection()
            Spacer(Modifier.height(18.dp))
            GeminiVoiceSection()
            Spacer(Modifier.height(16.dp))
                WakeSection(
                    enabled = wakeEnabled,
                    status = assistant.wakeStatus,
                    preferOffline = preferOffline,
                    screenOff = screenOff,
                    overlayGranted = overlayGranted,
                    message = wakeMessage,
                    onToggle = { want ->
                        val ok = assistant.setWakeEnabled(want)
                        wakeEnabled = want && ok
                        if (!want) {
                            wakeMessage = "Écoute arrêtée. Le micro est libéré."
                        } else if (!ok) {
                            wakeMessage = "Autorise d'abord le microphone."
                        } else {
                            wakeMessage = "Écoute lancée : dis « Yanis »."
                        }
                    },
                    onPreferOffline = {
                        preferOffline = it
                        assistant.setWakePreferences(it, screenOff)
                    },
                    onScreenOff = {
                        screenOff = it
                        assistant.setWakePreferences(preferOffline, it)
                    },
                    duringMusic = duringMusic,
                    onDuringMusic = {
                        duringMusic = it
                        assistant.setWakeDuringMusic(it)
                    },
                    sensitivity = sensitivity,
                    onSensitivity = {
                        sensitivity = it
                        assistant.setWakeSensitivity(it)
                    },
                    onOverlayPermission = {
                        assistant.controller.requestOverlayPermission()
                        wakeMessage = "Autorise « Affichage par-dessus les autres applications », " +
                                "puis reviens ici."
                    }
                )
            Spacer(Modifier.height(16.dp))
            SectionLabel("VOIX DU TÉLÉPHONE, EN SECOURS")
            ToggleRow(
                title = "Réponses prononcées",
                subtitle = "Utilise la synthèse vocale française du téléphone.",
                checked = voiceReplies,
                onChange = {
                    voiceReplies = it
                    AiConfigStore.save(ctx, assistant.aiSettings.copy(voiceReplies = it))
                    assistant.reloadSettings()
                },
                accent = y.holo
            )
            VoiceChoiceSection()
            Spacer(Modifier.height(12.dp))
            }

            if (page == SettingsPage.ALERTS) {
            // ------------------------------------------------ COMMS (v52)
            Spacer(Modifier.height(14.dp))
            SectionLabel("PANNEAU COMMS & NOTIFICATIONS")
            ToggleRow(
                title = "Lire aussi les notifications persistantes",
                subtitle = "Chronos, séances, navigation : sans cela YANIS n'y voit rien. " +
                        "Elles sont marquées « permanente » dans le panneau.",
                checked = showPersistent,
                onChange = {
                    showPersistent = it
                    NotifPrefs.setShowPersistent(ctx, it)
                },
                accent = y.holo
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Applications surveillées : $notifFilter",
                style = noteStyle, color = y.inkDim
            )
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("TOUT SURVEILLER", y.holo) {
                    assistant.controller.setNotificationFilter(null)
                    notifFilter = assistant.controller.notificationFilterSummary()
                }
                ActionButton("LIRE LES NOTIFICATIONS", y.accent2) {
                    status = assistant.controller.readNotifications().spoken
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "« Réponds à Julie : j'arrive » fonctionne seulement si l'application " +
                        "propose une réponse rapide. Sinon YANIS le dit, il ne fait pas semblant.",
                style = noteStyle, color = y.inkFaint
            )

            Spacer(Modifier.height(16.dp))
            MorningBriefingSection()
            Spacer(Modifier.height(16.dp))
            ProactiveSection(sport = false)
            // ------------------------------------------------ ROUTINES (v53)
            Spacer(Modifier.height(16.dp))
            SectionLabel("ROUTINES AUTOMATIQUES")
            Text(
                "Une routine rejoue un scénario déjà connu, sans texte libre et sans modèle. " +
                        "Elle ne demande plus confirmation : c'est sa création qui vaut accord.",
                style = noteStyle, color = y.inkDim
            )
            Spacer(Modifier.height(6.dp))
            if (routines.isEmpty()) {
                Text(
                    "Aucune routine. Dis par exemple : « quand je branche le chargeur, " +
                            "mode concentration » ou « chaque jour à 23 h, mode sommeil ».",
                    style = noteStyle, color = y.inkFaint
                )
            } else {
                routines.forEach { r ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(r.describe(), style = noteStyle, color = y.ink, modifier = Modifier.weight(1f))
                        ActionButton("RETIRER", y.alert) {
                            assistant.controller.removeRoutine(r.trigger)
                            routines = RoutineStore.all(ctx)
                            routineMessage = "Routine retirée."
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("RAFRAÎCHIR", y.inkDim) {
                    routines = RoutineStore.all(ctx)
                }
                ActionButton("TOUT SUPPRIMER", y.alert) {
                    assistant.controller.clearRoutines()
                    routines = RoutineStore.all(ctx)
                    routineMessage = "Toutes les routines sont supprimées."
                }
            }
            routineMessage?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, style = noteStyle, color = y.holo)
            }
            Text(
                "Limite honnête : une routine qui doit OUVRIR une application ne peut pas " +
                        "le faire en arrière-plan (Android l'interdit). Elle est mise en attente " +
                        "et repart dès que YANIS revient à l'écran. Les actions sans écran " +
                        "(Ne pas déranger, luminosité, volume, musique) s'exécutent tout de suite.",
                style = noteStyle, color = y.inkFaint
            )

            // ------------------------------------------------ MINUTEURS / RAPPELS (Lot A)
            Spacer(Modifier.height(16.dp))
            SectionLabel("MINUTEURS, CHRONOS ET RAPPELS")
            if (!assistant.controller.hasExactAlarmAccess()) {
                Text(
                    "⚠ « Alarmes et rappels précis » n'est pas encore accordée : Android 14 " +
                            "peut retarder la sonnerie écran éteint.",
                    style = noteStyle, color = y.alert
                )
                Spacer(Modifier.height(4.dp))
                ActionButton("AUTORISER LES ALARMES PRÉCISES", y.holo) {
                    assistant.controller.requestExactAlarmAccess()
                }
                Spacer(Modifier.height(6.dp))
            }
            if (timerRemainingMs > 0L) {
                val lbl = TimerStore.label(ctx)
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Minuteur" + (if (lbl.isBlank()) "" else " ($lbl)") +
                                " · reste ${TimerStore.humanDuration(timerRemainingMs)}",
                        style = noteStyle, color = y.holo, modifier = Modifier.weight(1f)
                    )
                    ActionButton("ANNULER", y.alert) {
                        TimerStore.cancel(ctx)
                        timerRemainingMs = 0L
                    }
                }
            } else {
                Text("Aucun minuteur en cours.", style = noteStyle, color = y.inkDim)
            }
            if (stopwatchElapsedMs >= 0L) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Chrono en cours · ${TimerStore.humanDuration(stopwatchElapsedMs)}",
                        style = noteStyle, color = y.accent2, modifier = Modifier.weight(1f)
                    )
                    ActionButton("ARRÊTER", y.alert) {
                        val elapsed = TimerStore.stopStopwatch(ctx)
                        stopwatchElapsedMs = -1L
                        status = "Chrono arrêté : ${TimerStore.humanDuration(elapsed)}."
                    }
                }
            }
            if (pendingReminders.isEmpty()) {
                Text("Aucun rappel ni réveil parlé en attente.", style = noteStyle, color = y.inkDim)
            } else {
                pendingReminders.forEach { rem ->
                    val kind = if (rem.speak) "Réveil parlé" else rem.text
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${TimerStore.clockOf(rem.at)} · $kind",
                            style = noteStyle, color = y.ink, modifier = Modifier.weight(1f)
                        )
                        ActionButton("RETIRER", y.alert) {
                            ReminderStore.removeById(ctx, rem.id)
                            pendingReminders = ReminderStore.pendingItems(ctx)
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                ActionButton("ANNULER TOUS LES RAPPELS", y.alert) {
                    ReminderStore.clear(ctx)
                    pendingReminders = emptyList()
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "Les minuteurs, chronos, rappels et réveils parlés sont écrits sur le téléphone " +
                        "et reprogrammés automatiquement après un redémarrage ou une mise à jour. " +
                        "Si une échéance tombe pendant que le téléphone est complètement éteint, " +
                        "YANIS l'affiche en notification dès le rallumage.",
                style = noteStyle, color = y.inkFaint
            )

            }

            if (page == SettingsPage.SPORT) {
            ProactiveSection(sport = true)
            Spacer(Modifier.height(16.dp))
            SectionLabel("YANIS HANDISPORT")
            Text("Se pilote à la voix : enregistrer un résultat, consulter un athlète, annuler le dernier résultat. Aucun réglage ici.", style = noteStyle, color = y.inkDim)
            }

            if (page == SettingsPage.WATCH) {
                GearWatchSection(ctx = ctx)
            Spacer(Modifier.height(16.dp))
                Text("Nouvelle montre : ouvre sa page YANIS, puis dis « autorise la montre ». Pour couper tous les accès : « retire la montre ».", style = noteStyle, color = y.inkDim)
            }

            if (page == SettingsPage.MEMORY) {
            MemorySection()
            // ------------------------------------------------ DONNÉES
            Spacer(Modifier.height(18.dp))
            SectionLabel("DONNÉES")
            Text(
                "La conversation et les préférences sont enregistrées sur ce téléphone. " +
                        "Avec une IA en ligne, la demande et les échanges récents lui sont transmis ; " +
                        "une préférence peut aussi lui être transmise si elle est utilisée dans la conversation.",
                style = noteStyle, color = y.inkDim
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("EFFACER LA CONVERSATION", y.alert) {
                    assistant.clearConversation()
                    status = "Conversation effacée."
                }
                ActionButton("EFFACER LES PRÉFÉRENCES", y.alert) {
                    assistant.memory.clear()
                    com.yanis.arc.data.Portrait.clear(ctx)
                    com.yanis.arc.data.Manner.clear(ctx)
                    com.yanis.arc.data.Improve.clear(ctx)
                    memoryItems = emptyList()
                    status = "Préférences effacées."
                }
            }
            Spacer(Modifier.height(10.dp))
            SectionLabel("DERNIER TEXTE ENTENDU PAR GEMINI")
            Text(
                ctx.getSharedPreferences("yanis_gemini_ui", android.content.Context.MODE_PRIVATE).getString("last_heard", null)
                    ?: "Rien reçu : la transcription de ta voix ne fonctionne pas encore.",
                style = noteStyle, color = y.inkDim
            )
            Spacer(Modifier.height(10.dp))
            SectionLabel("DERNIÈRE ERREUR GEMINI")
            Text(
                ctx.getSharedPreferences("yanis_gemini_ui", android.content.Context.MODE_PRIVATE).getString("last_error", null) ?: "Aucune.",
                style = noteStyle, color = y.inkDim
            )
            Spacer(Modifier.height(10.dp))
            SectionLabel("CE QUE YANIS RETIENT")
            if (memoryItems.isEmpty()) {
                Text("Rien de retenu pour l'instant. Dis par exemple : « retiens que je prends mon café sans sucre ».", style = noteStyle, color = y.inkDim)
            }
            memoryItems.forEach { (key, value) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (value.startsWith(key, ignoreCase = true)) value else "$key : $value", style = noteStyle, color = y.ink, modifier = Modifier.weight(1f))
                    androidx.compose.material3.TextButton(onClick = {
                        assistant.memory.remove(key)
                        memoryItems = assistant.memory.all().entries.map { it.key to it.value }
                    }) { Text("OUBLIER", color = y.alert, style = noteStyle) }
                }
            }

            // ------------------------------------------------ JOURNAL (v54)
            Spacer(Modifier.height(16.dp))
            SectionLabel("JOURNAL ET NOTES")
            Text(
                assistant.controller.journalToday().spoken,
                style = noteStyle, color = y.inkDim
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("EFFACER LE JOURNAL", y.alert) {
                    assistant.controller.clearJournal()
                    status = "Journal effacé."
                }
                ActionButton("MES NOTES", y.holo) {
                    status = assistant.controller.listNotes().spoken
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "Le journal garde les échecs autant que les réussites : c'est ce qui rend " +
                        "« qu'est-ce que tu as fait aujourd'hui ? » vérifiable. Rien ne sort " +
                        "du téléphone.",
                style = noteStyle, color = y.inkFaint
            )

            }

            if (page == SettingsPage.SAFETY) {
            // ------------------------------------------------ AUTORISATIONS
            Spacer(Modifier.height(14.dp))
            SectionLabel("AUTORISATIONS RÉELLEMENT ACCORDÉES")
            permissions.forEach { (label, granted) ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(label, style = noteStyle, color = y.ink)
                        Text(
                            if (granted) "Accordée" else "Non accordée",
                            style = sectionStyle,
                            color = if (granted) y.holo else y.alert
                        )
                    }
                    if (!granted) {
                        ActionButton("OUVRIR", y.inkDim) {
                            assistant.runPermissionAction(label)
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            ActionButton("RAFRAÎCHIR L'ÉTAT", y.inkDim) {
                permissions = assistant.controller.permissionReport()
                assistant.reloadSettings()
            }
            // ------------------------------------------------ CODE 4 CHIFFRES (Lot C)
            Spacer(Modifier.height(16.dp))
            SectionLabel("VERROUILLAGE À 4 CHIFFRES")
            Text(
                if (pinEnabled) "✓ Code à 4 chiffres actif (empreinte salée et chiffrée dans le coffre)."
                else "Désactivé — les réglages s'ouvrent sans code.",
                style = noteStyle,
                color = if (pinEnabled) y.holo else y.inkDim
            )
            Spacer(Modifier.height(6.dp))
            if (!pinEnabled) {
                ActionButton("ACTIVER UN CODE À 4 CHIFFRES", y.holo) {
                    pinStatusMessage = null
                    showPinSetup = true
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton("CHANGER LE CODE", y.holo) {
                        pinStatusMessage = null
                        showPinSetup = true
                    }
                    ActionButton("DÉSACTIVER LE CODE", y.alert) {
                        PinLockStore.clearPin(ctx)
                        pinEnabled = PinLockStore.isEnabled(ctx)
                        pinLockReactor = PinLockStore.lockReactor(ctx)
                        pinStatusMessage = "Code à 4 chiffres désactivé."
                    }
                }
                Spacer(Modifier.height(6.dp))
                ToggleRow(
                    title = "Demander aussi le code sur l'écran Réacteur",
                    subtitle = "Si actif, quitter l'écran Réacteur demande aussi les 4 chiffres.",
                    checked = pinLockReactor,
                    onChange = {
                        pinLockReactor = it
                        PinLockStore.setLockReactor(ctx, it)
                    },
                    accent = y.holo
                )
            }
            pinStatusMessage?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, style = noteStyle, color = y.holo)
            }

            // ------------------------------------------------ LIMITES
            Spacer(Modifier.height(18.dp))
            SectionLabel("LIMITES SYSTÈME ANDROID")
            Text(
                "• Wi-Fi / Bluetooth : ouverture du panneau officiel Android.\n" +
                        "• Fermeture d'autres apps ou extinction complète réservées au système.",
                style = noteStyle, color = y.inkDim
            )
            }

            if (page == SettingsPage.ADVANCED) {
            VoiceTrialsSection(assistant)
            Spacer(Modifier.height(16.dp))
            AnalysisSection()
            Spacer(Modifier.height(16.dp))
            ArSection()
            Spacer(Modifier.height(16.dp))
            ToggleRow(
                title = "Confirmer les scénarios",
                subtitle = "YANIS annonce la séquence avant de l'exécuter.",
                checked = confirmSensitive,
                onChange = {
                    confirmSensitive = it
                    AiConfigStore.save(
                        ctx, assistant.aiSettings.copy(requireConfirmationForSensitive = it)
                    )
                    assistant.reloadSettings()
                },
                accent = y.holo
            )
            Spacer(Modifier.height(16.dp))
            FillSitesSection()
            // ------------------------------------------------ ACCESSIBILITÉ ARENA
            Spacer(Modifier.height(18.dp))
            SectionLabel("SAISIE ARENA — FACULTATIF")
            Text(
                "Le service d'accessibilité Android est puissant : il peut voir et agir sur des écrans. " +
                    "Après ta demande (par exemple « ouvre Arena et cherche… »), YANIS essaie de remplir le champ de demande sur arena.ai, gemini.google.com ou grok.com " +
                    "dans Chrome, Samsung Internet ou Brave, sans demander une seconde confirmation. Il peut remplacer l'indication Ask anything, " +
                    "et remplacer le brouillon non envoyé déjà présent dans ce champ, même si tu l'as écrit toi-même. L'historique n'est pas effacé. " +
                    "Désactive le service à tout moment dans Android.",
                style = noteStyle, color = y.inkDim
            )
            Spacer(Modifier.height(8.dp))
            ActionButton("OUVRIR ACCESSIBILITÉ ANDROID", y.holo) {
                try {
                    ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: Exception) { status = "Impossible d'ouvrir les réglages d'accessibilité Android." }
            }

            // ------------------------------------------------ WIDGET (Lot B)
            Spacer(Modifier.height(16.dp))
            SectionLabel("WIDGET ÉCRAN D'ACCUEIL ET ÉCRAN EXTERNE")
            Text(
                "Bloc YANIS posable sur l'écran d'accueil Samsung One UI : bouton ◉ PARLER " +
                        "en écoute immédiate, heure et compte à rebours du minuteur/chrono en " +
                        "direct, prochain rappel, état du moteur IA et bouton STOP direct.",
                style = noteStyle, color = y.inkDim
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("ÉPINGLER LE WIDGET", y.holo) {
                    val (_, msg) = com.yanis.arc.YanisWidgetProvider.requestPin(ctx)
                    widgetMessage = msg
                }
                ActionButton("RAFRAÎCHIR LE WIDGET", y.inkDim) {
                    com.yanis.arc.YanisWidgetProvider.refreshAll(ctx)
                    widgetMessage = "Widget mis à jour."
                }
            }
            widgetMessage?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, style = noteStyle, color = y.holo)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "Limite honnête : Android interdit les hologrammes animés en continu dans un " +
                        "widget pour préserver la batterie ; l'heure et le compte à rebours " +
                        "tournent nativement sans réveiller le téléphone.",
                style = noteStyle, color = y.inkFaint
            )
            }



            Spacer(Modifier.height(24.dp))
            ActionButton(if (page == null) "RETOUR À YANIS" else "RETOUR AUX RÉGLAGES", y.ink) { leave() }
            Spacer(Modifier.height(20.dp))
        }

        if (showPinSetup) {
            PinSetupOverlay(
                title = if (pinEnabled) "CHANGER LE CODE À 4 CHIFFRES" else "ACTIVER LE CODE À 4 CHIFFRES",
                onSaved = {
                    showPinSetup = false
                    pinEnabled = PinLockStore.isEnabled(ctx)
                    pinLockReactor = PinLockStore.lockReactor(ctx)
                    pinStatusMessage = "✓ Code à 4 chiffres enregistré et vérifié dans le coffre."
                },
                onCancel = { showPinSetup = false }
            )
        }
    }
}

/** Les 8 cartes de la page d'accueil des réglages (maquette validée le 22/12/2026). */
private enum class SettingsPage(val title: String, val note: String) {
    VOICE("Voix et hologramme", "Choix de l'hologramme, Gemini, mot « Yanis »"),
    KEYS("Clés et modèles", "Gemini, Groq, OpenRouter, GitHub"),
    ALERTS("Messages et alertes", "Annonces, briefing, contacts, routines, rappels"),
    SPORT("Sport, repas, Handisport", "Rappels et liaison avec tes applis"),
    WATCH("Montre", "Liaison, accès, installation"),
    MEMORY("Mémoire et données", "Ce que YANIS retient, journal, tout effacer"),
    SAFETY("Autorisations et sécurité", "Micro, agenda, SMS, code à 4 chiffres"),
    ADVANCED("Avancé", "Arena, essais de voix, analyse, réalité augmentée, widget")
}

private val cardTitle = androidx.compose.ui.text.TextStyle(fontSize = 17.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
private val cardNote = androidx.compose.ui.text.TextStyle(fontSize = 13.sp)

/** État vérifiable sur le téléphone : clé, micro, pannes des deux dernières heures. */
@Composable
private fun SettingsHome(onOpen: (SettingsPage) -> Unit) {
    val y = LocalYanis.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val store = com.yanis.arc.voice.gemini.GeminiRelayStore
    val (level, detail) = remember {
        val mic = androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.RECORD_AUDIO) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        val now = System.currentTimeMillis()
        val zone = java.time.ZoneId.systemDefault()
        val all = com.yanis.arc.data.VoiceJournal.load(ctx)
        // Seul un souci des deux dernières heures change la couleur.
        val quiet = com.yanis.arc.data.VoiceJournal.explain(all.filter { now - it.at < 7_200_000L }, now, zone).contains("aucune panne")
        SettingsHealth.of(store.loadApiKey(ctx) != null, store.hasStoredKey(ctx), mic,
            if (quiet) null else com.yanis.arc.data.VoiceJournal.explain(all, now, zone))
    }
    val tint = when (level) { 0 -> Color(0xFF4ADE80); 1 -> Color(0xFFFBBF24); else -> y.alert }
    Column(
        Modifier.fillMaxWidth().background(tint.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
            .border(BorderStroke(1.dp, tint), RoundedCornerShape(14.dp)).padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(when (level) { 0 -> "Tout va bien"; 1 -> "Ça marche, avec un souci récent"; else -> "À régler" }, style = cardTitle, color = tint)
        Text(detail, style = cardNote, color = y.ink)
    }
    Spacer(Modifier.height(14.dp))
    SettingsPage.values().forEach { p ->
        Row(
            Modifier.fillMaxWidth().padding(bottom = 9.dp).background(y.bg1, RoundedCornerShape(14.dp))
                .border(BorderStroke(1.dp, y.line), RoundedCornerShape(14.dp)).clickable { onOpen(p) }
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(p.title, style = cardTitle, color = y.ink)
                Text(p.note, style = cardNote, color = y.inkDim)
            }
            Text("›", style = cardTitle.copy(fontSize = 24.sp), color = y.holo)
        }
    }
}

/** Ligne d'état des réglages. 0 : bien, 1 : souci récent, 2 : à régler. Pure : testable. */
internal object SettingsHealth {
    fun of(keyReadable: Boolean, keyStored: Boolean, mic: Boolean, trouble: String?): Pair<Int, String> = when {
        !mic -> 2 to "Le micro n'est pas autorisé : voir « Autorisations et sécurité »."
        !keyReadable && keyStored -> 2 to "La clé Gemini est illisible : ressaisis-la dans « Clés et modèles »."
        !keyReadable -> 2 to "Aucune clé Gemini : ajoute-la dans « Clés et modèles »."
        trouble != null -> 1 to trouble
        else -> 0 to "Clé Gemini présente · micro autorisé · aucune panne récente"
    }
}

/** Clé Gemini, déplacée de l'ancien panneau d'essai. */
@Composable
private fun GeminiKeySection() {
    val y = LocalYanis.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val focusManager = LocalFocusManager.current
    val store = com.yanis.arc.voice.gemini.GeminiRelayStore
    var secretInput by remember { mutableStateOf("") }
    var hasSecret by remember { mutableStateOf(store.loadApiKey(context) != null) }
    var message by remember { mutableStateOf("") }
    SectionLabel("CLÉ GEMINI (LA VOIX DE YANIS)")
    Text(if (hasSecret) "✓ Clé Gemini chiffrée sur ce téléphone." else "Aucune clé Gemini lisible.", style = noteStyle, color = if (hasSecret) y.holo else y.alert)
    OutlinedTextField(value = secretInput, onValueChange = { secretInput = it }, label = { Text("Clé API Gemini", style = noteStyle) }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth(), textStyle = noteStyle.copy(color = y.ink))
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ActionButton("ENREGISTRER LA CLÉ", y.holo) {
            if (secretInput.isNotBlank() && store.saveApiKey(context, secretInput.trim())) {
                hasSecret = true; secretInput = ""; focusManager.clearFocus(); message = "Clé Gemini enregistrée."
            } else message = "Clé non enregistrée : vérifie-la."
        }
        if (hasSecret) ActionButton("EFFACER LA CLÉ", y.alert) {
            store.clearApiKey(context); secretInput = ""; hasSecret = false; message = "Clé Gemini effacée."
        }
    }
    if (message.isNotBlank()) Text(message, style = noteStyle, color = y.holo)
}

/** Choix demandé par Yanis : un hologramme pour l'accueil, un pour la conversation. */
@Composable
private fun HologramSection() {
    val y = LocalYanis.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val home by HoloLook.home.collectAsState()
    val talk by HoloLook.talk.collectAsState()
    SectionLabel("HOLOGRAMME")
    for ((label, where, now) in listOf(Triple("À l'accueil", "home", home), Triple("Pendant la conversation", "talk", talk))) {
        Text(label, style = noteStyle, color = y.ink)
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HoloLook.Look.entries.forEach { l -> ActionButton((if (l == now) "✓ " else "") + l.title.uppercase(), if (l == now) y.holo else y.inkDim) { HoloLook.set(ctx, l, where) } }
        }
        Spacer(Modifier.height(10.dp))
    }
    Text("Ou à la voix : « mets le Gardien à l'accueil », « mets le Noyau pendant la conversation », « remets l'hologramme d'avant ».", style = noteStyle, color = y.inkFaint)
}

/** Accueil, écho et cerveau vocal, déplacés de l'ancien panneau d'essai. */
@Composable
private fun GeminiVoiceSection() {
    val y = LocalYanis.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("yanis_gemini_ui", android.content.Context.MODE_PRIVATE) }
    var echo by remember { mutableStateOf(prefs.getBoolean("echo", true)) }
    var greet by remember { mutableStateOf(prefs.getBoolean("greet_gemini", true)) }
    SectionLabel("VOIX GEMINI")
    ToggleRow("Accueil par la voix Gemini", "YANIS te salue à l'ouverture, puis la conversation reste ouverte.", greet,
        { greet = it; prefs.edit().putBoolean("greet_gemini", it).apply() }, y.holo)
    ToggleRow("Écho Jarvis", "Léger écho ajouté à la voix.", echo, {
        echo = it; prefs.edit().putBoolean("echo", it).apply()
        com.yanis.arc.voice.gemini.GeminiLiveAudio.echoEnabled = it
    }, y.holo)
    Text("Cerveau vocal : " + com.yanis.arc.voice.gemini.GeminiModels.label(com.yanis.arc.voice.gemini.GeminiModels.selected(context)), style = noteStyle, color = y.holo)
    Text("Se change à la voix : « passe au nouveau Gemini » ou « reviens à l'ancien Gemini ».", style = noteStyle, color = y.inkFaint)
}

private fun defaultModelFor(providerId: String): String =
    ArenaCatalog.defaultModelFor(providerId)

@Composable
private fun KeyField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    saved: Boolean,
    preview: String,
    colors: androidx.compose.material3.TextFieldColors,
    onErase: () -> Unit,
    onSave: () -> Unit
) {
    val y = LocalYanis.current
    val focus = LocalFocusManager.current

    // Enregistrement automatique : si la frappe s'arrête une seconde sur une
    // valeur qui ressemble à une clé, on la range. L'utilisateur n'a plus
    // besoin de deviner qu'il faut appuyer sur un bouton.
    LaunchedEffect(value) {
        val clean = SecureStore.sanitize(value)
        if (clean.length >= 20) {
            delay(1000)
            onSave()
        }
    }

    Column(Modifier.padding(bottom = 8.dp)) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label, style = noteStyle) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done
            ),
            // La touche ✓ du clavier enregistre : c'était le geste naturel, et
            // avant cette version il ne faisait rien du tout.
            keyboardActions = KeyboardActions(
                onDone = {
                    focus.clearFocus()
                    if (SecureStore.sanitize(value).isNotEmpty()) onSave()
                }
            ),
            textStyle = noteStyle.copy(color = y.ink),
            colors = colors,
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { st ->
                    if (!st.isFocused && SecureStore.sanitize(value).length >= 20) onSave()
                }
        )

        if (saved) {
            Row(
                Modifier.padding(top = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("✓ RANGÉE", style = sectionStyle, color = y.holo)
                if (preview.isNotBlank()) {
                    Text(preview, style = noteStyle, color = y.inkFaint)
                }
            }
        }

        Row(
            Modifier.padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ActionButton("ENREGISTRER", y.holo) {
                focus.clearFocus()
                onSave()
            }
            if (saved) ActionButton("EFFACER", y.alert) { onErase() }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    val y = LocalYanis.current
    Text(text, style = sectionStyle, color = y.holo)
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun ActionButton(label: String, color: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .padding(end = 2.dp, bottom = 2.dp)
            .border(BorderStroke(1.dp, color.copy(alpha = 0.55f)), RoundedCornerShape(2.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 7.dp)
    ) {
        Text(label, style = sectionStyle, color = color)
    }
}

/** Choix explicite : Android ne fournit pas d'étiquette fiable homme/femme. */
@Composable
private fun VoiceChoiceSection() {
    val y = LocalYanis.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val activity = remember(context) {
        var current: android.content.Context? = context
        var found: com.yanis.arc.MainActivity? = null
        while (current is android.content.ContextWrapper) {
            if (current is com.yanis.arc.MainActivity) { found = current; break }
            val next = current.baseContext
            if (next === current) break
            current = next
        }
        found
    }
    val ready = activity?.isVoiceEngineReady == true
    var refresh by remember { mutableIntStateOf(0) }
    val voices = remember(activity, ready, refresh) { activity?.frenchVoiceChoices().orEmpty() }
    var index by remember(voices) { mutableIntStateOf(0) }
    var message by remember { mutableStateOf("") }
    val current = voices.getOrNull(index)

    Text("VOIX DE YANIS", style = sectionStyle, color = y.holo)
    Spacer(Modifier.height(4.dp))
    Text(
        "Cherche une voix masculine en français et écoute-la : le téléphone ne précise pas toujours si une voix est masculine ou féminine. Le choix dépend du moteur et des voix installées.",
        style = noteStyle, color = y.inkFaint
    )
    Spacer(Modifier.height(6.dp))
    when {
        !ready -> Text("Le moteur vocal n'est pas encore prêt.", style = noteStyle, color = y.inkFaint)
        current == null -> Text("Aucune voix française disponible dans ce moteur. Vérifie les paramètres vocaux du téléphone.", style = noteStyle, color = y.inkFaint)
        else -> {
            Text("Voix ${index + 1} / ${voices.size} · ${current.locale.displayName}", style = noteStyle, color = y.ink)
            Text(current.name, style = noteStyle, color = y.inkFaint)
            Text(if (current.isNetworkConnectionRequired) "Cette voix nécessite une connexion." else "Cette voix est indiquée utilisable hors ligne par le moteur.", style = noteStyle, color = y.inkFaint)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                ActionButton("PRÉCÉDENTE", y.holo) { index = (index - 1 + voices.size) % voices.size }
                ActionButton("SUIVANTE", y.holo) { index = (index + 1) % voices.size }
            }
            ActionButton("CHOISIR ET ÉCOUTER", y.holo) {
                message = activity?.chooseAndPreviewVoice(current.name) ?: "Moteur vocal indisponible."
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        ActionButton("ACTUALISER", y.holo) { refresh++ }
        ActionButton("VOIX PAR DÉFAUT", y.holo) {
            message = activity?.useSystemVoice() ?: "Moteur vocal indisponible."
        }
    }
    val status = message.ifBlank { activity?.voiceSelectionStatus.orEmpty() }
    if (status.isNotBlank()) Text(status, style = noteStyle, color = y.ink)
    Text("Pour ajouter des voix, utilise les paramètres de synthèse vocale du téléphone, puis actualise ici.", style = noteStyle, color = y.inkFaint)
}

/** Essai vocal facultatif : ne remplace ni le micro habituel, ni la scène de repos. */
@Composable
private fun VoiceTrialsSection(assistant: YanisAssistant) {
    val y = LocalYanis.current
    var selected by remember { mutableStateOf("") }
    Text("ESSAIS VOCAUX SÉPARÉS", style = sectionStyle, color = y.holo)
    when (selected) {
        "android" -> ExperimentalVoicePanel(assistant) { selected = "" }
        "gemini" -> GeminiVoicePanel(assistant) { selected = "" }
        else -> {
            ActionButton("ESSAI VOIX DU TÉLÉPHONE", y.holo) { selected = "android" }
            ActionButton("ESSAI GEMINI LIVE", y.holo) { selected = "gemini" }
        }
    }
}

@Composable
private fun GeminiVoicePanel(assistant: YanisAssistant, onClose: () -> Unit) {
    val y = LocalYanis.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val prefs = remember(context) { context.getSharedPreferences("yanis_gemini_ui", android.content.Context.MODE_PRIVATE) }
    var model by remember { mutableStateOf(com.yanis.arc.voice.gemini.GeminiModels.selected(context)) }
    val voice = "Charon"
    var state by remember { mutableStateOf("IDLE") }
    var message by remember { mutableStateOf("") }
    var ownsVoice by remember { mutableStateOf(false) }
    var interruptionCount by remember { mutableIntStateOf(0) }
    var queuedMs by remember { mutableLongStateOf(0L) }
    var audioGapMs by remember { mutableLongStateOf(0L) }
    var audioUnderruns by remember { mutableIntStateOf(0) }
    var underrunsDuringGeneration by remember { mutableIntStateOf(0) }
    var interruptionsWithQueuedAudio by remember { mutableIntStateOf(0) }
    var lastQueuedAtInterruptionMs by remember { mutableLongStateOf(0L) }
    var echoStatus by remember { mutableStateOf("non vérifié") }
    val session = remember(context) {
        val manager = context.getSystemService(android.content.Context.AUDIO_SERVICE) as? android.media.AudioManager
        com.yanis.arc.voice.gemini.GeminiLiveSession(
            audioManager = manager,
            tools = com.yanis.arc.voice.gemini.AndroidGeminiToolHost(context, assistant.bridge)
        ) { newPhase, detail ->
            val newState = newPhase.name
            state = newState
            if (detail != null) message = detail
            if ((newState == "IDLE" || newState == "ERROR") && ownsVoice) {
                com.yanis.arc.voice.VoiceBusy.active = false
                ownsVoice = false
            }
        }
    }
    LaunchedEffect(session, state) {
        while (state == "LISTENING") {
            val diagnostics = session.diagnostics()
            interruptionCount = diagnostics.interruptions
            queuedMs = diagnostics.queuedMs
            audioGapMs = diagnostics.maxAudioGapMs
            audioUnderruns = diagnostics.androidUnderruns
            underrunsDuringGeneration = diagnostics.underrunsDuringGeneration
            interruptionsWithQueuedAudio = diagnostics.interruptionsWithQueuedAudio
            lastQueuedAtInterruptionMs = diagnostics.lastQueuedMsAtInterruption
            echoStatus = diagnostics.echoStatus
            delay(500)
        }
    }
    DisposableEffect(session, lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) session.stop()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); session.stop() }
    }
    fun startIfReady() {
        val secret = com.yanis.arc.voice.gemini.GeminiRelayStore.loadApiKey(context)
        when {
            !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) -> message = "Reviens à l'essai pour démarrer."
            com.yanis.arc.voice.WakePrefs.enabled(context) -> message = "Désactive temporairement le mot d'activation avant cet essai."
            assistant.state != com.yanis.arc.assistant.AssistantState.IDLE || com.yanis.arc.voice.VoiceBusy.active -> message = "Arrête l'autre essai vocal et attends que YANIS soit disponible."
            secret == null -> message = "Enregistre ta clé Gemini sur ce téléphone."
            model.isBlank() -> message = "Indique un modèle Gemini Live disponible sur ton compte."
            else -> {
                prefs.edit().putString("model", model.trim()).putString("voice", "Charon").apply()
                message = ""
                ownsVoice = true
                com.yanis.arc.voice.VoiceBusy.active = true
                com.yanis.arc.voice.gemini.GeminiLiveAudio.echoEnabled = prefs.getBoolean("echo", true)
                try { session.startDirect(secret, model.trim(), voice, communicationAudio = true, noiseFilter = true) }
                catch (_: Exception) {
                    com.yanis.arc.voice.VoiceBusy.active = false
                    ownsVoice = false
                    message = "Impossible de démarrer l'essai Gemini."
                }
            }
        }
    }
    val permission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) startIfReady() else { message = "Le microphone est nécessaire pour cet essai." } }

    Text("GEMINI LIVE · VOIX ET ACTIONS", style = sectionStyle, color = y.holo)
    Text("Demande à voix haute : ouvrir une application, chercher sur le Web, poser ou relire un rappel, préparer un e-mail (tu l'envoies toi-même). Ouvrir une application ou un brouillon arrête la conversation. Quand une clé est enregistrée, le bouton YANIS utilise cette voix ; si Gemini a un souci, le message d'erreur s'affiche et un nouvel appui sur YANIS réessaie Gemini. La mémoire YANIS n'est pas encore reliée. Le micro est envoyé à Google pendant la session ; l'utilisation peut être facturée selon ton compte. La clé personnelle est chiffrée sur le téléphone et utilisée pour se connecter directement à Google.", style = noteStyle, color = y.inkFaint)
    OutlinedTextField(value = model, onValueChange = { model = it }, label = { Text("Modèle Gemini Live", style = noteStyle) }, singleLine = true, modifier = Modifier.fillMaxWidth(), textStyle = noteStyle.copy(color = y.ink))
    Text("La clé Gemini se range dans « Clés et modèles », l'accueil et l'écho dans « Voix ».", style = noteStyle, color = y.inkFaint)
    val label = when (state) {
        "CONNECTING" -> "CONNEXION GEMINI"
        "LISTENING" -> "SESSION OUVERTE · MICRO ACTIF"
        "ERROR" -> "ESSAI INTERROMPU"
        else -> "PRÊT"
    }
    Text(label, style = sectionStyle, color = y.holo)
    if (state == "LISTENING") {
        Text("Diagnostic local : interruptions Gemini $interruptionCount · son en attente estimé ${queuedMs} ms · écart maximal entre morceaux ${audioGapMs} ms · manques Android $audioUnderruns. Anti-écho Android : $echoStatus (efficacité non vérifiée). Aucun contenu vocal enregistré.", style = noteStyle, color = y.inkFaint)
        Text("Pendant génération Gemini : $underrunsDuringGeneration manque(s) Android. Interruptions avec son en attente : $interruptionsWithQueuedAudio ; réserve avant la dernière interruption : ${lastQueuedAtInterruptionMs} ms. Ces mesures restent indicatives et peuvent inclure des silences.", style = noteStyle, color = y.inkFaint)
    }
    if (message.isNotBlank()) Text(message, style = noteStyle, color = y.alert)
    if (state == "IDLE" || state == "ERROR") {
        ActionButton("DÉMARRER LA CONVERSATION", y.holo) {
            message = ""
            if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) permission.launch(android.Manifest.permission.RECORD_AUDIO)
            else startIfReady()
        }
    } else ActionButton(if (state == "CONNECTING") "ANNULER LA CONNEXION" else "ARRÊTER LE MICRO", y.alert) { session.stop() }
    ActionButton("FERMER L'ESSAI", y.inkDim) { session.stop(); onClose() }
    Text("Pas de bouton de fin de phrase : Gemini détecte la parole automatiquement. L'essai s'arrête aussi lorsque YANIS passe en arrière-plan. Pauses, interruption et écho devront être vérifiés sur le Fold.", style = noteStyle, color = y.inkFaint)
}

@Composable
private fun ExperimentalVoicePanel(assistant: YanisAssistant, onClose: () -> Unit) {
    val y = LocalYanis.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var phase by remember { mutableStateOf(com.yanis.arc.voice.ConversationTurn.Phase.IDLE) }
    var error by remember { mutableStateOf("") }
    var heard by remember { mutableStateOf("") }
    var reply by remember { mutableStateOf("") }
    var conversationActive by remember { mutableStateOf(false) }
    var timing by remember { mutableStateOf<com.yanis.arc.voice.VoiceTurnTiming.Durations?>(null) }
    val session = remember(assistant, context, scope) {
        com.yanis.arc.voice.ExperimentalAndroidVoiceSession(
            context = context,
            brain = assistant.brain,
            scope = scope,
            onPhase = { phase = it },
            onActive = { conversationActive = it },
            onError = { error = it },
            onHeard = { heard = it; error = "" },
            onReply = { reply = it },
            onTiming = { timing = it }
        )
    }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(session, lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) session.cancel()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); session.close() }
    }
    val permission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) && assistant.state == com.yanis.arc.assistant.AssistantState.IDLE) session.start()
        else if (!granted) error = "Sans microphone, YANIS ne peut pas t'entendre."
        else error = "Reviens à l'essai quand YANIS est disponible."
    }
    val stateLabel = when (phase) {
        com.yanis.arc.voice.ConversationTurn.Phase.IDLE -> if (conversationActive) "REPRISE DE L'ÉCOUTE" else "PRÊT"
        com.yanis.arc.voice.ConversationTurn.Phase.LISTENING -> "OUVERTURE DU MICRO / ÉCOUTE"
        com.yanis.arc.voice.ConversationTurn.Phase.THINKING -> "RÉFLEXION"
        com.yanis.arc.voice.ConversationTurn.Phase.PREPARING_REPLY -> "PRÉPARATION DE LA VOIX"
        com.yanis.arc.voice.ConversationTurn.Phase.SPEAKING -> "YANIS PARLE"
        com.yanis.arc.voice.ConversationTurn.Phase.ERROR -> "ESSAI INTERROMPU"
    }
    Text(stateLabel, style = sectionStyle, color = y.holo)
    Text("Démarre l'essai une fois : le téléphone détecte la fin de ta phrase, puis YANIS te répond et relance l'écoute. Pour arrêter le micro, appuie sur ARRÊTER ou quitte l'essai. L'écoute s'arrête aussi si le téléphone signale une erreur ou si l'application passe en arrière-plan.", style = noteStyle, color = y.inkFaint)
    Text("La détection des pauses dépend du moteur vocal du téléphone : il peut encore couper trop tôt ou réentendre le haut-parleur.", style = noteStyle, color = y.inkFaint)
    Text("C'est le vrai cerveau de YANIS : une commande peut agir sur le téléphone. Pour commencer, dis simplement « Bonjour YANIS ».", style = noteStyle, color = y.inkFaint)
    if (!assistant.aiSettings.voiceReplies) Text("Les réponses vocales sont désactivées : la réponse sera seulement écrite.", style = noteStyle, color = y.alert)
    if (heard.isNotBlank()) Text("Entendu : $heard", style = noteStyle, color = y.ink)
    if (reply.isNotBlank()) Text("YANIS : $reply", style = noteStyle, color = y.ink)
    timing?.let { measured ->
        fun seconds(ms: Long) = String.format(java.util.Locale.FRANCE, "%.1f", ms / 1000.0)
        Text("Après ta parole : transcription ${seconds(measured.recognitionMs)} s · réponse ${seconds(measured.thinkingMs)} s · démarrage voix ${seconds(measured.speechStartMs)} s. Mesures locales approximatives.", style = noteStyle, color = y.inkFaint)
    }
    if (error.isNotBlank()) Text(error, style = noteStyle, color = y.alert)
    if (!conversationActive && (phase == com.yanis.arc.voice.ConversationTurn.Phase.IDLE || phase == com.yanis.arc.voice.ConversationTurn.Phase.ERROR)) {
        ActionButton("PARLER À YANIS", y.holo) {
            error = ""
            heard = ""
            reply = ""
            timing = null
            if (assistant.state != com.yanis.arc.assistant.AssistantState.IDLE) {
                error = "Attends la fin de la demande en cours."
            } else if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                permission.launch(android.Manifest.permission.RECORD_AUDIO)
            } else session.start()
        }
    } else {
        ActionButton("ARRÊTER", y.alert) { session.cancel() }
    }
    ActionButton("FERMER L'ESSAI", y.inkDim) { onClose() }
    Text("Arrêter l'essai ne peut pas annuler une action déjà lancée. La reconnaissance et le modèle IA peuvent utiliser Internet selon tes réglages.", style = noteStyle, color = y.inkFaint)
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    accent: Color
) {
    val y = LocalYanis.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = noteStyle, color = y.ink)
            Text(subtitle, style = noteStyle, color = y.inkFaint)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = y.bg0,
                checkedTrackColor = accent,
                uncheckedThumbColor = y.inkDim,
                uncheckedTrackColor = y.bg2
            )
        )
    }
}


/** Petit bouton de choix, dans la palette de YANIS. */
@Composable
private fun SensitivityChip(label: String, selected: Boolean, color: Color, onClick: () -> Unit) {
    val y = LocalYanis.current
    Box(
        Modifier
            .border(
                BorderStroke(if (selected) 1.5.dp else 1.dp, color.copy(alpha = if (selected) 0.95f else 0.35f)),
                RoundedCornerShape(2.dp)
            )
            .background(if (selected) color.copy(alpha = 0.18f) else y.bg2, RoundedCornerShape(2.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(label, style = sectionStyle, color = if (selected) color else y.inkDim)
    }
}

/**
 * MONITEUR D'ÉCOUTE (v57).
 *
 * Il montre ce que le moteur du téléphone transcrit réellement et le niveau
 * d'entrée. C'est le seul moyen honnête de savoir si le problème vient du
 * volume d'entrée, du moteur, ou de la détection : sans ça, on devine.
 */
@Composable
private fun WakeMonitor() {
    val y = LocalYanis.current
    var heard by remember { mutableStateOf(WakeWordService.lastHeard) }
    var level by remember { mutableFloatStateOf(0f) }
    var ageMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(Unit) {
        while (true) {
            heard = WakeWordService.lastHeard
            level = ((WakeWordService.lastRms + 2f) / 10f).coerceIn(0f, 1f)
            val at = WakeWordService.lastHeardAt
            ageMs = if (at == 0L) -1L else System.currentTimeMillis() - at
            kotlinx.coroutines.delay(400)
        }
    }

    Spacer(Modifier.height(10.dp))
    Column(
        Modifier
            .fillMaxWidth()
            .border(BorderStroke(1.dp, y.holo.copy(alpha = 0.28f)), RoundedCornerShape(2.dp))
            .padding(10.dp)
    ) {
        Text("CE QUE LE TÉLÉPHONE ENTEND", style = sectionStyle, color = y.holo)
        Spacer(Modifier.height(4.dp))
        Text(
            if (heard.isBlank()) "— (parle pour voir apparaître le texte)"
            else "« " + heard + " »",
            style = noteStyle, color = y.ink
        )
        Spacer(Modifier.height(6.dp))
        // Niveau d'entrée : la barre reste vide si le micro ne capte rien.
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .background(y.bg2, RoundedCornerShape(1.dp))
        ) {
            Box(
                Modifier
                    .fillMaxWidth(level)
                    .height(6.dp)
                    .background(y.holo, RoundedCornerShape(1.dp))
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            when {
                ageMs < 0 -> "Aucune phrase captée depuis le démarrage de l'écoute."
                ageMs < 6_000 -> "Dernière phrase captée il y a ${(ageMs / 1000)} s."
                else -> "Dernière phrase captée il y a ${(ageMs / 1000)} s : " +
                        "parle normalement, si rien n'apparaît le moteur du téléphone ne te capte pas."
            },
            style = noteStyle, color = y.inkFaint
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "Si le texte apparaît sans « Yanis » : c'est la reconnaissance qui se trompe " +
                    "→ passe en LARGE. Si aucun texte n'apparaît : le micro n'entend pas " +
                    "assez fort → vérifie que le moteur de reconnaissance n'est pas hors ligne " +
                    "et que rien ne couvre le micro.",
            style = noteStyle, color = y.inkFaint
        )
    }
}

/**
 * Section « mot d'activation ».
 * Elle dit exactement ce qui se passe : notification permanente, batterie,
 * et ce qui reste impossible.
 */
@Composable
private fun WakeSection(
    enabled: Boolean,
    status: String,
    preferOffline: Boolean,
    screenOff: Boolean,
    overlayGranted: Boolean,
    message: String?,
    onToggle: (Boolean) -> Unit,
    onPreferOffline: (Boolean) -> Unit,
    onScreenOff: (Boolean) -> Unit,
    duringMusic: Boolean = false,
    onDuringMusic: (Boolean) -> Unit = {},
    sensitivity: Int = WakeWordMatcher.LARGE,
    onSensitivity: (Int) -> Unit = {},
    onOverlayPermission: () -> Unit
) {
    val y = LocalYanis.current

    SectionLabel("MOT D'ACTIVATION « YANIS »")

    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("Dire « Yanis » pour me réveiller", style = noteStyle, color = y.ink)
            Text(
                if (enabled) "Actif — $status" else "Inactif — aucune écoute en arrière-plan",
                style = noteStyle,
                color = if (enabled) y.holo else y.inkFaint
            )
        }
        Switch(
            checked = enabled,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(
                checkedThumbColor = y.bg0,
                checkedTrackColor = y.holo,
                uncheckedThumbColor = y.inkDim,
                uncheckedTrackColor = y.bg2
            )
        )
    }

    Spacer(Modifier.height(8.dp))
    Text(
        "Ce que cela implique, sans détour : Android impose un service de premier " +
                "plan et une notification permanente (elle garantit qu'aucune écoute " +
                "n'est secrète). L'écoute consomme de la batterie, et le moteur de " +
                "reconnaissance interrompt parfois ses sessions : YANIS les relance seul.",
        style = noteStyle, color = y.inkDim
    )

    Spacer(Modifier.height(8.dp))
    ToggleRow(
        title = "Reconnaissance hors ligne",
        subtitle = "Plus économe et plus privée. À désactiver si « Yanis » n'est pas reconnu.",
        checked = preferOffline,
        onChange = onPreferOffline,
        accent = y.holo
    )
    ToggleRow(
        title = "Écouter même écran éteint",
        subtitle = "Nécessaire pour parler téléphone en poche, mais très gourmand en batterie.",
        checked = screenOff,
        onChange = onScreenOff,
        accent = y.accent2
    )
    // v56 : cause réelle du « le lecteur se met en pause systématiquement ».
    ToggleRow(
        title = "Écouter pendant la musique",
        subtitle = "Désactivé, YANIS laisse le micro libre tant qu'une musique joue : " +
                "le lecteur ne s'arrête plus. Activé, il écoute mais la musique se coupe " +
                "à chaque prise du micro. Dans les deux cas, la musique reprend seule " +
                "après une écoute ou une réponse.",
        checked = duringMusic,
        onChange = onDuringMusic,
        accent = y.holo
    )

    // v57 — SENSIBILITÉ : « il faut crier » était un problème de seuil, pas de micro.
    Spacer(Modifier.height(10.dp))
    Text("Sensibilité du mot d'activation", style = noteStyle, color = y.ink)
    Text(
        if (sensitivity >= WakeWordMatcher.LARGE)
            "Large : accepte « Yannis », « Yannick », « y a nis ». Recommandé si tu dois élever la voix."
        else if (sensitivity == WakeWordMatcher.NORMAL)
            "Normale : une lettre d'écart tolérée."
        else
            "Stricte : uniquement les formes exactes. Le moins de faux déclenchements.",
        style = noteStyle, color = y.inkFaint
    )
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        SensitivityChip("STRICTE", sensitivity == WakeWordMatcher.STRICT, y.inkDim) {
            onSensitivity(WakeWordMatcher.STRICT)
        }
        SensitivityChip("NORMALE", sensitivity == WakeWordMatcher.NORMAL, y.accent2) {
            onSensitivity(WakeWordMatcher.NORMAL)
        }
        SensitivityChip("LARGE", sensitivity >= WakeWordMatcher.LARGE, y.holo) {
            onSensitivity(WakeWordMatcher.LARGE)
        }
    }

    if (enabled) {
        WakeMonitor()
    }

    Spacer(Modifier.height(10.dp))
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("Revenir au premier plan", style = noteStyle, color = y.ink)
            Text(
                if (overlayGranted) "Autorisé"
                else "Requis pour ouvrir YANIS par la voix depuis une autre application",
                style = noteStyle,
                color = if (overlayGranted) y.holo else y.alert
            )
        }
        if (!overlayGranted) {
            ActionButton("AUTORISER", y.inkDim) { onOverlayPermission() }
        }
    }

    message?.let {
        Spacer(Modifier.height(6.dp))
        Text(it, style = noteStyle, color = y.holo)
    }

    Spacer(Modifier.height(6.dp))
    Text(
        "Limite honnête : Android n'offre pas de détection de mot-clé système aux " +
                "applications ordinaires. La reconnaissance est donc continue par " +
                "sessions, ce qui reste moins économe qu'un modèle dédié. Si la batterie " +
                "souffre, coupe l'option ou désactive la fonction.",
        style = noteStyle, color = y.inkFaint
    )
}

@Composable
private fun GearWatchSection(
    ctx: android.content.Context
) {
    val y = LocalYanis.current
    var serverEnabled by remember { mutableStateOf(GearWatchPrefs.isLocalServerEnabled(ctx)) }
    var speakOnPhone by remember { mutableStateOf(GearWatchPrefs.isSpeakOnPhoneEnabled(ctx)) }
    var btScoMic by remember { mutableStateOf(GearWatchPrefs.isBtScoMicEnabled(ctx)) }
    var serverRunning by remember { mutableStateOf(GearLocalServer.isRunning) }
    var serverErr by remember { mutableStateOf(GearLocalServer.lastError) }
    var localIps by remember { mutableStateOf(GearWatchPrefs.localIpv4Addresses()) }
    var lastEx by remember { mutableStateOf(GearWatchPrefs.lastExchange(ctx)) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(2000L)
            serverRunning = GearLocalServer.isRunning
            serverErr = GearLocalServer.lastError
            localIps = GearWatchPrefs.localIpv4Addresses()
            lastEx = GearWatchPrefs.lastExchange(ctx)
        }
    }

    SectionLabel("MONTRE SAMSUNG GEAR S3 (HOLOGRAMME 3D)")

    ToggleRow(
        title = "Serveur Hologramme Montre (Wi-Fi / Partage)",
        subtitle = if (serverRunning) {
            val ipText = if (localIps.isEmpty()) "aucune IP Wi-Fi détectée" else localIps.joinToString(", ")
            "✓ EN ÉCOUTE port ${GearLocalServer.boundPort} · IP Fold : $ipText"
        } else if (!serverErr.isNullOrBlank()) {
            "✗ Erreur port : $serverErr"
        } else {
            "Démarre automatiquement dès l'ouverture de l'Hologramme montre."
        },
        checked = serverEnabled,
        onChange = { want ->
            serverEnabled = want
            GearWatchPrefs.setLocalServerEnabled(ctx, want)
            GearLocalServer.sync(ctx)
            serverRunning = GearLocalServer.isRunning
            serverErr = GearLocalServer.lastError
            localIps = GearWatchPrefs.localIpv4Addresses()
        },
        accent = y.holo
    )

    ToggleRow(
        title = "Lire aussi la réponse sur le Z Fold 5",
        subtitle = "La voix sort déjà sur le haut-parleur de ta Gear S3 ; active ceci si tu veux aussi l'entendre sur le téléphone.",
        checked = speakOnPhone,
        onChange = { want ->
            speakOnPhone = want
            GearWatchPrefs.setSpeakOnPhoneEnabled(ctx, want)
        },
        accent = y.holo
    )

    ToggleRow(
        title = "Micro Bluetooth de la montre (mode appel SCO)",
        subtitle = "Pour « PARLER EN 1 CLIC » : essaie le micro Bluetooth de la Gear S3 (désactivé = micro sensible du Z Fold 5).",
        checked = btScoMic,
        onChange = { want ->
            btScoMic = want
            GearWatchPrefs.setBtScoMicEnabled(ctx, want)
        },
        accent = y.holo
    )

    lastEx?.let { ex ->
        Spacer(Modifier.height(6.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .border(BorderStroke(1.dp, y.line), RoundedCornerShape(4.dp))
                .background(y.bg1)
                .padding(8.dp)
        ) {
            Text(
                "DERNIER ÉCHANGE · ${ex.formattedTime}",
                style = sectionStyle,
                color = y.holo
            )
            Text("Toi : « ${ex.query} »", style = noteStyle, color = y.inkDim)
            Text("YANIS : ${ex.reply}", style = noteStyle, color = y.ink)
        }
    }

    GearWgtInstallerPanel(
        ctx = ctx,
        onServerAutoStarted = {
            serverEnabled = true
            serverRunning = GearLocalServer.isRunning
            serverErr = GearLocalServer.lastError
            localIps = GearWatchPrefs.localIpv4Addresses()
        }
    )
}


/** Briefing du matin : heure, jours, contenu. La notification propose « Écouter » (voix Gemini). */
@Composable
private fun MorningBriefingSection() {
    val y = LocalYanis.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var cfg by remember { mutableStateOf(com.yanis.arc.briefing.MorningBriefing.load(context)) }
    fun update(next: com.yanis.arc.briefing.MorningBriefing.Config) {
        cfg = next; com.yanis.arc.briefing.MorningBriefing.save(context, next)
    }
    Text("BRIEFING DU MATIN", style = sectionStyle, color = y.holo)
    ToggleRow("Activé", "À l'heure choisie, une notification affiche le résumé. Touche « Écouter » : YANIS le lit avec la voix Gemini.", cfg.enabled, { update(cfg.copy(enabled = it)) }, y.holo)
    ActionButton("HEURE : %02d:%02d (toucher pour changer)".format(cfg.hour, cfg.minute), y.holo) {
        android.app.TimePickerDialog(context, { _, h, m -> update(cfg.copy(hour = h, minute = m)) }, cfg.hour, cfg.minute, true).show()
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        com.yanis.arc.briefing.MorningBriefing.dayLetters.forEachIndexed { i, letter ->
            val on = cfg.days and (1 shl i) != 0
            val c = if (on) y.holo else y.inkDim
            Box(
                Modifier
                    .border(BorderStroke(1.dp, c.copy(alpha = 0.6f)), RoundedCornerShape(3.dp))
                    .clickable { update(cfg.copy(days = cfg.days xor (1 shl i))) }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) { Text(letter, style = sectionStyle, color = c) }
        }
    }
    ToggleRow("Météo", "Ville repérée par le téléphone, internet nécessaire.", cfg.weather, { update(cfg.copy(weather = it)) }, y.holo)
    ToggleRow("Agenda du jour", "Demande l'autorisation Calendrier.", cfg.agenda, { update(cfg.copy(agenda = it)) }, y.holo)
    ToggleRow("Rappels", "Les rappels en attente.", cfg.reminders, { update(cfg.copy(reminders = it)) }, y.holo)
    ToggleRow("État du téléphone", "Batterie et réseau.", cfg.phone, { update(cfg.copy(phone = it)) }, y.holo)
    ToggleRow("Séance de sport", "Annonce ta séance du jour : celle de l'appli de sport si elle est installée (version 1.33 ou plus), sinon celle de ton agenda (titre avec sport, séance, muscu…).", cfg.sport, { update(cfg.copy(sport = it)) }, y.holo)
    ActionButton("TESTER MAINTENANT", y.holo) { com.yanis.arc.briefing.MorningBriefing.testNow(context) }
    Text("Le briefing ne parle jamais tout seul. Si la notification n'apparaît pas, vérifie l'autorisation Notifications de YANIS dans les réglages Android.", style = noteStyle, color = y.inkFaint)
}

/** IA proactive : arrivée à la maison et contacts prioritaires. Tout reste sur le téléphone. */
@Composable
private fun ProactiveSection(sport: Boolean) {
    val y = LocalYanis.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var enabled by remember { mutableStateOf(com.yanis.arc.data.ProactivePrefs.enabled(context)) }
    var home by remember { mutableStateOf(com.yanis.arc.data.ProactivePrefs.home(context)) }
    var names by remember { mutableStateOf(com.yanis.arc.data.ProactivePrefs.priorityNames(context).joinToString(", ")) }
    var message by remember { mutableStateOf("") }
    var sportOn by remember { mutableStateOf(com.yanis.arc.data.ProactivePrefs.sportNudges(context)) }
    var sportMin by remember { mutableStateOf(com.yanis.arc.data.ProactivePrefs.sportNudgeMinutes(context)) }
    val sportInstalled = remember { com.yanis.arc.control.SportBridge.isInstalled(context) }
    fun setHere() {
        val client = com.google.android.gms.location.LocationServices.getFusedLocationProviderClient(context)
        val token = com.google.android.gms.tasks.CancellationTokenSource()
        try {
            client.getCurrentLocation(com.google.android.gms.location.Priority.PRIORITY_BALANCED_POWER_ACCURACY, token.token)
                .addOnSuccessListener { loc ->
                    if (loc == null) message = "Position introuvable : active la localisation et réessaie dehors ou près d'une fenêtre."
                    else {
                        com.yanis.arc.data.ProactivePrefs.setHome(context, loc.latitude, loc.longitude)
                        home = com.yanis.arc.data.ProactivePrefs.home(context)
                        message = "Maison enregistrée. " + com.yanis.arc.briefing.ProactiveHome.register(context)
                    }
                }
                .addOnFailureListener { message = "Impossible de lire la position : ${it.javaClass.simpleName}." }
        } catch (e: SecurityException) {
            message = "Il manque l'autorisation de position."
        }
    }
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) setHere() else message = "Sans l'autorisation de position, je ne peux pas repérer la maison."
    }
    if (!sport) {
    Text("IA PROACTIVE · ARRIVÉE À LA MAISON", style = sectionStyle, color = y.holo)
    Text("Quand tu arrives dans la zone de la maison, une notification propose le récap de ta journée : agenda, séance de sport, notifications urgentes. Rien ne parle tout seul. Tout reste sur le téléphone.", style = noteStyle, color = y.inkFaint)
    ToggleRow("Activée", "Surveille seulement la zone de la maison, pas ta position en continu.", enabled, {
        enabled = it; com.yanis.arc.data.ProactivePrefs.setEnabled(context, it)
        message = if (it) com.yanis.arc.briefing.ProactiveHome.register(context) else { com.yanis.arc.briefing.ProactiveHome.unregister(context); "Arrivée à la maison coupée." }
    }, y.holo)
    val h = home
    Text(if (h == null) "Maison : pas encore définie." else "Maison : définie, zone de ${h.radiusM.toInt()} m.", style = noteStyle, color = y.inkDim)
    ActionButton("DÉFINIR LA MAISON ICI", y.holo) {
        if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED) setHere()
        else ask.launch(android.Manifest.permission.ACCESS_FINE_LOCATION)
    }
    ActionButton("AUTORISER LA POSITION « TOUJOURS »", y.holo) {
        runCatching {
            context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${context.packageName}")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        message = "Dans Autorisations, Position, choisis « Toujours autoriser », puis reviens ici."
    }
    if (h != null) ActionButton("OUBLIER LA MAISON", y.inkDim) {
        com.yanis.arc.data.ProactivePrefs.clearHome(context); com.yanis.arc.briefing.ProactiveHome.unregister(context); home = null; message = "Maison oubliée."
    }
    OutlinedTextField(value = names, onValueChange = { names = it; com.yanis.arc.data.ProactivePrefs.setPriorityNames(context, it) },
        label = { Text("Contacts prioritaires, séparés par des virgules", style = noteStyle) },
        singleLine = true, modifier = Modifier.fillMaxWidth(), textStyle = noteStyle.copy(color = y.ink))
    } else {
    Text("SPORT · YANIS FITNESS EVOLUTION", style = sectionStyle, color = y.holo)
    Text(
        if (sportInstalled) "Appli de sport trouvée. YANIS lit un résumé de ta journée (séance, bilan, pesée, photos en retard : jamais les photos ni ton poids) et peut lancer ta séance sur ta demande."
        else "Appli de sport non trouvée. Installe Yanis Fitness Evolution 1.33 ou plus récente, par-dessus l'ancienne, puis ouvre-la une fois.",
        style = noteStyle, color = y.inkDim
    )
    ToggleRow("Rappel sport du jour", "Une notification par jour, seulement s'il y a quelque chose d'utile : séance prévue, bilan, pesée ou photos en retard. Rien ne parle tout seul ; la séance ne se lance que si tu appuies.", sportOn, {
        sportOn = it; com.yanis.arc.data.ProactivePrefs.setSportNudges(context, it); com.yanis.arc.briefing.SportReminder.schedule(context)
    }, y.holo)
    Text("Heure du rappel : %02d:%02d".format(sportMin / 60, sportMin % 60), style = noteStyle, color = y.inkDim)
    ActionButton("HEURE PLUS TÔT (30 MIN)", y.holo) {
        sportMin = (sportMin - 30 + 24 * 60) % (24 * 60); com.yanis.arc.data.ProactivePrefs.setSportNudgeMinutes(context, sportMin); com.yanis.arc.briefing.SportReminder.schedule(context)
    }
    ActionButton("HEURE PLUS TARD (30 MIN)", y.holo) {
        sportMin = (sportMin + 30) % (24 * 60); com.yanis.arc.data.ProactivePrefs.setSportNudgeMinutes(context, sportMin); com.yanis.arc.briefing.SportReminder.schedule(context)
    }
    ActionButton("ESSAYER LE RAPPEL MAINTENANT", y.holo) {
        Thread {
            val said = runCatching { com.yanis.arc.briefing.SportReminder.run(context, force = true) }.getOrNull()
            message = if (said != null) "Notification envoyée." else "Rien à signaler pour l'instant, ou l'appli de sport n'a pas encore publié son résumé du jour."
        }.start()
    }
    }
    if (!sport) {
    Spacer(Modifier.height(8.dp))
    Text("Notifications lues à voix haute : l'urgent d'abord (appel, alarme, appel manqué, contact prioritaire, rappel, événement, notification classée importante par l'application), le reste en une phrase. YANIS ne devine pas l'urgence en lisant le contenu.", style = noteStyle, color = y.inkFaint)
    }
    if (message.isNotBlank()) Text(message, style = noteStyle, color = y.alert)
    if (!sport) Text("Android peut couper les applications en arrière-plan : l'arrivée peut parfois ne pas être détectée. Message, appel et paiement demandent toujours ton accord.", style = noteStyle, color = y.inkFaint)
}

/** Sites de discussion où YANIS écrit la recherche. Banques, paiements et comptes restent interdits. */
@Composable
private fun FillSitesSection() {
    val y = LocalYanis.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var state by remember { mutableStateOf(com.yanis.arc.accessibility.FillSites.load(context)) }
    var input by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    fun refresh() { state = com.yanis.arc.accessibility.FillSites.load(context) }
    Text("SITES OÙ YANIS REMPLIT LA RECHERCHE", style = sectionStyle, color = y.holo)
    Text("Dans le navigateur du téléphone (Chrome, Samsung Internet, Brave), pas dans les applications.", style = noteStyle, color = y.inkFaint)
    val all = com.yanis.arc.accessibility.FillSites.baseHosts + com.yanis.arc.accessibility.FillSites.suggestedHosts + state.custom.sorted()
    all.forEach { host ->
        ToggleRow(host, if (host in state.custom) "Ajouté par toi" else if (host in com.yanis.arc.accessibility.FillSites.baseHosts) "Site d'origine" else "Proposé",
            com.yanis.arc.accessibility.FillSites.isOn(state, host),
            { com.yanis.arc.accessibility.FillSites.setOn(context, host, it); refresh() }, y.holo)
    }
    OutlinedTextField(value = input, onValueChange = { input = it }, label = { Text("Ajouter un site : exemple.com", style = noteStyle) },
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth(),
        textStyle = noteStyle.copy(color = y.ink))
    ActionButton("AJOUTER", y.holo) {
        val error = com.yanis.arc.accessibility.FillSites.addCustom(context, input)
        message = error ?: "Site ajouté et activé."
        if (error == null) input = ""
        refresh()
    }
    if (state.custom.isNotEmpty()) ActionButton("RETIRER MES SITES AJOUTÉS", y.inkDim) {
        com.yanis.arc.accessibility.FillSites.removeAllCustom(context); message = "Sites ajoutés retirés."; refresh()
    }
    if (message.isNotBlank()) Text(message, style = noteStyle, color = y.alert)
    Text("Banques, paiements, comptes et mots de passe restent toujours interdits, même si tu les ajoutes. Les nouveaux sites n'ont pas été testés : si YANIS n'écrit pas dans un champ, c'est que le site est fait autrement.", style = noteStyle, color = y.inkFaint)
}


/** Ce que YANIS retient : lisible, effaçable ligne par ligne, avec confirmation puis possibilité de rétablir. */
@Composable
private fun MemorySection() {
    val y = LocalYanis.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val store = remember { com.yanis.arc.brain.MemoryStore(context) }
    var items by remember { mutableStateOf(store.all().toList().sortedBy { it.first.lowercase() }) }
    var asking by remember { mutableStateOf<String?>(null) } // clé en attente de confirmation, "*" = tout
    var undo by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    fun refresh() { items = store.all().toList().sortedBy { it.first.lowercase() } }
    Text("MÉMOIRE DE YANIS · ${items.size} / ${com.yanis.arc.brain.MemoryLabels.LIMIT}", style = sectionStyle, color = y.holo)
    if (items.isEmpty()) Text("La mémoire est vide. Dis « retiens que… » à YANIS pour y ajouter une information.", style = noteStyle, color = y.inkFaint)
    items.forEach { (key, value) ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                val label = com.yanis.arc.brain.MemoryLabels.label(key, value)
                if (label.isNotEmpty()) Text(label, style = noteStyle, color = y.inkFaint)
                Text(com.yanis.arc.brain.MemoryLabels.text(key, value), style = noteStyle, color = y.ink)
            }
            Box(
                Modifier.border(BorderStroke(1.dp, y.holo.copy(alpha = 0.6f)), RoundedCornerShape(3.dp))
                    .clickable { asking = key }.padding(horizontal = 10.dp, vertical = 6.dp)
            ) { Text("OUBLIER", style = noteStyle, color = y.holo) }
        }
        Spacer(Modifier.height(6.dp))
    }
    val target = asking
    if (target != null) {
        val shown = if (target == "*") "toute la mémoire (${items.size} informations)"
        else items.firstOrNull { it.first == target }?.let { "« ${com.yanis.arc.brain.MemoryLabels.text(it.first, it.second)} »" } ?: target
        Text("Oublier $shown ?", style = noteStyle, color = y.alert)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton("OUI, OUBLIER", y.alert) {
                val removed = if (target == "*") items else items.filter { it.first == target }
                if (target == "*") store.clear() else store.remove(target)
                undo = removed; asking = null; refresh()
            }
            ActionButton("ANNULER", y.holo) { asking = null }
        }
    }
    if (undo.isNotEmpty()) {
        Text("Oublié.", style = noteStyle, color = y.inkFaint)
        ActionButton("RÉTABLIR", y.holo) { undo.forEach { (k, v) -> store.remember(k, v) }; undo = emptyList(); refresh() }
    }
    if (items.isNotEmpty() && target == null) ActionButton("TOUT EFFACER", y.alert) { asking = "*" }
    Text("Tu peux aussi dire « retiens que… » ou « oublie… » à la voix. Les mots de passe, codes et numéros de carte ne sont jamais retenus. « Rétablir » ne marche que tant que tu restes sur cet écran.", style = noteStyle, color = y.inkFaint)
}


/** Hologramme posé dans la pièce avec la caméra (ARCore). Version 1, non testée sur le Fold. */
@Composable
private fun ArSection() {
    val y = LocalYanis.current
    Text("RÉALITÉ AUGMENTÉE", style = sectionStyle, color = y.holo)
    Text("Ouvre la caméra, repère une table ou le sol, puis touche l'écran : l'hologramme se pose là et reste en place quand tu tournes autour. Il demande « Services Google Play pour la RA » (gratuit).", style = noteStyle, color = y.inkFaint)
    ActionButton("OUVRIR L'HOLOGRAMME EN RA", y.holo) { com.yanis.arc.YanisQuickAccess.arOpen = true }
}


/** Analyse de données : photo d'un tableau, relevés Handisport, mesures du téléphone. */
@Composable
private fun AnalysisSection() {
    val y = LocalYanis.current
    Text("ANALYSE DE DONNÉES", style = sectionStyle, color = y.holo)
    Text("Photographie un tableau, ou analyse les relevés Handisport et les mesures du téléphone. Les calculs se font dans le téléphone, chaque chiffre garde sa source, et je te dis quand je ne peux pas conclure.", style = noteStyle, color = y.inkFaint)
    ActionButton("OUVRIR L'ANALYSE DE DONNÉES", y.holo) { com.yanis.arc.YanisQuickAccess.analysisOpen = true }
}

package com.yanis.arc.ui.hud

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanis.arc.assistant.AssistantState
import com.yanis.arc.assistant.AssistantTurn
import com.yanis.arc.assistant.YanisAssistant
import com.yanis.arc.ui.theme.LocalYanis
import com.yanis.arc.ui.theme.YanisPalette
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

// Couleurs validées sur l'aperçu Iron Man + Arc Reactor (v62)
private val IronGold = Color(0xFFF5B841)
private val IronAmber = Color(0xFFFF8A2A)
private val IronCrimson = Color(0xFFC82820)
private val IronBronzeDark = Color(0xFF3E160E)
private val ArcCyan = Color(0xFF35D6FF)
private val ArcCyanBright = Color(0xFF9FE8FF)
private val ArcNavyBg = Color(0xFF06121E)

enum class ConsoleBtnKind { KEYBOARD, TRANSCRIPT, SETTINGS }

/** Couleur d'état : l'interface ne ment jamais sur ce que fait YANIS. */
fun assistantColor(state: AssistantState, y: YanisPalette): Color = when (state) {
    AssistantState.IDLE -> y.inkDim
    AssistantState.LISTENING -> y.holo
    AssistantState.THINKING -> y.core
    AssistantState.EXECUTING -> IronGold
    AssistantState.SPEAKING -> y.ink
    AssistantState.ERROR -> y.alert
}

/**
 * Couleur d'état associée au noyau vocal.
 */
fun orbitalColor(state: AssistantState, y: YanisPalette): Color = when (state) {
    AssistantState.IDLE -> ArcCyan.copy(alpha = 0.80f)
    AssistantState.LISTENING -> ArcCyan
    AssistantState.THINKING -> ArcCyanBright
    AssistantState.EXECUTING -> IronGold
    AssistantState.SPEAKING -> y.accent
    AssistantState.ERROR -> y.alert
}

private val labelStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontWeight = FontWeight.Bold,
    fontSize = 9.5.sp,
    letterSpacing = 1.4.sp
)

private val bodyStyle = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.Medium,
    fontSize = 13.5.sp,
    lineHeight = 18.sp
)

private val lineStyle = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.Medium,
    fontSize = 12.5.sp,
    lineHeight = 17.sp
)

/**
 * Console vocale de YANIS, posée par-dessus l'interface existante.
 *
 * Deux niveaux de lecture, pour ne plus encombrer l'écran :
 *  1. un BANDEAU d'une ligne par intervenant (dernier échange), qui s'efface
 *     tout seul après quelques secondes ;
 *  2. la TRANSCRIPTION COMPLÈTE, en plein écran, uniquement sur demande.
 */
@Composable
fun YanisAssistantOverlay(
    assistant: YanisAssistant,
    modifier: Modifier = Modifier,
    /**
     * false quand le centre de commande est ouvert : il affiche déjà sa propre
     * console dans la bande basse, on évite un doublon.
     */
    showConsole: Boolean = true,
    /**
     * Écran extérieur du Fold : la console du bas serait un doublon
     * (l'écran extérieur a sa propre mise en page, YanisCoverCockpit),
     * mais la transcription et le plein écran restent disponibles.
     */
    compactConsole: Boolean = false
) {
    val y = LocalYanis.current
    val textMode = assistant.keyboardOpen
    var draft by remember { mutableStateOf("") }
    val state = assistant.state
    val color = orbitalColor(state, y)

    // Bandeau : visible quand quelque chose vient de se dire, puis s'efface.
    var stripVisible by remember { mutableStateOf(false) }
    val turnCount = assistant.turns.size
    LaunchedEffect(turnCount, state) {
        stripVisible = assistant.turns.isNotEmpty() || state == AssistantState.LISTENING
        if (stripVisible && state == AssistantState.IDLE) {
            delay(12_000)
            stripVisible = false
        }
    }

    Box(modifier.fillMaxSize()) {

        // ================= TRANSCRIPTION COMPLÈTE (plein écran) =================
        AnimatedVisibility(
            visible = assistant.conversationOpen,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(160))
        ) {
            TranscriptScreen(assistant = assistant, onClose = { assistant.toggleConversation() })
        }

        // ================= ALERTES & DERNIER ÉCHANGE SUR LE CENTRE DE COMMANDE =================
        // Quand `showConsole == false` (centre de commande SHIELD), les boutons vivent dans
        // `DockBand`. On affiche les alertes / autorisations / dernier échange en haut au centre
        // pour ne jamais déplacer ni chevaucher la console basse.
        if (!showConsole && !compactConsole && !assistant.conversationOpen) {
            Column(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 68.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                assistant.pendingScenario?.let { scenario ->
                    Row(
                        Modifier
                            .padding(bottom = 6.dp)
                            .border(BorderStroke(1.dp, y.accent2.copy(alpha = 0.6f)), RoundedCornerShape(2.dp))
                            .background(y.bg1.copy(alpha = 0.96f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(scenario.title.uppercase(), style = labelStyle, color = y.accent2)
                        Spacer(Modifier.width(12.dp))
                        HudChip("OUI", y.holo) { assistant.acceptPendingScenario() }
                        Spacer(Modifier.width(6.dp))
                        HudChip("NON", y.inkDim) { assistant.refusePendingScenario() }
                    }
                }
                assistant.needsPermission?.let { label ->
                    Row(
                        Modifier
                            .padding(bottom = 6.dp)
                            .border(BorderStroke(1.dp, y.alert.copy(alpha = 0.55f)), RoundedCornerShape(2.dp))
                            .background(y.bg1.copy(alpha = 0.96f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("AUTORISATION : ${label.uppercase()}", style = labelStyle, color = y.alert)
                        Spacer(Modifier.width(10.dp))
                        HudChip("OUVRIR", y.holo) { assistant.runPermissionAction(label) }
                    }
                }
                assistant.errorText?.let { message ->
                    Box(
                        Modifier
                            .padding(horizontal = 18.dp, vertical = 4.dp)
                            .border(BorderStroke(1.dp, y.alert.copy(alpha = 0.5f)), RoundedCornerShape(2.dp))
                            .background(y.bg1.copy(alpha = 0.96f))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            message,
                            style = bodyStyle,
                            color = y.alert,
                            modifier = Modifier.clickable { assistant.dismissError() }
                        )
                    }
                }
                AnimatedVisibility(
                    visible = stripVisible,
                    enter = fadeIn(tween(200)),
                    exit = fadeOut(tween(300))
                ) {
                    LastExchangeStrip(
                        assistant = assistant,
                        state = state,
                        onOpenTranscript = { assistant.toggleConversation() }
                    )
                }
            }
        }

        // ================= CONSOLE DU BAS =================
        if (showConsole && !compactConsole) Column(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // --- scénario proposé : OUI / NON
            assistant.pendingScenario?.let { scenario ->
                Row(
                    Modifier
                        .padding(bottom = 8.dp)
                        .border(
                            BorderStroke(1.dp, y.accent2.copy(alpha = 0.6f)),
                            RoundedCornerShape(2.dp)
                        )
                        .background(y.bg1.copy(alpha = 0.96f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(scenario.title.uppercase(), style = labelStyle, color = y.accent2)
                    Spacer(Modifier.width(12.dp))
                    HudChip("OUI", y.holo) { assistant.acceptPendingScenario() }
                    Spacer(Modifier.width(6.dp))
                    HudChip("NON", y.inkDim) { assistant.refusePendingScenario() }
                }
            }

            // --- autorisation manquante
            assistant.needsPermission?.let { label ->
                Row(
                    Modifier
                        .padding(bottom = 8.dp)
                        .border(
                            BorderStroke(1.dp, y.alert.copy(alpha = 0.55f)),
                            RoundedCornerShape(2.dp)
                        )
                        .background(y.bg1.copy(alpha = 0.96f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("AUTORISATION : ${label.uppercase()}", style = labelStyle, color = y.alert)
                    Spacer(Modifier.width(10.dp))
                    HudChip("OUVRIR", y.holo) { assistant.runPermissionAction(label) }
                }
            }

            // --- erreur (disparaît au toucher)
            assistant.errorText?.let { message ->
                Box(
                    Modifier
                        .padding(horizontal = 18.dp, vertical = 4.dp)
                        .border(
                            BorderStroke(1.dp, y.alert.copy(alpha = 0.5f)),
                            RoundedCornerShape(2.dp)
                        )
                        .background(y.bg1.copy(alpha = 0.96f))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        message,
                        style = bodyStyle,
                        color = y.alert,
                        modifier = Modifier.clickable { assistant.dismissError() }
                    )
                }
            }

            // --- commande tapée au clavier (secours si le micro est indisponible)
            if (textMode) {
                Row(
                    Modifier
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .fillMaxWidth()
                        .border(BorderStroke(1.dp, y.line), RoundedCornerShape(2.dp))
                        .background(y.bg1.copy(alpha = 0.96f))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        singleLine = true,
                        textStyle = bodyStyle.copy(color = y.ink),
                        cursorBrush = SolidColor(y.holo),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = {
                            if (draft.isNotBlank()) {
                                assistant.submit(draft)
                                draft = ""
                            }
                        }),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            if (draft.isEmpty()) {
                                Text("Écris ta demande à YANIS…", style = bodyStyle, color = y.inkFaint)
                            }
                            inner()
                        }
                    )
                    Spacer(Modifier.width(8.dp))
                    HudChip("ENVOYER", y.holo) {
                        if (draft.isNotBlank()) {
                            assistant.submit(draft)
                            draft = ""
                        }
                    }
                }
            }

            // --- bandeau compact du dernier échange
            AnimatedVisibility(
                visible = stripVisible && !assistant.conversationOpen,
                enter = fadeIn(tween(200)),
                exit = fadeOut(tween(300))
            ) {
                LastExchangeStrip(
                    assistant = assistant,
                    state = state,
                    onOpenTranscript = { assistant.toggleConversation() }
                )
            }

            // --- état réel + moteur + mot d'activation
            Row(
                Modifier.padding(top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(5.dp).background(color, CircleShape))
                Spacer(Modifier.width(6.dp))
                Text(
                    state.label + "  ·  " + assistant.engineLabel,
                    style = labelStyle,
                    color = if (state == AssistantState.IDLE) y.inkDim else color
                )
                if (assistant.wakeEnabled) {
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.size(4.dp).background(y.holo, CircleShape))
                    Spacer(Modifier.width(4.dp))
                    Text("« YANIS »", style = labelStyle, color = y.holo)
                }
            }

            // --- boutons validés (orbe central Iron Man + 3 petits ronds bleus à fin liseré or)
            Row(
                Modifier.padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AssistantRoundButton(
                    kind = ConsoleBtnKind.KEYBOARD,
                    active = textMode,
                    btnSize = 42.dp,
                    onClick = { assistant.toggleKeyboard() }
                )
                MicOrb(
                    state = state,
                    level = assistant.level,
                    color = color,
                    onClick = { assistant.onMicTap() },
                    orbSize = 98.dp
                )
                AssistantRoundButton(
                    kind = ConsoleBtnKind.TRANSCRIPT,
                    active = assistant.conversationOpen,
                    btnSize = 42.dp,
                    onClick = { assistant.toggleConversation() }
                )
                AssistantRoundButton(
                    kind = ConsoleBtnKind.SETTINGS,
                    active = assistant.settingsOpen,
                    btnSize = 42.dp,
                    onClick = { assistant.openSettings() }
                )
            }
        }
    }
}

/**
 * Bandeau discret : au maximum une ligne « VOUS » et une ligne « YANIS ».
 * Pendant l'écoute, il affiche la transcription en direct.
 * Un appui ouvre la transcription complète.
 */
@Composable
private fun LastExchangeStrip(
    assistant: YanisAssistant,
    state: AssistantState,
    onOpenTranscript: () -> Unit
) {
    val y = LocalYanis.current
    val lastUser = assistant.turns.lastOrNull { it.role == "vous" }
    val lastYanis = assistant.turns.lastOrNull {
        it.role == "yanis" && !it.text.startsWith("✓") && !it.text.startsWith("✗")
    }
    val listening = state == AssistantState.LISTENING
    val live = assistant.liveTranscript

    val pending = assistant.pendingConfirmation
    if (pending != null) {
        Column(
            Modifier
                .padding(horizontal = 22.dp, vertical = 4.dp)
                .widthIn(max = 360.dp)
                .border(BorderStroke(1.dp, y.holo), RoundedCornerShape(2.dp))
                .background(y.bg1.copy(alpha = 0.92f))
                .padding(horizontal = 10.dp, vertical = 7.dp)
        ) {
            Text("À CONFIRMER À VOIX HAUTE", style = lineStyle, color = y.holo)
            Text(pending, style = lineStyle, color = y.ink, maxLines = 6, overflow = TextOverflow.Ellipsis)
            Text("Dis « oui » pour exécuter, « non » pour annuler.", style = lineStyle, color = y.inkDim)
        }
        return
    }

    if (!listening && lastUser == null && lastYanis == null) return

    Column(
        Modifier
            .padding(horizontal = 22.dp, vertical = 4.dp)
            .widthIn(max = 360.dp)
            .border(BorderStroke(1.dp, y.line.copy(alpha = 0.8f)), RoundedCornerShape(2.dp))
            .background(y.bg1.copy(alpha = 0.88f))
            .clickable { onOpenTranscript() }
            .padding(horizontal = 10.dp, vertical = 7.dp)
    ) {
        if (listening) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PulsingDot(y.holo)
                Spacer(Modifier.width(6.dp))
                Text(
                    live.ifBlank { "Je t'écoute…" },
                    style = lineStyle,
                    color = y.holo,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            lastUser?.let {
                Text(
                    "« ${it.text} »",
                    style = lineStyle,
                    color = y.inkDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            lastYanis?.let {
                Spacer(Modifier.height(2.dp))
                Text(
                    it.text,
                    style = lineStyle,
                    color = if (it.ok) y.ink else y.alert,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Transcription complète, en plein écran — plus de panneau qui mange le HUD. */
@Composable
private fun TranscriptScreen(
    assistant: YanisAssistant,
    onClose: () -> Unit
) {
    val y = LocalYanis.current
    val listState = rememberLazyListState()
    val count = assistant.turns.size

    LaunchedEffect(count) {
        if (count > 0) listState.animateScrollToItem(count - 1)
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(y.bg0.copy(alpha = 0.985f))
            .padding(horizontal = 18.dp, vertical = 16.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("TRANSCRIPTION", style = labelStyle, color = y.holo)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    "EFFACER",
                    style = labelStyle,
                    color = y.alert,
                    modifier = Modifier.clickable { assistant.clearConversation() }
                )
                Text(
                    "FERMER",
                    style = labelStyle,
                    color = y.ink,
                    modifier = Modifier.clickable { onClose() }
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        if (assistant.turns.isEmpty()) {
            Text(
                "Aucun échange pour l'instant. Dis « Yanis » ou touche le noyau vocal.",
                style = bodyStyle, color = y.inkFaint
            )
        } else {
            LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
                items(assistant.turns) { turn: AssistantTurn ->
                    val isUser = turn.role == "vous"
                    Column(Modifier.padding(vertical = 6.dp)) {
                        Text(
                            if (isUser) "VOUS" else "YANIS",
                            style = labelStyle,
                            color = if (isUser) y.inkDim else if (turn.ok) y.holo else y.alert
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            turn.text,
                            style = bodyStyle,
                            color = if (isUser) y.ink else if (turn.ok) y.ink else y.alert
                        )
                    }
                }
            }
        }
    }
}

/** Petit point qui respire, pour signaler une écoute réelle. */
@Composable
private fun PulsingDot(color: Color) {
    val transition = rememberInfiniteTransition(label = "dot")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "alpha"
    )
    Box(Modifier.size(5.dp).background(color.copy(alpha = alpha), CircleShape))
}

@Composable
private fun HudChip(label: String, color: Color, onClick: () -> Unit) {
    val y = LocalYanis.current
    Box(
        Modifier
            .background(y.bg2.copy(alpha = 0.92f), RoundedCornerShape(2.dp))
            .border(BorderStroke(1.dp, color.copy(alpha = 0.65f)), RoundedCornerShape(2.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(label, style = labelStyle, color = color)
    }
}

/**
 * Petit bouton rond validé (v62 — conforme à `reference_yanis_ironman.png`) :
 * - fond nuit profond,
 * - anneau intérieur bleu cyan lumineux + icône vectorielle cyan nette,
 * - fin liseré extérieur or brossé très discret en rappel du noyau Iron Man.
 */
@Composable
fun AssistantRoundButton(
    kind: ConsoleBtnKind,
    active: Boolean,
    btnSize: Dp = 42.dp,
    onClick: () -> Unit
) {
    Box(
        Modifier
            .size(btnSize)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = size.minDimension / 2f
            val cyanAlpha = if (active) 1f else 0.88f
            val iconCol = if (active) Color(0xFFEDF7FF) else ArcCyanBright

            // Halo externe bleu-cyan léger
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(
                        ArcCyan.copy(alpha = if (active) 0.32f else 0.18f),
                        Color.Transparent
                    ),
                    center = c,
                    radius = r
                ),
                radius = r,
                center = c
            )

            // Disque intérieur bleu nuit profond
            drawCircle(
                color = if (active) Color(0xFF0B2236) else ArcNavyBg.copy(alpha = 0.95f),
                radius = r * 0.84f,
                center = c
            )

            // Fin liseré extérieur gris titane brossé (rappel réacteur Mark VI)
            drawCircle(
                color = Color(0xFF9AB0C4).copy(alpha = if (active) 0.72f else 0.44f),
                radius = r * 0.92f,
                center = c,
                style = Stroke(width = u(0.95f))
            )

            // Anneau principal bleu cyan lumineux
            drawCircle(
                color = ArcCyan.copy(alpha = cyanAlpha),
                radius = r * 0.82f,
                center = c,
                style = Stroke(width = u(1.6f))
            )

            // Icône vectorielle nette au centre (insensible aux polices emoji Samsung)
            when (kind) {
                ConsoleBtnKind.KEYBOARD -> {
                    val kw = r * 0.78f
                    val kh = r * 0.52f
                    val topLeft = Offset(c.x - kw / 2f, c.y - kh / 2f)
                    drawRoundRect(
                        color = iconCol,
                        topLeft = topLeft,
                        size = Size(kw, kh),
                        cornerRadius = CornerRadius(u(1.8f), u(1.8f)),
                        style = Stroke(width = u(1.3f))
                    )
                    // 2 rangées de touches + barre espace
                    for (row in 0..1) {
                        val ky = topLeft.y + kh * (0.28f + row * 0.25f)
                        for (col in 0..3) {
                            val kx = topLeft.x + kw * (0.20f + col * 0.20f)
                            drawCircle(iconCol, radius = u(0.95f), center = Offset(kx, ky))
                        }
                    }
                    drawLine(
                        color = iconCol,
                        start = Offset(c.x - kw * 0.24f, topLeft.y + kh * 0.77f),
                        end = Offset(c.x + kw * 0.24f, topLeft.y + kh * 0.77f),
                        strokeWidth = u(1.25f),
                        cap = StrokeCap.Round
                    )
                }
                ConsoleBtnKind.TRANSCRIPT -> {
                    val lw = r * 0.68f
                    val dy = r * 0.24f
                    for (k in -1..1) {
                        drawLine(
                            color = iconCol,
                            start = Offset(c.x - lw / 2f, c.y + k * dy),
                            end = Offset(c.x + lw / 2f, c.y + k * dy),
                            strokeWidth = u(1.55f),
                            cap = StrokeCap.Round
                        )
                    }
                }
                ConsoleBtnKind.SETTINGS -> {
                    val gr = r * 0.28f
                    drawCircle(
                        color = iconCol,
                        radius = gr,
                        center = c,
                        style = Stroke(width = u(1.5f))
                    )
                    drawCircle(
                        color = iconCol.copy(alpha = 0.85f),
                        radius = r * 0.09f,
                        center = c
                    )
                    for (i in 0 until 8) {
                        val a = Math.toRadians((i * 45.0))
                        val ca = cos(a).toFloat()
                        val sa = sin(a).toFloat()
                        drawLine(
                            color = iconCol,
                            start = Offset(c.x + ca * (gr + u(0.6f)), c.y + sa * (gr + u(0.6f))),
                            end = Offset(c.x + ca * (r * 0.44f), c.y + sa * (r * 0.44f)),
                            strokeWidth = u(1.55f),
                            cap = StrokeCap.Round
                        )
                    }
                }
            }
        }
    }
}

/**
 * Noyau vocal YANIS (v89 — Réacteur Mark VI à triangle angulaire en gris titane & bleuté cyan) :
 * - Châssis circulaire en gris acier/titane brossé (#1C2836 / #9EB2C6 / #5F758B) ;
 * - Couronne graduée contre-rotative gris argenté & cyan glacé + 3 arcs externes bleutés ;
 * - 6 chambres plasma bleuté-cyan séparées par 6 montants radiaux gris métallique ;
 * - Cœur triangulaire équilatéral inversé à angles vifs (gris métallique + cyan + foyer blanc)
 *   réagissant en temps réel à la voix (écoute), à la réflexion et aux erreurs.
 */
@Composable
fun MicOrb(
    state: AssistantState,
    level: Float,
    color: Color,
    onClick: () -> Unit,
    orbSize: Dp = 96.dp
) {
    val y = LocalYanis.current
    val transition = rememberInfiniteTransition(label = "mic")
    val spin by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            tween(
                durationMillis = when (state) {
                    AssistantState.THINKING -> 2400
                    AssistantState.LISTENING -> 5600
                    else -> 14000
                },
                easing = LinearEasing
            )
        ),
        label = "spin"
    )
    val counterSpin by transition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            tween(
                durationMillis = when (state) {
                    AssistantState.THINKING -> 3000
                    AssistantState.LISTENING -> 7000
                    else -> 18000
                },
                easing = LinearEasing
            )
        ),
        label = "counterSpin"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.90f,
        targetValue = 1.02f,
        animationSpec = infiniteRepeatable(tween(1500), RepeatMode.Reverse),
        label = "pulse"
    )

    val amplitude = if (state == AssistantState.LISTENING || (state == AssistantState.SPEAKING && level > 0.01f)) 0.84f + level * 0.28f else pulse
    val isError = state == AssistantState.ERROR

    // Palette Gris Titane brossé + Bleuté Cyan (Mark VI)
    val slateDark = Color(0xFF141E2A)
    val slateMid = Color(0xFF283747)
    val steelLight = if (isError) y.alert else Color(0xFFA8BCCF)
    val steelRim = if (isError) y.alert else Color(0xFF758B9F)
    val cyanDeep = if (isError) y.alert else Color(0xFF1978C8)
    val cyanMain = if (isError) y.alert else Color(0xFF38C6F4)
    val cyanIce = if (isError) y.alert else Color(0xFFA8F2FF)

    Box(
        Modifier
            .size(orbSize)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = size.minDimension / 2f

            // 1. Halo ambiant bleuté-cyan
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(
                        cyanMain.copy(alpha = 0.34f * amplitude),
                        cyanDeep.copy(alpha = 0.16f * amplitude),
                        Color.Transparent
                    ),
                    center = center,
                    radius = radius
                ),
                radius = radius,
                center = center
            )

            // 2. 3 arcs externes bleutés-cyan rotatifs + bague acier externe
            drawCircle(
                color = steelRim.copy(alpha = 0.55f),
                radius = radius * 0.95f,
                center = center,
                style = Stroke(width = u(1.0f))
            )
            rotate(spin * 0.65f, pivot = center) {
                val rOut = radius * 0.94f
                for (i in 0 until 3) {
                    drawArc(
                        color = cyanMain.copy(alpha = 0.85f),
                        startAngle = i * 120f + 8f,
                        sweepAngle = 56f,
                        useCenter = false,
                        topLeft = Offset(center.x - rOut, center.y - rOut),
                        size = Size(rOut * 2f, rOut * 2f),
                        style = Stroke(width = u(1.8f), cap = StrokeCap.Round)
                    )
                }
            }

            // 3. Châssis annulaire gris titane sombre biseauté
            drawCircle(
                brush = Brush.radialGradient(
                    0.0f to Color(0xFF07111C),
                    0.64f to slateDark,
                    0.86f to slateMid,
                    1.0f to slateDark,
                    center = center,
                    radius = radius * 0.88f
                ),
                radius = radius * 0.88f,
                center = center
            )
            drawCircle(
                color = steelLight.copy(alpha = 0.82f),
                radius = radius * 0.86f,
                center = center,
                style = Stroke(width = u(1.5f))
            )

            // 4. Couronne dentée contre-rotative (48 graduations gris argenté & cyan glacé)
            rotate(counterSpin, pivot = center) {
                for (i in 0 until 48) {
                    val a = Math.toRadians((i * 7.5))
                    val maj = i % 4 == 0
                    val r1 = radius * (if (maj) 0.69f else 0.72f)
                    val r2 = radius * (if (maj) 0.81f else 0.78f)
                    drawLine(
                        color = if (maj) steelLight.copy(alpha = 0.95f) else cyanIce.copy(alpha = 0.72f),
                        start = Offset(center.x + cos(a).toFloat() * r1, center.y + sin(a).toFloat() * r1),
                        end = Offset(center.x + cos(a).toFloat() * r2, center.y + sin(a).toFloat() * r2),
                        strokeWidth = u(if (maj) 1.5f else 0.85f)
                    )
                }
            }

            // 5. Chambre plasma bleutée-cyan + 6 montants radiaux gris métallique (Mark VI)
            val chamberR = radius * 0.65f
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(
                        cyanIce.copy(alpha = 0.92f),
                        cyanMain.copy(alpha = 0.82f),
                        cyanDeep.copy(alpha = 0.88f)
                    ),
                    center = center,
                    radius = chamberR
                ),
                radius = chamberR,
                center = center
            )
            for (k in 0 until 6) {
                val a = Math.toRadians((30.0 + k * 60.0))
                val ca = cos(a).toFloat()
                val sa = sin(a).toFloat()
                drawLine(
                    color = slateDark,
                    start = Offset(center.x + ca * (radius * 0.22f), center.y + sa * (radius * 0.22f)),
                    end = Offset(center.x + ca * chamberR, center.y + sa * chamberR),
                    strokeWidth = u(3.2f)
                )
                drawLine(
                    color = steelRim.copy(alpha = 0.85f),
                    start = Offset(center.x + ca * (radius * 0.24f), center.y + sa * (radius * 0.24f)),
                    end = Offset(center.x + ca * chamberR, center.y + sa * chamberR),
                    strokeWidth = u(1.1f)
                )
            }
            drawCircle(
                color = steelLight.copy(alpha = 0.90f),
                radius = chamberR,
                center = center,
                style = Stroke(width = u(1.5f))
            )

            // 6. CŒUR TRIANGULAIRE ANGULAIRE MARK VI (armature gris titane + cœur bleuté-cyan/blanc)
            val yOff = radius * 0.045f
            fun triPath(rad: Float): Path = Path().apply {
                val angles = doubleArrayOf(-Math.PI / 6.0, Math.PI / 2.0, 7.0 * Math.PI / 6.0)
                angles.forEachIndexed { idx, ang ->
                    val px = center.x + cos(ang).toFloat() * rad
                    val py = center.y + sin(ang).toFloat() * rad + yOff
                    if (idx == 0) moveTo(px, py) else lineTo(px, py)
                }
                close()
            }

            val triScale = amplitude.coerceIn(0.88f, 1.08f)
            val outerTriR = radius * 0.54f * triScale
            val midTriR = radius * 0.42f * triScale
            val innerTriR = radius * 0.29f * triScale

            // Cadre triangulaire biseauté gris métallique sombre
            drawPath(path = triPath(outerTriR), color = slateDark.copy(alpha = 0.94f))
            drawPath(
                path = triPath(outerTriR),
                color = steelLight,
                style = Stroke(width = u(2.1f), join = StrokeJoin.Miter)
            )

            // Triangle intermédiaire bleuté-cyan lumineux
            drawPath(
                path = triPath(midTriR),
                brush = Brush.radialGradient(
                    listOf(Color.White, cyanIce, cyanMain),
                    center = Offset(center.x, center.y + yOff * 0.5f),
                    radius = midTriR
                )
            )
            drawPath(
                path = triPath(midTriR),
                color = cyanMain,
                style = Stroke(width = u(1.8f), join = StrokeJoin.Miter)
            )

            // Foyer triangulaire central blanc-cyan incandescent
            drawPath(
                path = triPath(innerTriR),
                color = Color.White.copy(alpha = if (state == AssistantState.IDLE) 0.92f else 1f)
            )
        }
        if (isError) {
            Text(
                "!",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = (orbSize.value * 0.16f).sp
            )
        }
    }
}

/** Petite ligne d'état réutilisable ailleurs dans l'interface. */
@Composable
fun YanisStatusLine(state: AssistantState, engine: String, modifier: Modifier = Modifier) {
    val y = LocalYanis.current
    val color = assistantColor(state, y)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(4.dp).background(color, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(
            "${state.label} · $engine",
            style = labelStyle,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}


/* ================================================================
   CONSOLE DU CENTRE DE COMMANDE (bande basse, sans chevauchement)
   Même noyau Iron Man + Arc Reactor et mêmes 3 petits boutons bleus.
   ================================================================ */
@Composable
fun YanisTopConsole(
    assistant: YanisAssistant,
    modifier: Modifier = Modifier,
    orbSize: Dp = 64.dp,
    stackedStatus: Boolean = false
) {
    val y = LocalYanis.current
    val state = assistant.state
    val color = orbitalColor(state, y)
    var draft by remember { mutableStateOf("") }
    val smallBtnSize = (orbSize.value * 0.48f).coerceIn(30f, 40f).dp

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Saisie clavier compacte si ⌨ est activé depuis le centre de commande
        if (assistant.keyboardOpen) {
            Row(
                Modifier
                    .padding(bottom = 4.dp)
                    .widthIn(max = 340.dp)
                    .border(BorderStroke(1.dp, y.line), RoundedCornerShape(4.dp))
                    .background(y.bg1.copy(alpha = 0.96f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    singleLine = true,
                    textStyle = lineStyle.copy(color = y.ink),
                    cursorBrush = SolidColor(y.holo),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = {
                        if (draft.isNotBlank()) {
                            assistant.submit(draft)
                            draft = ""
                        }
                    }),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (draft.isEmpty()) {
                            Text("Écris à YANIS…", style = lineStyle, color = y.inkFaint)
                        }
                        inner()
                    }
                )
                Spacer(Modifier.width(6.dp))
                HudChip("OK", y.holo) {
                    if (draft.isNotBlank()) {
                        assistant.submit(draft)
                        draft = ""
                    }
                }
            }
        }

        if (stackedStatus) {
            Row(
                Modifier.padding(bottom = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(4.dp).background(color, CircleShape))
                Spacer(Modifier.width(5.dp))
                Text(
                    "${state.label}  ·  ${assistant.engineLabel}",
                    style = labelStyle,
                    color = if (state == AssistantState.IDLE) y.inkDim else color,
                    maxLines = 1
                )
                if (assistant.wakeEnabled) {
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.size(4.dp).background(y.holo, CircleShape))
                    Spacer(Modifier.width(4.dp))
                    Text("« YANIS »", style = labelStyle, color = y.holo, maxLines = 1)
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AssistantRoundButton(
                    kind = ConsoleBtnKind.KEYBOARD,
                    active = assistant.keyboardOpen,
                    btnSize = smallBtnSize,
                    onClick = { assistant.toggleKeyboard() }
                )
                MicOrb(
                    state = state,
                    level = assistant.level,
                    color = color,
                    onClick = { assistant.onMicTap() },
                    orbSize = orbSize
                )
                AssistantRoundButton(
                    kind = ConsoleBtnKind.TRANSCRIPT,
                    active = assistant.conversationOpen,
                    btnSize = smallBtnSize,
                    onClick = { assistant.toggleConversation() }
                )
                AssistantRoundButton(
                    kind = ConsoleBtnKind.SETTINGS,
                    active = assistant.settingsOpen,
                    btnSize = smallBtnSize,
                    onClick = { assistant.openSettings() }
                )
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        state.label,
                        style = labelStyle,
                        color = if (state == AssistantState.IDLE) y.inkDim else color
                    )
                    Text(
                        assistant.engineLabel,
                        style = labelStyle,
                        color = y.inkDim
                    )
                    if (assistant.wakeEnabled) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(3.dp).background(y.holo, CircleShape))
                            Spacer(Modifier.width(3.dp))
                            Text("« YANIS »", style = labelStyle, color = y.holo)
                        }
                    }
                }
                Spacer(Modifier.width(10.dp))
                AssistantRoundButton(
                    kind = ConsoleBtnKind.KEYBOARD,
                    active = assistant.keyboardOpen,
                    btnSize = smallBtnSize,
                    onClick = { assistant.toggleKeyboard() }
                )
                Spacer(Modifier.width(8.dp))
                MicOrb(
                    state = state,
                    level = assistant.level,
                    color = color,
                    onClick = { assistant.onMicTap() },
                    orbSize = orbSize
                )
                Spacer(Modifier.width(8.dp))
                AssistantRoundButton(
                    kind = ConsoleBtnKind.TRANSCRIPT,
                    active = assistant.conversationOpen,
                    btnSize = smallBtnSize,
                    onClick = { assistant.toggleConversation() }
                )
                Spacer(Modifier.width(8.dp))
                AssistantRoundButton(
                    kind = ConsoleBtnKind.SETTINGS,
                    active = assistant.settingsOpen,
                    btnSize = smallBtnSize,
                    onClick = { assistant.openSettings() }
                )
            }
        }
    }
}

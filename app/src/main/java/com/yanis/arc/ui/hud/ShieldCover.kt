package com.yanis.arc.ui.hud

import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanis.arc.EdithApp
import com.yanis.arc.assistant.YanisAssistant
import com.yanis.arc.data.MusicNow
import com.yanis.arc.data.SystemSnapshot
import com.yanis.arc.data.WeatherNow
import com.yanis.arc.launch
import com.yanis.arc.ui.screens.drawMark6OrbitalReactor
import com.yanis.arc.ui.theme.LocalYanis

/**
 * ÉCRAN EXTERNE — « écran de couverture » du Fold 5.
 *
 * Le centre de commande est dessiné sur une photo 1024 × 576 (16:9, paysage).
 * Sur l'écran extérieur (environ 900 × 2316 px, ~2,55:1 en portrait), cette
 * photo n'occuperait que 22 % de la hauteur et laisserait deux bandes noires
 * de 900 px : les boutons se retrouveraient minuscules au milieu d'un écran
 * vide. On ne peut pas « agrandir » une image 16:9 sur un écran 2,5 fois plus
 * haut sans la déformer : il faut donc une AUTRE mise en page, verticale.
 *
 * Celle-ci reprend l'essentiel utilisable d'une main, au pouce :
 *   heure + batterie + météo → l'orbe YANIS → la musique → les applis → le bas.
 * Tout est empilé, aucune position absolue, donc rien ne peut se chevaucher
 * quelle que soit la taille réelle de l'écran extérieur.
 */
@Composable
fun YanisCoverCockpit(
    sys: SystemSnapshot,
    weather: WeatherNow,
    music: MusicNow,
    clock: Triple<String, String, String>,
    notifCount: Int,
    assistant: YanisAssistant?,
    apps: List<EdithApp>,
    onSay: (String) -> Unit,
    onOpenDrawer: () -> Unit,
    onOpenComms: () -> Unit,
    onLock: () -> Unit
) {
    val y = LocalYanis.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val state = assistant?.state ?: com.yanis.arc.assistant.AssistantState.IDLE
    val orbColor = orbitalColor(state, y)

    // v55 — VEILLE DE L'ÉCRAN EXTÉRIEUR : au bout de 20 s sans toucher, il ne
    // reste que l'heure et l'orbe. Un appui réveille le reste. C'est la
    // meilleure économie de batterie possible sans éteindre l'écran.
    // L'horodatage vit dans un tableau : le toucher ne provoque AUCUNE
    // recomposition, seul le passage en veille en provoque une. Sans cela,
    // chaque mouvement de doigt recomposait tout le cockpit.
    val lastTouch = remember { longArrayOf(System.currentTimeMillis()) }
    var idle by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            val shouldSleep = System.currentTimeMillis() - lastTouch[0] > 20_000
            if (shouldSleep != idle) idle = shouldSleep
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(y.bg0)
            // observé à la passe INITIALE : on ne consomme pas les appuis, les
            // boutons continuent de fonctionner normalement.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial)
                        lastTouch[0] = System.currentTimeMillis()
                        if (idle) idle = false
                    }
                }
            }
    ) {
        if (idle) {
            val infIdle = rememberInfiniteTransition(label = "coverIdle")
            val spinIdle by infIdle.animateFloat(
                0f, 360f,
                infiniteRepeatable(tween(28_000, easing = LinearEasing)),
                label = "si"
            )
            BoxWithConstraints(
                Modifier
                    .fillMaxSize()
                    .background(androidx.compose.ui.graphics.Color(0xFF030A12))
                    .clickable { lastTouch[0] = System.currentTimeMillis(); idle = false }
                    .padding(16.dp)
            ) {
                val rSize = minOf(maxWidth * 0.82f, maxHeight * 0.44f)
                Column(
                    Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        clock.second,
                        style = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 44.sp,
                            letterSpacing = 1.5.sp
                        ),
                        color = y.holo.copy(alpha = 0.90f),
                        maxLines = 1
                    )
                    Spacer(Modifier.height(22.dp))
                    Canvas(Modifier.size(rSize)) {
                        drawMark6OrbitalReactor(
                            t = 1f,
                            continuousDeg = spinIdle,
                            wakeFactor = 0.85f
                        )
                    }
                    Spacer(Modifier.height(22.dp))
                    Text("SYSTEM ONLINE — YANIS", style = CoverLabel, color = y.holo.copy(alpha = 0.8f))
                }
            }
        } else {

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {

        // ------------------------------------------------ HAUT : heure + état
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    clock.second,
                    style = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 34.sp,
                        letterSpacing = 1.5.sp
                    ),
                    color = y.holo,
                    maxLines = 1
                )
                Text(
                    clock.third,
                    style = CoverLabel,
                    color = y.inkFaint
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    "${sys.batteryPct} %" + if (sys.charging) " ⚡" else "",
                    style = CoverValue,
                    color = if (sys.batteryPct <= 15) y.alert else y.ink
                )
                Text(sys.network, style = CoverLabel, color = y.inkDim)
                Text(
                    "${weather.tempC}° · ${weather.city}",
                    style = CoverLabel,
                    color = y.inkDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        CoverRule(y.holo.copy(alpha = 0.35f))

        // ------------------------------------------------ YANIS : orbe + état
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            MicOrb(
                state = state,
                level = assistant?.level ?: 0f,
                color = orbColor,
                onClick = { assistant?.onMicTap() },
                orbSize = 116.dp
            )
            Spacer(Modifier.height(4.dp))
            Text(state.label, style = CoverValue, color = orbColor)
            Text(
                assistant?.engineLabel ?: "MOTEUR LOCAL",
                style = CoverLabel,
                color = y.inkDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            // Dernier échange : la transcription ne doit jamais prendre l'écran.
            val turns = assistant?.turns.orEmpty()
            val last = turns.lastOrNull()
            if (last != null) {
                Spacer(Modifier.height(6.dp))
                val question = turns.lastOrNull { it.role == "vous" }?.text
                if (!question.isNullOrBlank()) {
                    Text(
                        question,
                        style = CoverLabel,
                        color = y.inkFaint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    last.text,
                    style = CoverLabel,
                    color = if (last.ok) y.inkDim else y.alert,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CoverChip("⌨ CLAVIER", assistant?.keyboardOpen == true, y) {
                    assistant?.toggleKeyboard()
                }
                CoverChip("☰ ÉCHANGES", assistant?.conversationOpen == true, y) {
                    assistant?.toggleConversation()
                }
                CoverChip("⚙ RÉGLAGES", false, y) {
                    assistant?.openSettings()
                }
            }
        }

        CoverRule(y.holo.copy(alpha = 0.2f))

        // ------------------------------------------------ MUSIQUE
        Column(
            Modifier
                .fillMaxWidth()
                .border(BorderStroke(1.dp, y.holo.copy(alpha = 0.3f)), RoundedCornerShape(2.dp))
                .background(y.bg1.copy(alpha = 0.6f), RoundedCornerShape(2.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Text(
                if (music.active) music.title else "AUCUNE LECTURE",
                style = CoverValue,
                color = if (music.active) y.ink else y.inkFaint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (music.active) {
                Text(music.artist, style = CoverLabel, color = y.inkDim, maxLines = 1)
            }
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CoverChip("⏮", false, y, Modifier.weight(1f)) {
                    assistant?.controller?.media("previous")?.let { onSay(it.spoken) }
                }
                CoverChip(if (music.playing) "⏸" else "▶", music.playing, y, Modifier.weight(1f)) {
                    assistant?.controller?.media("play")?.let { onSay(it.spoken) }
                }
                CoverChip("⏭", false, y, Modifier.weight(1f)) {
                    assistant?.controller?.media("next")?.let { onSay(it.spoken) }
                }
                CoverChip("VOL −", false, y, Modifier.weight(1f)) {
                    assistant?.controller?.adjustVolume(-2)?.let { onSay(it.spoken) }
                }
                CoverChip("VOL +", false, y, Modifier.weight(1f)) {
                    assistant?.controller?.adjustVolume(+2)?.let { onSay(it.spoken) }
                }
            }
        }

        // ------------------------------------------------ APPLIS
        Text("APPLIS", style = CoverLabel, color = y.holo)
        apps.take(9).chunked(3).forEach { row ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                row.forEach { app ->
                    Box(
                        Modifier
                            .weight(1f)
                            .border(
                                BorderStroke(1.dp, y.holo.copy(alpha = 0.3f)),
                                RoundedCornerShape(2.dp)
                            )
                            .clickable { onSay(app.launch(ctx)) }
                            .padding(horizontal = 6.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            app.label,
                            style = CoverLabel,
                            color = y.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                // garde l'alignement des colonnes quand la ligne est incomplète
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }

        // ------------------------------------------------ BAS
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CoverChip("▦ TOUTES LES APPLIS", false, y, Modifier.weight(1f)) { onOpenDrawer() }
            CoverChip(
                if (notifCount > 0) "◈ COMMS ($notifCount)" else "◈ COMMS",
                notifCount > 0, y, Modifier.weight(1f)
            ) { onOpenComms() }
            CoverChip("VERROUILLER", false, y, Modifier.weight(1f)) { onLock() }
        }
            Spacer(Modifier.height(6.dp))
        }
    }
    }
}

private val CoverLabel = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontWeight = FontWeight.Bold,
    fontSize = 11.sp,
    letterSpacing = 1.2.sp
)

private val CoverValue = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontWeight = FontWeight.Bold,
    fontSize = 14.5.sp,
    letterSpacing = 0.8.sp
)

@Composable
private fun CoverRule(color: androidx.compose.ui.graphics.Color) {
    Box(Modifier.fillMaxWidth().height(1.dp).background(color))
}

@Composable
private fun CoverChip(
    label: String,
    active: Boolean,
    y: com.yanis.arc.ui.theme.YanisPalette,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier
            .border(
                BorderStroke(1.dp, if (active) y.holo else y.holo.copy(alpha = 0.3f)),
                RoundedCornerShape(2.dp)
            )
            .background(
                if (active) y.holo.copy(alpha = 0.12f) else y.bg2.copy(alpha = 0.9f),
                RoundedCornerShape(2.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 6.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            style = CoverLabel,
            color = if (active) y.holo else y.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Vrai sur l'écran extérieur du Fold (très haut et étroit).
 *
 * Le seuil est volontairement large : l'écran intérieur en portrait est à
 * environ 1,2:1 et le paysage à 0,83:1, l'extérieur à environ 2,55:1. On ne
 * bascule donc jamais par erreur sur l'écran intérieur.
 *
 * On lit LocalConfiguration ET non les contraintes, car MainActivity en a
 * besoin AVANT de dessiner l'hologramme (pour ne pas doubler les panneaux).
 */
@Composable
fun isCoverDisplay(): Boolean {
    val cfg = LocalConfiguration.current
    return cfg.screenHeightDp > cfg.screenWidthDp * 1.7f
}

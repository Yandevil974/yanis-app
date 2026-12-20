package com.yanis.arc.ui.hud

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanis.arc.data.MusicBridge
import com.yanis.arc.data.MusicNow
import com.yanis.arc.data.SystemSnapshot
import com.yanis.arc.data.YanisNotif
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/* ============================================================================
   v25 — NŒUDS CIRCULAIRES INTERACTIFS DU DASHBOARD CEINTURE.
   La PHOTO reste INTACTE (règle d'or) : chaque cercle de la photo est
   recouvert, au repos, d'un VOILE noir + d'un NOYAU COMPACT pulsant
   (l'élément est "éteint", regroupé vers le centre).
   Au toucher : DÉPLOIEMENT PROGRESSIF (noyau s'allume -> 1er anneau tourne ->
   2e anneau en décalé -> anneaux s'écartent -> graduations -> indicateurs ->
   mouvement interne -> données -> état ouvert = la PHOTO exacte).
   Au toucher suivant : fermeture EN SENS INVERSE, retour exact à l'état veille.
   Chaque anneau tourne INDÉPENDAMMENT (vitesses et sens différents).
   ============================================================================ */

private val RED = Color(0xFFE01A33)
private val CYAN = Color(0xFF35C8F0)
private val INK = Color(0xFFE9EDF0)
private val DIM = Color(0xFF8D949A)
private val PANEL = Color(0xFF17191D)
private val GRAY = Color(0xFF61666C)

/** Conversion coordonnées photo (1024 x 576) -> écran. Partagé avec ShieldFullScreen. */
internal class Dsl(val s: Float, val den: Float) {
    fun du(v: Float): Dp = (v * s / den).dp
    fun fs(v: Float): TextUnit = (v * s / den).sp
    fun at(x: Float, y: Float): Modifier =
        Modifier.offset { IntOffset((x * s).roundToInt(), (y * s).roundToInt()) }
    fun rect(x: Float, y: Float, w: Float, h: Float): Modifier =
        at(x, y).size(du(w), du(h))
}

internal fun mono(c: Color, v: Float, d: Dsl, bold: Boolean = true, align: TextAlign = TextAlign.Start) = TextStyle(
    color = c, fontSize = d.fs(v), fontFamily = FontFamily.Monospace,
    fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
    textAlign = align
)

// fraction de t comprise dans la fenetre a..b, ramenee a 0..1
internal fun frac(t: Float, a: Float, b: Float): Float = ((t - a) / (b - a)).coerceIn(0f, 1f)

// courbee lissee smoothstep pour les deploiements mecaniques
internal fun ease(v: Float): Float = v * v * (3f - 2f * v)

/** Un anneau du nœud : rayon final, vitesse/sens de rotation, style. */
internal class RingSpec(
    val radiusFrac: Float,      // rayon final (x r du nœud)
    val periodS: Float,         // période en secondes ; négatif = sens antihoraire
    val ticks: Int = 0,         // nb de graduations pointillées (0 = arc continu)
    val tickLen: Float = 8f,    // longueur d'une graduation
    val arcSweep: Float = 0f,   // si ticks == 0 : angle balayé par l'arc continu
    val widthF: Float = 1.4f,   // épaisseur du trait
    val color: Color,
    val alphaM: Float = .5f,    // alpha final quand tout est ouvert
    val winA: Float = .35f,     // début du déploiement de CET anneau dans t
    val winB: Float = .62f      // fin du déploiement de CET anneau dans t
)

/**
 * Un cercle interactif complet. Retourne sa progression t (0 = fermé, 1 = ouvert),
 * que l'appelant utilise pour afficher données, cartes et couronnes.
 */
@Composable
internal fun ShieldNode(
    d: Dsl,
    cx: Float, cy: Float, r: Float,
    open: Boolean,
    rings: List<RingSpec>,
    openMs: Int = 1500,
    sweep: Boolean = false,
    onLong: (() -> Unit)? = null, // v43 : maintenir le cercle = choisir l'appli
    onToggle: () -> Unit,
    onOpened: () -> Unit = {},
    onClosed: () -> Unit = {},
    content: (BoxScope.(Float) -> Unit)? = null
): Float {
    val anim = remember { Animatable(0f) }
    LaunchedEffect(open) {
        if (open) {
            onOpened()
            anim.animateTo(1f, tween(openMs, easing = LinearEasing))
        } else if (anim.value > 0f) {
            anim.animateTo(0f, tween(openMs * 55 / 100, easing = LinearEasing))
            onClosed()
        }
    }
    val t = anim.value

    val inf = rememberInfiniteTransition()
    // une rotation INDÉPENDANTE par anneau (période et sens propres)
    val angles = rings.map { rg ->
        val ms = (abs(rg.periodS) * 1000f).roundToInt()
        inf.animateFloat(
            0f, 360f,
            infiniteRepeatable(tween(if (ms < 400) 400 else ms, easing = LinearEasing))
        )
    }
    val pulse = inf.animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Reverse))
    val sweepA = inf.animateFloat(0f, 360f, infiniteRepeatable(tween(6000, easing = LinearEasing)))

    Box(d.rect(cx - r, cy - r, r * 2f, r * 2f)) {
        // zone tactile : le DISQUE seulement (jamais le rectangle)
        Box(Modifier.fillMaxSize().clip(CircleShape)
            .then(
                if (onLong != null) Modifier.pointerInput(Unit) {
                    detectTapGestures(onTap = { onToggle() }, onLongPress = { onLong() })
                } else Modifier.clickable(onClick = onToggle)
            )) {
            Canvas(Modifier.fillMaxSize()) {
                val c = Offset(size.width / 2f, size.height / 2f)

                // --- VOILE : assombrit l'element de la photo quand le noeud est
                //     ferme — FANTOMATIQUE : la roue endormie reste visible ---
                val veilA = 1f - t
                if (veilA > .01f) {
                    drawCircle(
                        Brush.radialGradient(
                            0f to Color.Black.copy(alpha = .85f * veilA),
                            .88f to Color.Black.copy(alpha = .85f * veilA),
                            1f to Color.Transparent,
                            center = c, radius = size.width / 2f
                        ),
                        size.width / 2f, c
                    )
                }

                // --- NOYAU COMPACT (veille) : l'élément regroupé vers le centre ---
                val coreA = (1f - ease(frac(t, .30f, .60f))) * (.55f + .45f * pulse.value)
                if (coreA > .01f) {
                    drawCircle(CYAN.copy(alpha = .85f * coreA), 17f * d.s, c,
                        style = Stroke(1.6f * d.s))
                    drawCircle(RED.copy(alpha = .9f * coreA), 5.5f * d.s, c)
                    rotate(pulse.value * 22f, pivot = c) {
                        for (i in 0 until 8) {
                            rotate(i * 45f) {
                                drawLine(
                                    CYAN.copy(alpha = .7f * coreA),
                                    Offset(c.x, c.y - 19f * d.s), Offset(c.x, c.y - 25f * d.s), 1.4f * d.s
                                )
                            }
                        }
                    }
                }

                // --- ANNEAUX DÉPLOYÉS : écartement progressif + rotations indépendantes ---
                rings.forEachIndexed { i, rg ->
                    val deploy = ease(frac(t, rg.winA, rg.winB))
                    if (deploy <= .01f) return@forEachIndexed
                    val rIn = r * .18f
                    val rr = (rIn + (rg.radiusFrac * r - rIn) * deploy) * d.s
                    val dir = if (rg.periodS < 0f) -1f else 1f
                    val ang = angles[i].value * t * dir + (1f - deploy) * 70f
                    val col = rg.color.copy(alpha = rg.alphaM * deploy * (.55f + .45f * t))
                    rotate(ang, pivot = c) {
                        if (rg.ticks > 0) {
                            val step = 360f / rg.ticks
                            for (k in 0 until rg.ticks) {
                                rotate(k * step) {
                                    drawLine(col, Offset(c.x, c.y - rr),
                                        Offset(c.x, c.y - rr + rg.tickLen * d.s), rg.widthF * d.s)
                                }
                            }
                        } else {
                            drawArc(col, -90f, rg.arcSweep, false,
                                topLeft = Offset(c.x - rr, c.y - rr), size = Size(rr * 2f, rr * 2f),
                                style = Stroke(rg.widthF * d.s))
                        }
                    }
                }

                // --- BALAYAGE INTERNE (démarre quand le nœud est presque ouvert) ---
                if (sweep) {
                    val swA = frac(t, .65f, .9f)
                    if (swA > 0f) {
                        val sr = r * .72f * d.s
                        rotate(sweepA.value * t, pivot = c) {
                            drawArc(CYAN.copy(alpha = .07f * swA), 0f, 42f, true,
                                topLeft = Offset(c.x - sr, c.y - sr), size = Size(sr * 2f, sr * 2f))
                            drawLine(CYAN.copy(alpha = .3f * swA), c, Offset(c.x + sr, c.y), 1.5f * d.s)
                        }
                    }
                }
            }
        }
        // contenu ouvert (couronne d'applis...), posé SANS clip pour pouvoir déborder
        if (t > .86f) content?.invoke(this, t)
    }
    return t
}

/* ========================== CARTE ÉTAT SYSTÈME ============================ */

@Composable
internal fun SystemPlate(d: Dsl, sys: SystemSnapshot, notifs: List<YanisNotif>, onClose: () -> Unit) {
    val ramPct = (sys.ramFrac * 100).roundToInt()
    Box(
        d.rect(678f, 296f, 254f, 252f)
            .background(PANEL.copy(alpha = .92f))
            .border(d.du(1f), GRAY.copy(alpha = .65f))
            .clickable(onClick = {})   // consomme le tap : ne referme pas le nœud
            .padding(d.du(9f))
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(d.du(4f))) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicText("ÉTAT SYSTÈME", style = mono(CYAN, 8f, d))
                Box(
                    Modifier.border(d.du(1f), RED.copy(alpha = .8f))
                        .clickable(onClick = onClose)
                        .padding(horizontal = d.du(6f), vertical = d.du(1f))
                ) {
                    BasicText("FERMER", style = mono(RED, 6f, d, bold = false))
                }
            }
            BasicText("BATTERIE   ${sys.batteryPct} %${if (sys.charging) "  ·  EN CHARGE" else ""}",
                style = mono(INK, 7f, d, bold = false), maxLines = 1)
            PlateBar(d, sys.batteryPct / 100f, RED)
            BasicText("MÉMOIRE    $ramPct %", style = mono(INK, 7f, d, bold = false), maxLines = 1)
            PlateBar(d, sys.ramFrac, CYAN)
            BasicText("STOCKAGE   ${sys.storageUsedGb.roundToInt()} / ${sys.storageTotalGb.roundToInt()} Go",
                style = mono(INK, 7f, d, bold = false), maxLines = 1)
            PlateBar(d, sys.storageFrac, GRAY)
            BasicText("RÉSEAU     ${sys.network}   ${"▮".repeat(sys.signalBars.coerceAtLeast(1))}",
                style = mono(INK, 7f, d, bold = false), maxLines = 1)
            BasicText("TEMPÉRATURE ${sys.tempC} °C",
                style = mono(INK, 7f, d, bold = false), maxLines = 1)
            Spacer(Modifier.height(d.du(5f)))
            BasicText("COMMUNICATIONS (${notifs.size})", style = mono(RED, 8f, d))
            if (notifs.isEmpty()) {
                BasicText("Aucune communication active.", style = mono(DIM, 6f, d, bold = false), maxLines = 1)
            } else {
                notifs.take(3).forEach { n ->
                    BasicText("${n.appLabel} · ${n.title.take(26)}",
                        style = mono(INK, 6f, d, bold = false), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun PlateBar(d: Dsl, v: Float, c: Color) {
    Box(
        Modifier.width(d.du(120f)).height(d.du(3f))
            .background(GRAY.copy(alpha = .35f))
    ) {
        Box(
            Modifier.width(d.du(120f * v.coerceIn(0f, 1f))).height(d.du(3f))
                .background(c.copy(alpha = .85f))
        )
    }
}

/* ========================== CARTE MUSIQUE (HUD) =========================== */

@Composable
internal fun MusicPlate(d: Dsl, music: MusicNow, bridge: MusicBridge, onSay: (String) -> Unit) {
    Box(
        d.rect(352f, 246f, 250f, 118f)
            .background(PANEL.copy(alpha = .92f))
            .border(d.du(1f), CYAN.copy(alpha = .7f))
            .clickable(onClick = {})
            .padding(d.du(9f))
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(d.du(4f))) {
            BasicText(if (music.active) music.title.take(30) else "AUCUNE SOURCE",
                style = mono(INK, 9f, d), maxLines = 1)
            BasicText(if (music.active) music.artist.take(30) else "Lancez une musique sur le téléphone",
                style = mono(DIM, 7f, d, bold = false), maxLines = 1)
            // progression réelle
            Box(
                Modifier.width(d.du(230f)).height(d.du(3f))
                    .background(GRAY.copy(alpha = .35f))
            ) {
                Box(
                    Modifier.width(d.du(230f * music.progress)).height(d.du(3f))
                        .background(CYAN.copy(alpha = .9f))
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(d.du(6f)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (music.active) {
                    BasicText("${music.fmt(music.positionMs)} / ${music.fmt(music.durationMs)}",
                        style = mono(CYAN, 6f, d, bold = false), maxLines = 1)
                }
                Spacer(Modifier.weight(1f))
                TransportBtn(d, kind = 0, enabled = music.active, playing = music.playing) {
                    bridge.prev(); onSay("Piste précédente.")
                }
                TransportBtn(d, kind = 1, enabled = music.active, playing = music.playing) {
                    onSay(if (music.playing) "Pause." else "Lecture.")
                    bridge.playPause()
                }
                TransportBtn(d, kind = 2, enabled = music.active, playing = music.playing) {
                    bridge.next(); onSay("Piste suivante.")
                }
            }
        }
    }
}

/** Bouton transport HUD dessiné à la main (triangles / barres cyan, pas d'emoji). */
@Composable
private fun TransportBtn(d: Dsl, kind: Int, enabled: Boolean, playing: Boolean, onClick: () -> Unit) {
    val col = if (enabled) CYAN else GRAY
    Box(
        Modifier.size(d.du(30f))
            .border(d.du(1f), col.copy(alpha = .75f), RoundedCornerShape(2.dp))
            .background(PANEL.copy(alpha = .8f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(d.du(14f))) {
            val w = 1.6f * d.s
            when (kind) {
                0 -> { // précédent : barre + triangle gauche
                    drawLine(col, Offset(size.width - w, 0f), Offset(size.width - w, size.height), w)
                    val p = Path().apply {
                        moveTo(size.width, 0f); lineTo(0f, size.height / 2f)
                        lineTo(size.width, size.height); close()
                    }
                    drawPath(p, col)
                }
                1 -> { // lecture / pause
                    if (playing) {
                        drawLine(col, Offset(size.width * .3f, 0f), Offset(size.width * .3f, size.height), w)
                        drawLine(col, Offset(size.width * .7f, 0f), Offset(size.width * .7f, size.height), w)
                    } else {
                        val p = Path().apply {
                            moveTo(0f, 0f); lineTo(size.width, size.height / 2f)
                            lineTo(0f, size.height); close()
                        }
                        drawPath(p, col)
                    }
                }
                else -> { // suivant : triangle droit + barre
                    drawLine(col, Offset(w, 0f), Offset(w, size.height), w)
                    val p = Path().apply {
                        moveTo(0f, 0f); lineTo(size.width, size.height / 2f)
                        lineTo(0f, size.height); close()
                    }
                    drawPath(p, col)
                }
            }
        }
    }
}

/* ===================== COURONNE HUD (puces octogonales) =================== */

/** Puce HUD générique : cadre translucide + glyphe EDITH + label minuscule. */
@Composable
internal fun HudNodeChip(
    d: Dsl, x: Float, y: Float, w: Float, h: Float,
    glyph: EdithGlyph, label: String,
    accent: Color = CYAN,
    onLong: (() -> Unit)? = null, // v41 : AVANT onClick (leçon v40 — lambdas finales)
    onClick: () -> Unit
) {
    Column(
        d.rect(x - w / 2f, y - h / 2f, w, h)
            .background(PANEL.copy(alpha = .92f))
            .border(d.du(1f), accent.copy(alpha = .85f))
            .then(
                if (onLong != null) Modifier.pointerInput(Unit) {
                    detectTapGestures(onTap = { onClick() }, onLongPress = { onLong() })
                } else Modifier.clickable(onClick = onClick)
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        EdithIcon(glyph = glyph, modifier = Modifier.size(d.du(h * .42f)), accent = accent)
        Spacer(Modifier.height(d.du(2f)))
        BasicText(label, style = mono(INK, 6.5f, d, bold = false), maxLines = 1)
    }
}

/** Disque d'assombrissement derrière une couronne (lisibilité par-dessus la photo). */
@Composable
internal fun HudDiscBack(d: Dsl, cx: Float, cy: Float, r: Float) {
    Canvas(d.rect(cx - r, cy - r, r * 2f, r * 2f)) {
        drawCircle(Color.Black.copy(alpha = .55f), size.width / 2f,
            Offset(size.width / 2f, size.height / 2f))
    }
}

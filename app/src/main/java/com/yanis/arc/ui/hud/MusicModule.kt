package com.yanis.arc.ui.hud

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.yanis.arc.data.MusicBridge
import com.yanis.arc.data.MusicNow
import com.yanis.arc.ui.theme.LocalYanis
import com.yanis.arc.ui.theme.YanisType
import kotlin.math.abs
import kotlin.math.sin

/* ============================================================
   MODULE MUSIQUE — visualisation haut de gamme (pas d'égaliseur gamer)
   arcs concentriques doux + pochette réelle + transport
   ============================================================ */
@Composable
fun MusicModule(
    m: MusicNow,
    bridge: MusicBridge,
    modifier: Modifier = Modifier,
    onSay: (String) -> Unit = {}
) {
    val y = LocalYanis.current
    HudPanel("AUDIO", modifier, tag = if (m.playing) "LECTURE" else "PAUSE") {
        Row(verticalAlignment = Alignment.CenterVertically) {

            // pochette + anneau de progression
            Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                if (m.art != null) {
                    Image(
                        bitmap = m.art, contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(40.dp).clip(ChamferShape(6.dp))
                    )
                } else {
                    Box(
                        Modifier.size(40.dp).clip(ChamferShape(6.dp))
                            .background(Brush.linearGradient(listOf(y.bg2, y.bg0)))
                            .border(1.dp, y.accent.copy(.2f), ChamferShape(6.dp))
                    )
                }
                Canvas(Modifier.fillMaxSize()) {
                    val r = size.minDimension / 2f - 2f
                    drawArc(
                        y.accent.copy(.15f), -90f, 360f, false,
                        topLeft = Offset(center.x - r, center.y - r),
                        size = androidx.compose.ui.geometry.Size(r * 2, r * 2),
                        style = Stroke(u(2f))
                    )
                    drawArc(
                        y.core, -90f, 360f * m.progress, false,
                        topLeft = Offset(center.x - r, center.y - r),
                        size = androidx.compose.ui.geometry.Size(r * 2, r * 2),
                        style = Stroke(u(2f), cap = StrokeCap.Round)
                    )
                }
            }

            Spacer(Modifier.width(9.dp))

            Column(Modifier.weight(1f)) {
                BasicText(
                    m.title.uppercase().take(28),
                    style = YanisType.labelSm.copy(color = y.ink), maxLines = 1
                )
                BasicText(m.artist.uppercase().take(28), style = YanisType.labelSm.copy(color = y.inkDim), maxLines = 1)
                Spacer(Modifier.height(4.dp))
                SoftSpectrum(m.playing, Modifier.fillMaxWidth().height(16.dp))
                Spacer(Modifier.height(3.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    BasicText(m.fmt(m.positionMs), style = YanisType.labelSm.copy(color = y.inkFaint))
                    BasicText(m.fmt(m.durationMs), style = YanisType.labelSm.copy(color = y.inkFaint))
                }
            }

            Spacer(Modifier.width(6.dp))

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                TransportBtn("‹‹") { bridge.prev(); onSay("Piste précédente.") }
                TransportBtn(if (m.playing) "❙❙" else "▶") {
                    bridge.playPause(); onSay(if (m.playing) "Lecture en pause." else "Lecture.")
                }
                TransportBtn("››") { bridge.next(); onSay("Piste suivante.") }
            }
        }
    }
}

@Composable
private fun TransportBtn(glyph: String, onClick: () -> Unit) {
    val y = LocalYanis.current
    Box(
        Modifier.size(22.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(Brush.radialGradient(listOf(y.bg2, y.bg0)))
            .border(1.dp, y.accent.copy(.3f), androidx.compose.foundation.shape.CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { BasicText(glyph, style = YanisType.labelSm.copy(color = y.ink)) }
}

/** Spectre doux : arcs sinusoïdaux, pas de barres agressives. */
@Composable
private fun SoftSpectrum(playing: Boolean, modifier: Modifier = Modifier) {
    val y = LocalYanis.current
    val t = rememberInfiniteTransition(label = "spec")
    val p by t.animateFloat(0f, (2 * Math.PI).toFloat(),
        infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "sp")
    val amp by animateFloatAsState(if (playing) 1f else 0.12f, tween(600), label = "amp")

    Canvas(modifier) {
        val n = 34
        val w = size.width / n
        for (i in 0 until n) {
            val v = abs(sin(p + i * 0.34f)) * abs(sin(p * 0.4f + i * 0.11f))
            val h = (size.height * (0.14f + 0.86f * v) * amp).coerceAtLeast(1.5f)
            val x = i * w + w / 2
            drawLine(
                Brush.verticalGradient(
                    listOf(y.core, y.core.copy(alpha = .25f)),
                    startY = size.height - h, endY = size.height
                ),
                Offset(x, size.height - h), Offset(x, size.height),
                strokeWidth = w * 0.42f, cap = StrokeCap.Round
            )
        }
    }
}

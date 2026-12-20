package com.yanis.arc.ui.hud

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.yanis.arc.ui.theme.LocalYanis
import com.yanis.arc.ui.theme.YanisMotion
import com.yanis.arc.ui.theme.YanisType
import kotlin.math.cos
import kotlin.math.sin

/* ============================================================
   COMPOSANT 3 — HudPanel
   Le `clip-path: polygon(9px 0, ...)` du CSS -> Shape par Path.
   ============================================================ */

/** Panneau biseauté : coin haut-gauche et coin bas-droit chanfreinés. */
class ChamferShape(private val cut: Dp = 9.dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val c = with(density) { cut.toPx() }
        val p = Path().apply {
            moveTo(c, 0f)
            lineTo(size.width, 0f)
            lineTo(size.width, size.height - c)
            lineTo(size.width - c, size.height)
            lineTo(0f, size.height)
            lineTo(0f, c)
            close()
        }
        return Outline.Generic(p)
    }
}

@Composable
fun HudPanel(
    title: String,
    modifier: Modifier = Modifier,
    tag: String? = null,
    cut: Dp = 9.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val y = LocalYanis.current
    val shape = remember(cut) { ChamferShape(cut) }
    Column(
        modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(y.bg2.copy(alpha = 0.72f), y.bg0.copy(alpha = 0.66f))
                )
            )
            .border(1.dp, y.accent.copy(alpha = 0.20f), shape)
            .padding(horizontal = 10.dp, vertical = 9.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            BasicText(title, style = YanisType.labelSm.copy(color = y.inkDim))
            if (tag != null) BasicText(tag, style = YanisType.labelSm.copy(color = y.accent2))
        }
        Spacer(Modifier.height(7.dp))
        content()
    }
}

/* ============================================================
   COMPOSANT 6 — VLabel : le `writing-mode: vertical-rl` du CSS
   ============================================================ */
@Composable
fun VLabel(text: String, modifier: Modifier = Modifier, style: TextStyle = YanisType.labelSm) {
    val y = LocalYanis.current
    Box(modifier) {
        Layout(content = {
            BasicText(text, Modifier.rotate(-90f), style = style.copy(color = y.inkDim), maxLines = 1)
        }) { measurables, _ ->
            val pl = measurables.first().measure(Constraints())
            layout(pl.height, pl.width) {
                pl.place(x = (pl.height - pl.width) / 2, y = (pl.width - pl.height) / 2)
            }
        }
    }
}

/* ============================================================
   COMPOSANT 5 — SegmentGauge : la `.seg i` skewée du CSS
   ============================================================ */
@Composable
fun SegmentGauge(
    value: Float,                 // 0f..1f
    modifier: Modifier = Modifier,
    segments: Int = 14,
    amber: Boolean = false,
    height: Dp = 5.dp
) {
    val y = LocalYanis.current
    val on = (segments * value).toInt().coerceIn(0, segments)
    val lit = if (amber) y.accent2 else y.core
    Canvas(modifier.fillMaxWidth().height(height)) {
        val gap = 2.dp.toPx()
        val w = (size.width - gap * (segments - 1)) / segments
        val skew = size.height * 0.34f     // transform: skewX(-18deg)
        for (i in 0 until segments) {
            val x = i * (w + gap)
            val p = Path().apply {
                moveTo(x + skew, 0f); lineTo(x + w + skew, 0f)
                lineTo(x + w, size.height); lineTo(x, size.height); close()
            }
            if (i < on) {
                drawPath(p, Brush.verticalGradient(listOf(lit, lit.copy(alpha = 0.55f))))
                drawPath(p, lit.copy(alpha = 0.35f), style = Stroke(u(2f)))   // glow
            } else {
                drawPath(p, y.accent.copy(alpha = 0.14f))
            }
        }
    }
}

/* ============================================================
   COMPOSANT 4 — SuitDial : l'actuateur circulaire (.dbtn)
   buisée métallique conique + anneau de charge + flash au toucher
   ============================================================ */
@Composable
fun SuitDial(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    charge: Float = 0.72f,
    size: Dp = 46.dp,
    icon: (DrawScope.(Color) -> Unit)? = null,
    onClick: () -> Unit
) {
    val y = LocalYanis.current
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.93f else 1f, spring(), label = "press")
    val flash by animateFloatAsState(if (pressed) 1f else 0f, tween(180), label = "flash")
    val ringGlow by animateFloatAsState(if (active) 1f else 0.25f, tween(300), label = "ring")

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        Box(
            Modifier
                .size(size)
                .scale(press)
                .clip(CircleShape)
                .clickable(interactionSource = src, indication = null, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val r = this.size.minDimension / 2f
                // buisée conique métallique
                drawCircle(
                    Brush.radialGradient(
                        listOf(y.bg2.copy(alpha = .95f), y.bg0),
                        center = Offset(this.size.width * .35f, this.size.height * .25f),
                        radius = r * 1.6f
                    ), radius = r
                )
                // anneau extérieur
                drawCircle(y.accent.copy(alpha = 0.28f + 0.5f * ringGlow), radius = r - u(1f), style = Stroke(u(1.2f)))
                // arc de charge
                drawArc(
                    color = if (active) y.accent2 else y.accent.copy(alpha = 0.45f),
                    startAngle = -90f, sweepAngle = 360f * charge, useCenter = false,
                    topLeft = Offset(r * 0.16f, r * 0.16f),
                    size = Size(this.size.width - r * 0.32f, this.size.height - r * 0.32f),
                    style = Stroke(u(2.2f), cap = StrokeCap.Round)
                )
                // ticks
                for (i in 0 until 24) {
                    val a = Math.toRadians(i * 15.0)
                    val r1 = r * 0.80f; val r2 = r * 0.88f
                    drawLine(
                        y.accent.copy(alpha = 0.30f),
                        Offset(center.x + r1 * cos(a).toFloat(), center.y + r1 * sin(a).toFloat()),
                        Offset(center.x + r2 * cos(a).toFloat(), center.y + r2 * sin(a).toFloat()),
                        strokeWidth = u(1f)
                    )
                }
                icon?.invoke(this, if (active) y.accent2 else y.ink)
                if (flash > 0f) drawCircle(Color.White.copy(alpha = 0.35f * flash), radius = r)
            }
        }
        Spacer(Modifier.height(3.dp))
        BasicText(label, style = YanisType.labelSm.copy(color = if (active) y.accent2 else y.inkFaint))
    }
}

/* ============================================================
   COMPOSANT 7 — DataTicker : le ticker de données défilant
   ============================================================ */
@Composable
fun DataTicker(items: List<String>, modifier: Modifier = Modifier, durationMs: Int = 22000) {
    val y = LocalYanis.current
    val t = rememberInfiniteTransition(label = "ticker")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(durationMs, easing = LinearEasing)), label = "tk")
    val text = remember(items) { items.joinToString("   ·   ") + "   ·   " }
    Box(
        modifier
            .fillMaxWidth()
            .height(14.dp)
            .clipToBounds()
    ) {
        Layout(content = {
            BasicText(text + text, style = YanisType.labelSm.copy(color = y.inkDim), maxLines = 1)
        }) { m, c ->
            val pl = m.first().measure(Constraints(maxWidth = Int.MAX_VALUE / 2))
            layout(c.maxWidth, pl.height) {
                pl.place(x = -(pl.width / 2f * p).toInt(), y = 0)
            }
        }
    }
}

/* ============================================================
   Scanbeam plein écran (le `.hud::after` du CSS)
   ============================================================ */
fun Modifier.hudScanlines(color: Color, beam: Float): Modifier = drawWithContent {
    drawContent()
    // trame CRT
    var yy = 0f
    while (yy < size.height) {
        drawLine(color.copy(alpha = 0.045f), Offset(0f, yy), Offset(size.width, yy), u(1f))
        yy += 3.dp.toPx()
    }
    // balayage
    val h = 110.dp.toPx()
    val top = -h + (size.height + h) * beam
    drawRect(
        Brush.verticalGradient(
            listOf(Color.Transparent, color.copy(alpha = 0.07f), Color.Transparent),
            startY = top, endY = top + h
        ),
        topLeft = Offset(0f, top), size = Size(size.width, h)
    )
}

package com.yanis.arc.ui.hud

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yanis.arc.ui.theme.LocalYanis
import com.yanis.arc.ui.theme.YanisMotion
import kotlin.math.cos
import kotlin.math.sin

/* ============================================================
   COMPOSANT 1 — ReactorCore
   La photo réelle du réacteur + les couches animées par-dessus :
   halo respirant, scintillement, bobines, anneaux d'instruments.
   ============================================================ */
@Composable
fun ReactorCore(
    modifier: Modifier = Modifier,
    photo: Boolean = true,
    showRings: Boolean = true,
    onClick: (() -> Unit)? = null
) {
    val y = LocalYanis.current
    val breathe by rememberBreathe(YanisMotion.BREATHE)
    val spinCw by rememberSpin(YanisMotion.SPIN_SLOW)
    val spinCcw by rememberSpin(YanisMotion.SPIN_SLOWER, reverse = true)
    val spinFast by rememberSpin(YanisMotion.SPIN_FAST)

    // scintillement irrégulier du plasma
    val flickT = rememberInfiniteTransition(label = "flick")
    val flick by flickT.animateFloat(
        0.30f, 0.62f,
        infiniteRepeatable(
            keyframes {
                durationMillis = 2700
                0.30f at 0; 0.30f at 2370; 0.62f at 2430
                0.22f at 2490; 0.55f at 2560; 0.30f at 2700
            }
        ), label = "flickV"
    )

    val src = remember { MutableInteractionSource() }
    var pressScale by remember { mutableStateOf(1f) }
    val scale by animateFloatAsState(pressScale, spring(dampingRatio = 0.45f), label = "sc")

    Box(
        modifier
            .aspectRatio(1f)
            .scale(scale)
            .then(
                if (onClick != null) Modifier
                    .clip(CircleShape)
                    .clickable(interactionSource = src, indication = null) {
                        pressScale = 0.95f; onClick()
                    }
                else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        LaunchedEffect(pressScale) {
            if (pressScale != 1f) { kotlinx.coroutines.delay(140L); pressScale = 1f }
        }


        // halo respirant + plasma
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f
            drawCircle(
                Brush.radialGradient(
                    listOf(
                        y.core.copy(alpha = 0.55f * breathe),
                        y.core2.copy(alpha = 0.28f * breathe),
                        Color.Transparent
                    ),
                    center = center, radius = r * 0.95f
                ),
                radius = r, blendMode = BlendMode.Screen
            )
            drawCircle(
                Brush.radialGradient(
                    listOf(Color.White.copy(alpha = flick), y.core.copy(alpha = flick * .5f), Color.Transparent)
                ),
                radius = r * 0.24f, blendMode = BlendMode.Screen
            )
            drawCoils(y.core, y.core2, y.accent)
        }

        if (showRings) {
            Canvas(Modifier.fillMaxSize()) {
                rotate(spinCw) { drawTickRing(0.94f, 72, 0.03f, y.accent.copy(alpha = .45f), u(1f))
                                 drawDashRing(0.86f, y.accent2.copy(alpha = .55f), 2f, 34f, 120f) }
                rotate(spinCcw) { drawTickRing(0.78f, 48, 0.022f, y.accent.copy(alpha = .3f), u(.8f))
                                  drawDashRing(0.72f, y.accent.copy(alpha = .5f), 1.2f, 60f, 200f) }
                rotate(spinFast) {
                    val r = size.minDimension / 2f * 0.62f
                    drawArc(
                        y.core, startAngle = -80f, sweepAngle = 46f, useCenter = false,
                        topLeft = Offset(center.x - r, center.y - r),
                        size = androidx.compose.ui.geometry.Size(r * 2, r * 2),
                        style = Stroke(u(1.6f), cap = StrokeCap.Round)
                    )
                    drawArc(
                        y.core, startAngle = 100f, sweepAngle = 46f, useCenter = false,
                        topLeft = Offset(center.x - r, center.y - r),
                        size = androidx.compose.ui.geometry.Size(r * 2, r * 2),
                        style = Stroke(u(1.6f), cap = StrokeCap.Round)
                    )
                }
            }
        }
    }
}

/* --- primitives de dessin réutilisées par le radar --- */

fun DrawScope.drawTickRing(radiusFrac: Float, count: Int, lenFrac: Float, color: Color, w: Float) {
    val R = size.minDimension / 2f * radiusFrac
    val L = size.minDimension / 2f * lenFrac
    for (i in 0 until count) {
        val a = Math.toRadians(i * 360.0 / count)
        val c = cos(a).toFloat(); val s = sin(a).toFloat()
        drawLine(
            color,
            Offset(center.x + R * c, center.y + R * s),
            Offset(center.x + (R + L) * c, center.y + (R + L) * s),
            strokeWidth = w
        )
    }
}

fun DrawScope.drawDashRing(radiusFrac: Float, color: Color, w: Float, on: Float, off: Float) {
    val R = size.minDimension / 2f * radiusFrac
    drawCircle(
        color, radius = R, style = Stroke(
            width = w,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(on, off))
        )
    )
}

/** bobines du réacteur, dessinées quand on n'utilise pas la photo. */
fun DrawScope.drawCoils(core: Color, core2: Color, line: Color) {
    val R = size.minDimension / 2f
    val n = 10
    for (i in 0 until n) {
        val a0 = i * 360f / n + 3f
        drawArc(
            Brush.verticalGradient(listOf(line.copy(alpha = .55f), core2.copy(alpha = .35f))),
            startAngle = a0, sweepAngle = 360f / n - 6f, useCenter = false,
            topLeft = Offset(center.x - R * .62f, center.y - R * .62f),
            size = androidx.compose.ui.geometry.Size(R * 1.24f, R * 1.24f),
            style = Stroke(R * 0.20f)
        )
    }
    // triangle central
    val t = Path().apply {
        val rr = R * 0.26f
        moveTo(center.x, center.y - rr)
        lineTo(center.x + rr * 0.87f, center.y + rr * 0.5f)
        lineTo(center.x - rr * 0.87f, center.y + rr * 0.5f)
        close()
    }
    drawPath(t, core.copy(alpha = .9f), style = Stroke(u(2f)))
    drawCircle(core, radius = R * 0.16f)
}

package com.yanis.arc.ui.hud

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import com.yanis.arc.ui.theme.LocalYanis
import com.yanis.arc.ui.theme.YanisMotion
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

data class Blip(val angleDeg: Float, val radiusFrac: Float, val delay: Float)

/* ============================================================
   COMPOSANT 2 — RadarCluster
   Le gros cluster central du dashboard S.H.I.E.L.D. :
   anneaux à ticks blancs, couronne de barres rouges,
   arc orange, aiguilles, balayage + blips.
   ============================================================ */
@Composable
fun RadarCluster(
    modifier: Modifier = Modifier,
    blips: List<Blip> = defaultBlips,
    sweep: Boolean = true
) {
    val y = LocalYanis.current
    val spinCw by rememberSpin(YanisMotion.SPIN_SLOW)
    val spinCcw by rememberSpin(YanisMotion.SPIN_SLOWER, reverse = true)
    val spinFast by rememberSpin(YanisMotion.SPIN_FAST)

    val sweepT = rememberInfiniteTransition(label = "sweep")
    val sweepA by sweepT.animateFloat(
        0f, 360f,
        infiniteRepeatable(tween(YanisMotion.RADAR_SWEEP, easing = LinearEasing)), label = "sw"
    )

    // hauteurs figées de la couronne de barres rouges
    val barH = remember { List(42) { 0.012f + Random(it).nextFloat() * 0.042f } }

    Canvas(modifier.aspectRatio(1f)) {
        val R = size.minDimension / 2f

        // --- anneau extérieur pointillé + ticks (spin lent) ---
        rotate(spinCcw) {
            drawCircle(
                y.accent.copy(alpha = .28f), radius = R * .96f,
                style = Stroke(u(0.8f), pathEffect = PathEffect.dashPathEffect(floatArrayOf(u(1.5f), u(9f))))
            )
            drawTickRing(0.86f, 72, 0.03f, y.accent.copy(alpha = .55f), u(1f))
            drawDashRing(0.82f, y.accent.copy(alpha = .40f), u(1.2f), 70f, 240f)
        }

        // --- couronne de barres rouges (comme la photo S.H.I.E.L.D.) ---
        rotate(spinCw) {
            for (i in barH.indices) {
                val a = Math.toRadians(i * 360.0 / barH.size)
                val c = cos(a).toFloat(); val s = sin(a).toFloat()
                val r1 = R * 0.66f; val r2 = r1 + R * barH[i]
                drawLine(
                    y.alert, Offset(center.x + r1 * c, center.y + r1 * s),
                    Offset(center.x + r2 * c, center.y + r2 * s), strokeWidth = u(2.2f)
                )
            }
            drawCircle(y.accent.copy(alpha = .35f), radius = R * .63f, style = Stroke(u(0.8f)))
        }

        // --- arc orange d'énergie ---
        rotate(spinCcw) {
            drawArc(
                y.accent2.copy(alpha = .78f), startAngle = 0f, sweepAngle = 96f, useCenter = false,
                topLeft = Offset(center.x - R * .54f, center.y - R * .54f),
                size = Size(R * 1.08f, R * 1.08f), style = Stroke(u(3.2f), cap = StrokeCap.Round)
            )
            drawDashRing(0.48f, y.accent.copy(alpha = .30f), u(0.8f), 2f, 6f)
        }

        // --- aiguilles rapides ---
        rotate(spinFast) {
            val r = R * .36f
            listOf(-90f, 90f).forEach { st ->
                drawArc(
                    Brush.sweepGradient(listOf(y.alert, y.alert.copy(alpha = .1f))),
                    startAngle = st, sweepAngle = 42f, useCenter = false,
                    topLeft = Offset(center.x - r, center.y - r),
                    size = Size(r * 2, r * 2), style = Stroke(u(2.4f), cap = StrokeCap.Round)
                )
            }
        }

        // --- grille interne ---
        drawCircle(y.accent.copy(alpha = .18f), radius = R * .30f, style = Stroke(u(0.8f)))
        drawLine(y.accent.copy(alpha = .14f), Offset(center.x - R * .92f, center.y), Offset(center.x + R * .92f, center.y))
        drawLine(y.accent.copy(alpha = .14f), Offset(center.x, center.y - R * .92f), Offset(center.x, center.y + R * .92f))

        // --- balayage ---
        if (sweep) {
            rotate(sweepA) {
                drawArc(
                    Brush.sweepGradient(
                        colorStops = arrayOf(
                            0f to y.core.copy(alpha = .45f),
                            0.16f to Color.Transparent,
                            1f to Color.Transparent
                        ),
                        center = center
                    ),
                    startAngle = 0f, sweepAngle = 60f, useCenter = true,
                    topLeft = Offset(center.x - R * .92f, center.y - R * .92f),
                    size = Size(R * 1.84f, R * 1.84f)
                )
            }
        }

        // --- blips : visibles juste après le passage du balayage ---
        blips.forEach { b ->
            val delta = ((sweepA - b.angleDeg) % 360f + 360f) % 360f
            val alpha = (1f - delta / 90f).coerceIn(0f, 1f)
            if (alpha > 0f) {
                val a = Math.toRadians(b.angleDeg.toDouble())
                val rr = R * b.radiusFrac
                val p = Offset(center.x + rr * cos(a).toFloat(), center.y + rr * sin(a).toFloat())
                drawCircle(y.accent2.copy(alpha = alpha), radius = u(3.2f), center = p)
                drawCircle(y.accent2.copy(alpha = alpha * .3f), radius = u(8f), center = p)
            }
        }

        // repères cardinaux rouges
        listOf(0f, 90f, 180f, 270f).forEach {
            rotate(it) {
                drawLine(y.alert, Offset(center.x, center.y - R), Offset(center.x, center.y - R * .92f), u(1.6f))
            }
        }
    }
}

val defaultBlips = listOf(
    Blip(38f, .52f, 0f), Blip(122f, .34f, .3f),
    Blip(214f, .68f, .55f), Blip(297f, .44f, .8f)
)

/* ---- la roue des jours (colonne droite du dashboard S.H.I.E.L.D.) ---- */
@Composable
fun DayWheel(todayIndex: Int, modifier: Modifier = Modifier) {
    val y = LocalYanis.current
    val spinCw by rememberSpin(YanisMotion.SPIN_SLOW)
    val spinCcw by rememberSpin(YanisMotion.SPIN_SLOWER, reverse = true)
    Canvas(modifier.aspectRatio(1f)) {
        val R = size.minDimension / 2f
        rotate(spinCw) {
            drawArc(
                y.holo.copy(alpha = .85f), -120f, 220f, false,
                topLeft = Offset(center.x - R * .80f, center.y - R * .80f),
                size = Size(R * 1.6f, R * 1.6f), style = Stroke(u(4.5f), cap = StrokeCap.Round)
            )
            drawDashRing(0.70f, y.holo.copy(alpha = .35f), u(1f), 2f, 6f)
        }
        rotate(spinCcw) {
            drawArc(
                y.accent2.copy(alpha = .8f), 40f, 110f, false,
                topLeft = Offset(center.x - R * .58f, center.y - R * .58f),
                size = Size(R * 1.16f, R * 1.16f), style = Stroke(u(3f), cap = StrokeCap.Round)
            )
            drawTickRing(0.46f, 48, 0.05f, y.holo.copy(alpha = .5f), u(1f))
        }
        drawCircle(y.holo.copy(alpha = .5f), radius = R * .34f, style = Stroke(u(1.2f)))
        drawCircle(y.holo.copy(alpha = .35f), radius = R * .09f)
        drawCircle(y.core, radius = R * .09f, style = Stroke(u(1.2f)))
    }
}

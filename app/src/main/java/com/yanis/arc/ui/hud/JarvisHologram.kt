package com.yanis.arc.ui.hud

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import com.yanis.arc.ui.theme.LocalYanis

/** Mode d'affichage de l'hologramme pendant une conversation vocale. */
enum class JarvisMode(val label: String) {
    CONNECTING("CONNEXION"), LISTENING("ÉCOUTE"), SPEAKING("RÉPONSE")
}

/** Points de départ d'une sphère répartie régulièrement (spirale de Fibonacci), calculés une seule fois. */
private fun fibonacciSphere(count: Int): FloatArray {
    val out = FloatArray(count * 3)
    val golden = PI * (3.0 - sqrt(5.0))
    for (i in 0 until count) {
        val y = 1.0 - (i / (count - 1.0)) * 2.0
        val r = sqrt(1.0 - y * y)
        val theta = golden * i
        out[i * 3] = (cos(theta) * r).toFloat()
        out[i * 3 + 1] = y.toFloat()
        out[i * 3 + 2] = (sin(theta) * r).toFloat()
    }
    return out
}

/**
 * Hologramme 3D de conversation : fond noir, globe de points, anneaux et barres de voix.
 * [level] (0..1) est le niveau sonore réel du micro ou de la voix de YANIS.
 * Tout est dessiné en projection perspective ; aucune vidéo ni image n'est utilisée.
 */
@Composable
fun JarvisHologram(mode: JarvisMode, level: Float, modifier: Modifier = Modifier) {
    val y = LocalYanis.current
    val points = remember { fibonacciSphere(520) }
    val spin = rememberInfiniteTransition(label = "jarvis")
    val yaw by spin.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(26000, easing = LinearEasing)), label = "yaw")
    val ringTurn by spin.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(14000, easing = LinearEasing)), label = "ring")
    val breathe by spin.animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Reverse), label = "breath")
    val smooth by animateFloatAsState(level.coerceIn(0f, 1f), tween(90), label = "level")
    val tint = when (mode) {
        JarvisMode.CONNECTING -> y.holo.copy(alpha = 0.6f)
        JarvisMode.LISTENING -> y.holo
        JarvisMode.SPEAKING -> y.accent
    }

    Box(
        modifier
            .background(Color.Black)
            // Le fond noir couvre l'écran : les éléments cachés dessous ne reçoivent pas les touches.
            .pointerInput(Unit) { },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h * 0.46f
            val base = min(w, h) * 0.24f
            val pulse = if (mode == JarvisMode.CONNECTING) 0.04f * breathe else smooth * 0.22f + 0.03f * breathe
            val radius = base * (1f + pulse)
            val camera = 3.2f // distance de la caméra, en rayons

            // Halo derrière le globe.
            drawCircle(
                Brush.radialGradient(
                    listOf(tint.copy(alpha = 0.22f + 0.30f * smooth), Color.Transparent),
                    center = Offset(cx, cy), radius = radius * 2.4f
                ),
                radius = radius * 2.4f, center = Offset(cx, cy), blendMode = BlendMode.Screen
            )

            val tilt = 0.38f

            // Projection d'un point (x, y, z) en rayons : renvoie x, y écran et la profondeur 0..1 (1 = devant).
            fun project(px: Float, py: Float, pz: Float, rot: Float, rotTilt: Float, scale: Float, out: FloatArray) {
                val cr = cos(rot); val sr = sin(rot)
                val x1 = px * cr + pz * sr
                val z1 = -px * sr + pz * cr
                val ct = cos(rotTilt); val st = sin(rotTilt)
                val y2 = py * ct - z1 * st
                val z2 = py * st + z1 * ct
                val f = camera / (camera - z2 * scale)
                out[0] = cx + x1 * scale * radius * f
                out[1] = cy + y2 * scale * radius * f
                out[2] = ((z2 + 1f) / 2f).coerceIn(0f, 1f)
            }
            val tmp = FloatArray(3)

            // Globe : trois tranches de profondeur pour donner du relief.
            val back = ArrayList<Offset>(); val mid = ArrayList<Offset>(); val front = ArrayList<Offset>()
            for (i in 0 until points.size / 3) {
                project(points[i * 3], points[i * 3 + 1], points[i * 3 + 2], yaw, tilt, 1f, tmp)
                val o = Offset(tmp[0], tmp[1])
                when {
                    tmp[2] < 0.34f -> back.add(o)
                    tmp[2] < 0.67f -> mid.add(o)
                    else -> front.add(o)
                }
            }
            val dot = radius * 0.012f + 1.2f
            drawPoints(back, PointMode.Points, tint.copy(alpha = 0.22f), dot, StrokeCap.Round)
            drawPoints(mid, PointMode.Points, tint.copy(alpha = 0.55f), dot * 1.3f, StrokeCap.Round)
            drawPoints(front, PointMode.Points, tint.copy(alpha = 0.95f), dot * 1.7f, StrokeCap.Round)

            // Méridiens et parallèles très discrets : donnent la forme de globe.
            val grid = Path()
            for (k in 1..4) {
                val lat = -PI.toFloat() / 2f + k * PI.toFloat() / 5f
                var first = true
                for (s in 0..48) {
                    val a = s / 48f * 2f * PI.toFloat()
                    project(cos(lat) * cos(a), sin(lat), cos(lat) * sin(a), yaw, tilt, 1f, tmp)
                    if (first) { grid.moveTo(tmp[0], tmp[1]); first = false } else grid.lineTo(tmp[0], tmp[1])
                }
            }
            drawPath(grid, tint.copy(alpha = 0.10f), style = Stroke(1f))

            // Anneaux 3D qui tournent à des vitesses et des inclinaisons différentes.
            drawRing(::project, tmp, tint, 1.38f, ringTurn, 0.95f, 0.55f, radius, 3f, 0.55f)
            drawRing(::project, tmp, tint, 1.62f, -ringTurn * 0.7f, 0.20f, 0.45f, radius, 2f, 0.40f)
            drawRing(::project, tmp, y.accent2, 1.86f, ringTurn * 0.45f, 1.35f, 0.30f + 0.4f * smooth, radius, 1.5f, 0.35f)

            // Barres de voix autour du globe : elles s'allongent avec le niveau sonore réel.
            val bars = 72
            val tNow = yaw * 4f
            for (i in 0 until bars) {
                val a = i.toFloat() / bars * 2f * PI.toFloat()
                val wobble = 0.5f + 0.5f * sin(a * 5f + tNow * 3f) * cos(a * 3f - tNow)
                val len = radius * (0.04f + 0.55f * smooth * (0.35f + 0.65f * abs(wobble)))
                val r0 = radius * 2.02f
                drawLine(
                    tint.copy(alpha = 0.35f + 0.55f * smooth),
                    Offset(cx + cos(a) * r0, cy + sin(a) * r0 * 0.92f),
                    Offset(cx + cos(a) * (r0 + len), cy + sin(a) * (r0 + len) * 0.92f),
                    strokeWidth = 2.2f, cap = StrokeCap.Round
                )
            }
        }
        BasicText(
            "YANIS · ${mode.label}",
            Modifier.align(Alignment.BottomCenter).padding(bottom = 150.dp),
            style = TextStyle(color = tint, fontSize = 12.sp, letterSpacing = 4.sp)
        )
    }
}

private fun DrawScope.drawRing(
    project: (Float, Float, Float, Float, Float, Float, FloatArray) -> Unit,
    tmp: FloatArray, color: Color, scale: Float, rot: Float, tilt: Float, alpha: Float,
    radius: Float, width: Float, arcShare: Float
) {
    // Anneau en arcs : une portion pleine et des coupures, pour un rendu « instrument ».
    val steps = 120
    val path = Path()
    var drawing = false
    for (s in 0..steps) {
        val a = s.toFloat() / steps * 2f * PI.toFloat()
        val gap = ((s / 10) % 3 == 2 && arcShare < 0.5f)
        project(cos(a), 0f, sin(a), rot, tilt, scale, tmp)
        if (gap) { drawing = false; continue }
        if (!drawing) { path.moveTo(tmp[0], tmp[1]); drawing = true } else path.lineTo(tmp[0], tmp[1])
    }
    drawPath(path, color.copy(alpha = alpha.coerceIn(0f, 1f)), style = Stroke(width, cap = StrokeCap.Round))
}

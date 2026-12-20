package com.yanis.arc.ui.hud

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanis.arc.data.WeatherKind
import com.yanis.arc.data.WeatherNow
import com.yanis.arc.ui.theme.LocalYanis
import com.yanis.arc.ui.theme.YanisType
import kotlin.math.sin
import kotlin.random.Random

/* ============================================================
   MODULE MÉTÉO dynamique
   pluie = particules fines · soleil = halo · orage = impulsions
   ============================================================ */
@Composable
fun WeatherModule(w: WeatherNow, modifier: Modifier = Modifier, compact: Boolean = false) {
    val y = LocalYanis.current
    HudPanel(w.city, modifier, tag = if (w.loaded) "LIVE" else "…") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                BasicText("${w.tempC}°", style = YanisType.displaySm.copy(color = y.ink))
                BasicText(w.condition, style = YanisType.labelSm.copy(color = y.inkDim))
                Spacer(Modifier.height(3.dp))
                BasicText(
                    "RESSENTI ${w.feelsC}°  ·  HUM ${w.humidity}%  ·  VENT ${w.windKmh} KM/H",
                    style = YanisType.labelSm.copy(color = y.inkFaint)
                )
            }
            WeatherGlyph(w.kind, w.isDay, Modifier.size(if (compact) 44.dp else 54.dp))
        }
        if (w.forecast.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                w.forecast.forEach { d ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        BasicText(d.day, style = YanisType.labelSm.copy(color = y.inkDim))
                        BasicText("${d.max}°/${d.min}°", style = YanisType.labelSm.copy(color = y.ink))
                    }
                }
            }
        }
    }
}

/** Représentation animée de la condition. */
@Composable
fun WeatherGlyph(kind: WeatherKind, isDay: Boolean, modifier: Modifier = Modifier) {
    val y = LocalYanis.current
    val t = rememberInfiniteTransition(label = "wx")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "ph")
    val pulse by rememberBreathe(3200, .6f, 1f)

    val drops = remember {
        List(16) { Triple(Random(it).nextFloat(), Random(it + 90).nextFloat(), 0.5f + Random(it + 7).nextFloat()) }
    }

    Canvas(modifier.aspectRatio(1f)) {
        val R = size.minDimension / 2f
        when (kind) {
            WeatherKind.CLEAR -> {
                val c = if (isDay) y.accent2 else y.holo
                drawCircle(
                    Brush.radialGradient(listOf(c.copy(alpha = .5f * pulse), Color.Transparent), radius = R),
                    radius = R
                )
                drawCircle(c, radius = R * .30f, style = Stroke(u(1.6f)))
                for (i in 0 until 12) {
                    val a = Math.toRadians(i * 30.0 + phase * 30)
                    val r1 = R * .42f; val r2 = R * (.55f + .08f * pulse)
                    drawLine(
                        c.copy(alpha = .7f),
                        Offset(center.x + r1 * kotlin.math.cos(a).toFloat(), center.y + r1 * kotlin.math.sin(a).toFloat()),
                        Offset(center.x + r2 * kotlin.math.cos(a).toFloat(), center.y + r2 * kotlin.math.sin(a).toFloat()),
                        strokeWidth = u(1.4f), cap = StrokeCap.Round
                    )
                }
            }
            WeatherKind.CLOUD -> {
                drawCloud(y.accent.copy(alpha = .55f), R, pulse)
            }
            WeatherKind.RAIN, WeatherKind.SNOW -> {
                drawCloud(y.accent.copy(alpha = .45f), R, 1f)
                drops.forEach { (dx, off, sp) ->
                    val p = ((phase * sp) + off) % 1f
                    val x = center.x + (dx - .5f) * R * 1.5f
                    val yy = center.y + R * (.1f + p * .85f)
                    if (kind == WeatherKind.RAIN)
                        drawLine(y.holo.copy(alpha = (1f - p) * .8f), Offset(x, yy), Offset(x, yy + R * .16f), u(1.1f))
                    else
                        drawCircle(y.ink.copy(alpha = (1f - p) * .8f), radius = u(1.6f), center = Offset(x, yy))
                }
            }
            WeatherKind.STORM -> {
                drawCloud(y.accent.copy(alpha = .5f), R, 1f)
                val flash = if (((phase * 4f) % 1f) > 0.86f) 1f else 0.15f
                val p = androidx.compose.ui.graphics.Path().apply {
                    moveTo(center.x - R * .10f, center.y + R * .05f)
                    lineTo(center.x + R * .06f, center.y + R * .05f)
                    lineTo(center.x - R * .02f, center.y + R * .40f)
                    lineTo(center.x + R * .20f, center.y - R * .02f)
                    lineTo(center.x + R * .04f, center.y - R * .02f)
                    lineTo(center.x + R * .14f, center.y - R * .34f)
                    close()
                }
                drawPath(p, y.accent2.copy(alpha = flash))
            }
        }
    }
}

private fun DrawScope.drawCloud(c: Color, R: Float, k: Float) {
    val cy = center.y - R * .05f
    drawCircle(c, radius = R * .30f * k, center = Offset(center.x - R * .28f, cy + R * .10f))
    drawCircle(c, radius = R * .38f * k, center = Offset(center.x, cy - R * .04f))
    drawCircle(c, radius = R * .27f * k, center = Offset(center.x + R * .30f, cy + R * .12f))
    drawRoundRect(
        c, topLeft = Offset(center.x - R * .55f, cy + R * .10f),
        size = androidx.compose.ui.geometry.Size(R * 1.10f, R * .30f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(R * .15f)
    )
}

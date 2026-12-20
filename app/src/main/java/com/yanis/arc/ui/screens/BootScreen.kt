package com.yanis.arc.ui.screens

import com.yanis.arc.ui.hud.isCoverDisplay
import com.yanis.arc.ui.hud.u
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.yanis.arc.ui.theme.LocalYanis
import com.yanis.arc.ui.theme.YanisType
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/* ============================================================================
   v88 — BOOT HARMONISÉ STYLE RÉACTEUR MARK VI + PARTAGE PETIT ÉCRAN (Image 1).
   Déploiement progressif des anneaux et du cœur triangulaire inversé Mark VI,
   adapté plein format sur l'écran intérieur comme sur le petit écran externe.
   ============================================================================ */

private val CY = Color(0xFF38C6F4)
private val BL = Color(0xFF1668C8)
private val WH = Color(0xFFEAF7FF)

/** lissage progressif a..b (smoothstep) */
private fun sm(a: Float, b: Float, x: Float): Float {
    val k = ((x - a) / (b - a)).coerceIn(0f, 1f)
    return k * k * (3f - 2f * k)
}

@Composable
fun BootScreen(onDone: () -> Unit) {
    val y = LocalYanis.current
    val cover = isCoverDisplay()
    val t = remember { Animatable(0f) }          // timeline du réacteur 0..1
    val fade = remember { Animatable(1f) }
    var lines by remember { mutableStateOf(0) }  // étapes du texte

    LaunchedEffect(Unit) {
        t.animateTo(1f, tween(4200, easing = LinearEasing))
    }
    LaunchedEffect(Unit) {
        delay(2000); lines = 1   // la marque apparaît pendant le déploiement
        delay(520); lines = 2    // journal 1
        delay(520); lines = 3    // journal 2
        delay(560); lines = 4    // SYSTEM ONLINE
        delay(680)
        fade.animateTo(0f, tween(450))
        onDone()
    }

    BoxWithConstraints(
        Modifier.fillMaxSize().background(Color(0xFF030A12)).alpha(fade.value)
            .pointerInput(Unit) { detectTapGestures { onDone() } } // toucher pour passer
    ) {
        val reactorDp = if (cover) {
            minOf(maxWidth * 0.82f, maxHeight * 0.44f)
        } else {
            minOf(maxWidth, maxHeight) * 0.54f
        }

        Canvas(
            Modifier.align(Alignment.Center).size(reactorDp)
        ) {
            drawMark6OrbitalReactor(t = t.value)
        }

        Column(
            Modifier.align(Alignment.Center)
                .offset { IntOffset(0, (reactorDp / 2 + (if (cover) 34.dp else 46.dp)).roundToPx()) },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (lines >= 1) {
                BasicText(y.brand, style = YanisType.label.copy(color = y.inkDim))
            }
            if (lines >= 2) {
                BasicText("MODULES ${y.aiName} .......... OK",
                    style = YanisType.labelSm.copy(color = y.inkFaint))
            }
            if (lines >= 3) {
                BasicText("CAPTEURS & COMMS ............. OK",
                    style = YanisType.labelSm.copy(color = y.inkFaint))
            }
            if (lines >= 4) {
                BasicText("SYSTEM ONLINE — ${y.aiName}", style = YanisType.label.copy(color = y.core))
                BasicText("BUILD v${com.yanis.arc.BuildConfig.VERSION_NAME}",
                    style = YanisType.labelSm.copy(color = y.inkDim))
            }
        }
    }
}

/**
 * Réacteur orbital Mark VI (Image 1) :
 * - En phase BOOT : `t` progresse de 0f à 1f (`continuousDeg = 0f`).
 * - Sur le petit écran (verrouillage / veille) : `t = 1f` et `continuousDeg`
 *   tourne de 0° à 360° en continu sans saut de raccord.
 */
fun DrawScope.drawMark6OrbitalReactor(
    t: Float,
    continuousDeg: Float = 0f,
    coreBoostDeg: Float = 0f,
    wakeFactor: Float = 1f
) {
    val R = size.minDimension / 2f
    val c = Offset(size.width / 2f, size.height / 2f)
    val ignite = sm(0f, 0.16f, t) * (0.48f + 0.52f * wakeFactor)
    val spin = 0.45f + 0.55f * sm(0.35f, 0.70f, t)
    val liveLoop = continuousDeg != 0f || coreBoostDeg != 0f
    val pulse = if (liveLoop) {
        0.5f + 0.5f * sin(Math.toRadians((continuousDeg * 4.0))).toFloat()
    } else {
        0.5f + 0.5f * sin(t * 6.4f * Math.PI.toFloat())
    }
    val wf = (0.45f + 0.55f * wakeFactor).coerceIn(0.35f, 1f)

    // ---------- débris orbitaux ----------
    val dA = sm(0.60f, 0.85f, t) * wf
    if (dA > 0f) {
        val orb = if (liveLoop) continuousDeg else 55f * t * spin
        for (i in 0 until 22) {
            val ang = Math.toRadians(
                (i * (360f / 22f) + (if (i % 2 == 0) 8f else -14f) + orb).toDouble()
            )
            val rr = R * (if (i % 3 == 0) 1.10f else 0.98f)
            val px = c.x + rr * cos(ang).toFloat()
            val py = c.y + rr * sin(ang).toFloat()
            val twk = if (liveLoop) {
                0.5f + 0.5f * sin(Math.toRadians(continuousDeg * 2.0 + i * 37.0)).toFloat()
            } else {
                (t * 5f + i * 0.37f) % 1f
            }
            val alpha = (0.25f + 0.65f * twk) * dA
            val s = if (i % 4 == 0) 7f else 4f
            val col = if (i % 2 == 0) CY.copy(alpha = alpha) else BL.copy(alpha = alpha)
            if (s > 5f) {
                drawRect(col, Offset(px - s / 2f, py - s / 2f), Size(s, s))
            } else {
                drawLine(col, Offset(px - s, py), Offset(px + s, py), 2f)
            }
        }
    }

    // ---------- anneau de graduations fin (60) ----------
    val w1 = sm(0.56f, 0.72f, t) * wf
    if (w1 > 0f) {
        val rr1 = R * 0.92f
        val rot1 = if (liveLoop) continuousDeg else 40f * t * spin
        rotate(rot1, pivot = c) {
            for (k in 0 until 60) {
                rotate(k * 6f, pivot = c) {
                    drawLine(CY.copy(alpha = 0.55f * w1),
                        Offset(c.x, c.y - rr1), Offset(c.x, c.y - rr1 + 6f), 1.6f)
                }
            }
        }
    }

    // ---------- cercle fin plein + 6 carrés lumineux ----------
    val wC = sm(0.50f, 0.66f, t) * wf
    if (wC > 0f) {
        drawCircle(WH.copy(alpha = 0.30f * wC), R * 0.84f, c, style = Stroke(1.2f))
        val rotSq = if (liveLoop) continuousDeg else 20f * t * spin
        for (k in 0 until 6) {
            val ang = Math.toRadians((k * 60f + rotSq).toDouble())
            val px = c.x + (R * 0.84f) * cos(ang).toFloat()
            val py = c.y + (R * 0.84f) * sin(ang).toFloat()
            val b = if (liveLoop) {
                0.35f + 0.65f * (0.5f + 0.5f * sin(Math.toRadians(continuousDeg * 3.0 + k * 60.0)).toFloat())
            } else {
                0.35f + 0.65f * ((t * 5f + k * 0.17f) % 1f)
            }
            val s = 6f
            drawRect(CY.copy(alpha = b * wC), Offset(px - s / 2f, py - s / 2f), Size(s, s))
        }
    }

    // ---------- 3 arcs épais (signature du réacteur) ----------
    val w3 = sm(0.42f, 0.60f, t) * wf
    if (w3 > 0f) {
        val rr3 = R * 0.76f
        val rot3 = if (liveLoop) continuousDeg * 2f + coreBoostDeg * 0.45f else 110f * t * spin
        rotate(rot3, pivot = c) {
            for (k in 0 until 3) {
                rotate(k * 120f, pivot = c) {
                    drawArc(CY.copy(alpha = (0.55f + 0.25f * pulse) * w3),
                        -90f, 70f * sm(0.42f, 0.60f, t), false,
                        topLeft = Offset(c.x - rr3, c.y - rr3), size = Size(rr3 * 2f, rr3 * 2f),
                        style = Stroke(7f))
                }
            }
        }
    }

    // ---------- anneau pointillé (24, sens inverse) ----------
    val w2 = sm(0.36f, 0.52f, t) * wf
    if (w2 > 0f) {
        val rr2 = R * 0.66f
        val rot2 = if (liveLoop) -continuousDeg - coreBoostDeg * 0.35f else -70f * t * spin
        rotate(rot2, pivot = c) {
            for (k in 0 until 24) {
                rotate(k * 15f, pivot = c) {
                    drawLine(BL.copy(alpha = 0.75f * w2),
                        Offset(c.x, c.y - rr2), Offset(c.x, c.y - rr2 + 9f), 2.4f)
                }
            }
        }
    }

    // ---------- graduations internes (40) ----------
    val w4 = sm(0.30f, 0.46f, t) * wf
    if (w4 > 0f) {
        val rr4 = R * 0.56f
        val rot4 = if (liveLoop) continuousDeg * 2f else 90f * t * spin
        rotate(rot4, pivot = c) {
            for (k in 0 until 40) {
                rotate(k * 9f, pivot = c) {
                    drawLine(WH.copy(alpha = 0.45f * w4),
                        Offset(c.x, c.y - rr4), Offset(c.x, c.y - rr4 + 5f), 1.3f)
                }
            }
        }
    }

    // ---------- cercle interne + 2 arcs lumineux ----------
    val w5 = sm(0.20f, 0.40f, t) * wf
    if (w5 > 0f) {
        drawCircle(CY.copy(alpha = 0.4f * w5), R * 0.48f, c, style = Stroke(1.4f))
        val rr5 = R * 0.42f
        val rot5 = if (liveLoop) -continuousDeg * 3f - coreBoostDeg * 0.6f else -150f * t * spin
        rotate(rot5, pivot = c) {
            for (k in 0 until 2) {
                rotate(k * 180f, pivot = c) {
                    drawArc(WH.copy(alpha = 0.6f * w5), -90f, 100f * sm(0.20f, 0.40f, t), false,
                        topLeft = Offset(c.x - rr5, c.y - rr5), size = Size(rr5 * 2f, rr5 * 2f),
                        style = Stroke(4f))
                }
            }
        }
    }

    // ---------- graduations du cœur (24) ----------
    val w6 = sm(0.14f, 0.30f, t) * wf
    if (w6 > 0f) {
        val rr6 = R * 0.36f
        val rot6 = if (liveLoop) continuousDeg * 2f else 120f * t * spin
        rotate(rot6, pivot = c) {
            for (k in 0 until 24) {
                rotate(k * 15f, pivot = c) {
                    drawLine(CY.copy(alpha = 0.6f * w6),
                        Offset(c.x, c.y - rr6), Offset(c.x, c.y - rr6 + 4f), 1.2f)
                }
            }
        }
    }

    // ---------- ondes de choc à l'allumage ----------
    if (!liveLoop && t >= 0.08f && t <= 0.45f) {
        for (i in 0..1) {
            val p = ((t - 0.08f - i * 0.12f) / 0.30f).coerceIn(0f, 1f)
            if (p > 0f && p < 1f) {
                drawCircle(
                    CY.copy(alpha = (1f - p) * 0.7f * ignite),
                    R * (0.15f + p * 0.85f), c,
                    style = Stroke(u(2.5f * (1f - p) + 0.5f))
                )
            }
        }
    }

    // ---------- LE CŒUR TRIANGULAIRE MARK VI incandescent ----------
    if (ignite > 0f) {
        val glowR = R * (0.32f + 0.06f * pulse) * (0.2f + 0.8f * ignite)
        drawCircle(
            Brush.radialGradient(
                listOf(Color(0xFFFFFFFF).copy(alpha = wf), CY.copy(alpha = 0.85f * ignite), Color.Transparent),
                center = c, radius = glowR * 1.6f
            ),
            glowR * 1.6f, c
        )
        val triRot = if (liveLoop) coreBoostDeg else 180f * (1f - sm(0f, 0.16f, t))
        rotate(triRot, pivot = c) {
            val yOff = R * 0.02f
            fun triPath(rad: Float): Path = Path().apply {
                val angles = doubleArrayOf(-Math.PI / 6.0, Math.PI / 2.0, 7.0 * Math.PI / 6.0)
                angles.forEachIndexed { idx, a ->
                    val px = c.x + cos(a).toFloat() * rad
                    val py = c.y + sin(a).toFloat() * rad + yOff
                    if (idx == 0) moveTo(px, py) else lineTo(px, py)
                }
                close()
            }
            val outerTri = R * 0.25f * sm(0f, 0.16f, t).coerceAtLeast(if (liveLoop) 1f else 0f) * (0.94f + 0.08f * pulse)
            drawPath(triPath(outerTri), CY.copy(alpha = 0.90f * ignite), style = Stroke(3.2f))
            drawPath(
                triPath(outerTri * 0.62f),
                Color(0xFFFFFFFF).copy(alpha = (0.80f + 0.20f * pulse) * ignite)
            )
        }
    }
}

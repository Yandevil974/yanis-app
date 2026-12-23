package com.yanis.arc.ui.hud

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.yanis.arc.R
import kotlin.math.max
import kotlin.math.min

/**
 * Conversation vocale : la photo du réacteur Mark VI remplace tout l'écran.
 * Le cœur grossit à l'ouverture, son triangle tourne doucement, et il « bondit » au rythme de la voix
 * (niveau micro quand YANIS écoute, niveau de sa voix quand il parle). Halo bleu à l'écoute, orangé quand YANIS parle.
 * Les écritures de l'anneau autour du cœur et les petits chiffres sur les côtés sont masqués.
 */
@Composable
fun ReactorVoiceHologram(
    speaking: Boolean,
    level: Float,
    onTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val res = androidx.compose.ui.platform.LocalContext.current.resources
    val photo: ImageBitmap = remember { ReactorPhoto.get(res) }
    val grow by animateFloatAsState(1f, tween(1300, easing = FastOutSlowInEasing), label = "reactorGrow")
    val liveLevel by rememberUpdatedState(level.coerceIn(0f, 1f))
    val liveSpeaking by rememberUpdatedState(speaking)
    var smooth by remember { mutableFloatStateOf(0f) }
    var rotDeg by remember { mutableFloatStateOf(0f) }
    var spinTime by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            androidx.compose.runtime.withFrameNanos { now ->
                val dt = if (last == 0L) 0.016f else min(0.05f, (now - last) / 1_000_000_000f)
                last = now
                smooth += (liveLevel - smooth) * 0.38f
                rotDeg = (rotDeg + dt * 20f * grow) % 360f
                spinTime += dt
            }
        }
    }

    Canvas(
        modifier
            .fillMaxSize()
            .background(Color(0xFF02060B))
            .pointerInput(Unit) { detectTapGestures(onTap = { onTap() }) }
    ) {
        val s = min(size.width / PHOTO_W, size.height / PHOTO_H)
        val ox = (size.width - PHOTO_W * s) / 2f
        val oy = (size.height - PHOTO_H * s) / 2f
        fun px(x: Float) = ox + x * s
        fun py(y: Float) = oy + y * s
        val c = Offset(px(CX), py(CY))

        // 1. La photo, entière, sans les écritures de l'anneau.
        drawImage(
            photo,
            srcOffset = IntOffset.Zero, srcSize = IntSize(photo.width, photo.height),
            dstOffset = IntOffset(ox.toInt(), oy.toInt()),
            dstSize = IntSize((PHOTO_W * s).toInt(), (PHOTO_H * s).toInt()),
            filterQuality = FilterQuality.High
        )
        val dark = Color(0xFF020509)
        val band = Path().apply {
            fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
            addOval(Rect(c, BAND_OUT * s)); addOval(Rect(c, BAND_IN * s))
        }
        drawPath(band, dark)
        drawRect(dark, Offset(px(470f), py(525f)), Size(90f * s, 140f * s))
        drawRect(dark, Offset(px(1425f), py(520f)), Size(75f * s, 305f * s))
        val dash1 = PathEffect.dashPathEffect(floatArrayOf(40f * s, 10f * s, 3f * s, 10f * s), -spinTime * 30f * s)
        drawCircle(Color(0x803FB8E0), BAND_MID1 * s, c, style = Stroke(1.5f * s.coerceAtLeast(1f), pathEffect = dash1))
        val dash2 = PathEffect.dashPathEffect(floatArrayOf(2f * s, 7f * s), spinTime * 25f * s)
        drawCircle(Color(0x597FE3FF), BAND_MID2 * s, c, style = Stroke(1.5f * s.coerceAtLeast(1f), pathEffect = dash2))

        // 2. On assombrit l'image pour que le cœur ressorte.
        drawRect(Color(0x80000000), Offset(ox, oy), Size(PHOTO_W * s, PHOTO_H * s))

        // 3. Le cœur : il grossit à l'ouverture et bondit avec la voix.
        val e = grow * grow * (3f - 2f * grow)
        val lvl = smooth.coerceIn(0f, 1f)
        val zoom = 1f + 0.5f * e + lvl * 0.42f
        val rc = CORE_R * s
        val out = rc * zoom
        val hot = if (liveSpeaking) Color(0xFFFF9682) else Color(0xFF7FE3FF)
        val aOpen = min(1f, grow * 1.6f)

        drawCircle(
            Brush.radialGradient(
                listOf(hot.copy(alpha = (0.18f + 0.45f * lvl) * aOpen), Color.Transparent),
                center = c, radius = out * 1.5f
            ),
            radius = out * 1.5f, center = c, blendMode = BlendMode.Plus
        )
        drawIntoCanvas { canvas ->
            canvas.saveLayer(Rect(0f, 0f, size.width, size.height), Paint())
            drawCore(photo, c, out, 0f, 1f)
            clipPath(Path().apply { addOval(Rect(c, out * 0.86f)) }) {
                drawCore(photo, c, out, rotDeg, 1f)
            }
            drawCircle(
                Brush.radialGradient(
                    0.7f to Color.Black, 1f to Color.Transparent,
                    center = c, radius = out
                ),
                radius = out, center = c, blendMode = BlendMode.DstIn
            )
            canvas.restore()
        }
        drawCircle(
            Brush.radialGradient(
                listOf(hot.copy(alpha = (0.12f + 0.5f * lvl) * aOpen), Color.Transparent),
                center = c, radius = out * 0.8f
            ),
            radius = out * 0.8f, center = c, blendMode = BlendMode.Plus
        )
    }
}

/** Le disque central de la photo, redessiné à la taille [out] (rayon), pivoté de [deg] degrés. */
private fun DrawScope.drawCore(photo: ImageBitmap, c: Offset, out: Float, deg: Float, alpha: Float) {
    val src = (CORE_R * 2f).toInt()
    val left = (CX - CORE_R).toInt()
    val top = (CY - CORE_R).toInt()
    rotate(deg, c) {
        drawImage(
            photo,
            srcOffset = IntOffset(left, top), srcSize = IntSize(src, src),
            dstOffset = IntOffset((c.x - out).toInt(), (c.y - out).toInt()),
            dstSize = IntSize((out * 2f).toInt(), (out * 2f).toInt()),
            alpha = alpha, filterQuality = FilterQuality.High
        )
    }
}

private const val PHOTO_W = 2048f
private const val PHOTO_H = 1152f
private const val CX = 1024f
private const val CY = 581f
private const val CORE_R = 262f
private const val BAND_IN = 268f
private const val BAND_OUT = 392f
private const val BAND_MID1 = 318f
private const val BAND_MID2 = 360f

@Suppress("unused")
private fun keepImports() { max(0, 1) }

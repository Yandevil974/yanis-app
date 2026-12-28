package com.yanis.arc.ui.hud

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.yanis.arc.R
import com.yanis.arc.data.WeatherNow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Déroulé de l'ouverture (maquette validée le 28/12/2026), en secondes. */
object HoloIntroTime {
    const val TILT_START = 2.4f
    const val RISE_START = 3.6f
    private fun ease(v: Float): Float { val x = v.coerceIn(0f, 1f); return x * x * (3f - 2f * x) }
    fun fadeIn(t: Float) = ease(t / .6f)
    fun tilt(t: Float) = ease((t - TILT_START) / 1.2f)
    fun rise(t: Float) = ease((t - RISE_START) / 1.8f)

    // Fermeture (u = secondes depuis la coupure) : l'hologramme rentre, la photo se redresse, puis l'accueil.
    const val CLOSE_LENGTH = 3.1f
    fun holoLeft(u: Float) = 1f - ease(u)
    fun photoLeft(u: Float) = 1f - ease((u - 1f) / 1.2f)
    fun screenLeft(u: Float) = 1f - ease((u - 2.3f) / .8f)
}

/** Repère le début et la fin d'une conversation, pour jouer l'ouverture une fois et la fermeture ensuite. */
class HoloClock {
    var start = 0L
        private set
    var end = 0L
        private set
    var id = 0
        private set
    private var wasLive = false

    fun update(live: Boolean, now: Long) {
        if (live == wasLive) return
        wasLive = live
        if (live) {
            // coupure d'un instant : on ne rejoue pas l'ouverture
            if (end == 0L || now - end > 700_000_000L) start = now
            end = 0L
        } else {
            end = now
            id++
        }
    }
}

private const val TILT_DEG = 70f
private const val PHOTO_RATIO = 576f / 1024f
// les 4 réacteurs de la photo : centre, rayon et sens, en points de l'image 1024 x 576
private val REACTORS = arrayOf(
    floatArrayOf(512f, 233f, 50f, 1f), floatArrayOf(857f, 183f, 88f, -1f),
    floatArrayOf(418f, 370f, 34f, 1f), floatArrayOf(817f, 437f, 62f, -1f)
)

/**
 * La photo apparaît avec ses 4 réacteurs qui tournent, se couche à plat, puis l'hologramme
 * (Noyau ou Gardien) sort du cercle central. La voix n'attend pas l'animation.
 * [startNanos] : début de la conversation, pour ne pas rejouer l'ouverture en cours de route.
 */
@Composable
fun HoloIntro(look: HoloLook.Look, mode: Int, level: Float, startNanos: Long, endNanos: Long, onTap: () -> Unit, modifier: Modifier = Modifier, weather: WeatherNow? = null, onFail: () -> Unit) {
    val photo = ImageBitmap.imageResource(id = R.drawable.shield_bg)
    var t by remember(startNanos) { mutableFloatStateOf((System.nanoTime() - startNanos) / 1_000_000_000f) }
    LaunchedEffect(startNanos) { while (true) withFrameNanos { t = (System.nanoTime() - startNanos) / 1_000_000_000f } }
    val risen by remember(startNanos) { androidx.compose.runtime.derivedStateOf { t >= HoloIntroTime.RISE_START } }
    val closing = endNanos != 0L
    // Lus seulement au moment de dessiner, pour ne pas recomposer l'écran à chaque image.
    fun since() = (t - (endNanos - startNanos) / 1_000_000_000f).coerceAtLeast(0f)
    fun tiltNow() = if (!closing) HoloIntroTime.tilt(t) else HoloIntroTime.tilt(t - since()) * HoloIntroTime.photoLeft(since())
    fun riseNow() = if (!closing) HoloIntroTime.rise(t) else HoloIntroTime.rise(t - since()) * HoloIntroTime.holoLeft(since())
    val tap by androidx.compose.runtime.rememberUpdatedState(if (closing) ({}) else onTap)
    val beamColor = when (mode) { 1 -> Color(0xFF36E6FF); 2 -> Color(0xFF9E7AFF); 3 -> Color(0xFFFFAD33); else -> Color(0xFF2E7DFF) }

    BoxWithConstraints(
        modifier.graphicsLayer { alpha = if (closing) HoloIntroTime.screenLeft(since()) else 1f }
            .background(Color.Black).pointerInput(Unit) { detectTapGestures(onTap = { tap() }) }
    ) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        val photoW = min(width, height * 1.6f)
        val photoH = photoW * PHOTO_RATIO
        val k = photoW / 1024f
        val circleY = height * .72f                       // là où naît l'hologramme
        val flatY = circleY + 55f * k * cos(Math.toRadians(TILT_DEG.toDouble())).toFloat()
        val holoH = circleY / .85f
        val holoW = min(width, holoH * .75f)
        val density = androidx.compose.ui.platform.LocalDensity.current

        // 1. La photo et ses réacteurs, qui bascule à l'horizontale.
        Canvas(
            with(density) {
                Modifier.align(Alignment.TopCenter).requiredSize(photoW.toDp(), photoH.toDp())
            }.graphicsLayer {
                val tilt = tiltNow()
                val centerY = height / 2f + (flatY - height / 2f) * tilt
                translationY = centerY - photoH / 2f
                rotationX = TILT_DEG * tilt
                cameraDistance = 16f * density.density
                alpha = HoloIntroTime.fadeIn(t)
            }
        ) {
            val full = IntSize(size.width.toInt(), size.height.toInt())
            drawImage(photo, dstOffset = IntOffset.Zero, dstSize = full)
            // la vraie météo couvre celle qui est peinte sur la photo
            if (weather != null && weather.loaded) drawWeather(weather, k)
            for ((cx, cy, r, way) in REACTORS.map { Quad(it[0] * k, it[1] * k, it[2] * k, it[3]) }) {
                val c = Offset(cx, cy)
                clipPath(Path().apply { addOval(Rect(c, r)) }) {
                    rotate(way * t * 400f, c) { drawImage(photo, dstOffset = IntOffset.Zero, dstSize = full) }
                }
                for (n in 0..2) rotate(way * t * 515f + n * 120f, c) {
                    drawArc(Color(0xFF6FE6FF), 0f, 52f, false, c - Offset(r, r), Size(r * 2f, r * 2f), style = Stroke(4f * k, cap = StrokeCap.Round))
                }
                val glow = r * (.45f + .12f * sin(t * 11f))
                drawCircle(Brush.radialGradient(listOf(Color(0xD9BEF5FF), Color.Transparent), c, glow), glow, c)
            }
        }

        // 2. Le rayon part du cercle et suit l'hologramme.
        Canvas(Modifier.fillMaxSize()) {
            val e = riseNow()
            if (e <= 0f) return@Canvas
            val cx = size.width / 2f
            val top = circleY - (circleY - holoH * .55f) * e
            val foot = 45f * k
            val head = holoW * .18f * (.2f + .8f * e)
            drawPath(
                Path().apply { moveTo(cx - foot, circleY); lineTo(cx + foot, circleY); lineTo(cx + head, top); lineTo(cx - head, top); close() },
                Brush.verticalGradient(listOf(beamColor.copy(alpha = .08f * e), beamColor.copy(alpha = .7f * e)), startY = top, endY = circleY)
            )
            for (n in 0..2) {
                val g = (t * .8f + n / 3f) % 1f
                val rx = foot + 2f * foot * g * e
                val y = circleY - (circleY - top) * g
                drawOval(beamColor.copy(alpha = (1f - g) * e), Offset(cx - rx, y - rx * .36f), Size(rx * 2f, rx * .72f), style = Stroke(3f * k))
            }
        }
        // 3. L'hologramme grandit en sortant du cercle.
        val anchor = if (look == HoloLook.Look.GUARDIAN) .85f else .428f       // pieds du Gardien, centre du Noyau
        Box(
            with(density) {
                Modifier.align(Alignment.TopCenter).requiredSize(holoW.toDp(), holoH.toDp())
            }.graphicsLayer {
                val rise = riseNow()
                val s = .1f + .9f * rise
                transformOrigin = TransformOrigin(.5f, anchor)
                scaleX = s
                scaleY = s
                translationY = (circleY - holoH * anchor) * (1f - rise)
                // presque invisible plutôt qu'absent : la vue 3D se prépare avant de sortir
                alpha = (rise * 3f).coerceIn(.004f, 1f)
            }
        ) {
            Hologram3D(look, mode, level, Modifier.fillMaxSize(), cut = true, awake = risen, onFail = onFail)
        }
        // La vue 3D ne prend pas les touchers : ce voile les garde pour le micro.
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onTap = { tap() }) })
    }
}

/** En points de l'image 1024 x 576 : le cadre couvre la fausse météo (de 140,446 à 562,562). */
private fun DrawScope.drawWeather(w: WeatherNow, k: Float) {
    val top = Offset(140f * k, 446f * k)
    val size = Size(424f * k, 118f * k)
    drawRoundRect(Color(0xFF0A0D11), top, size, CornerRadius(8f * k))
    drawRoundRect(Color(0xFF3A4048), top, size, CornerRadius(8f * k), style = Stroke(1.5f * k))
    drawIntoCanvas { c ->
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        fun write(text: String, x: Float, y: Float, sizePx: Float, color: Int, max: Float) {
            paint.textSize = sizePx * k
            paint.color = color
            paint.isFakeBoldText = sizePx > 18f
            val n = paint.breakText(text, true, max * k, null)
            c.nativeCanvas.drawText(text.take(n), x * k, y * k, paint)
        }
        val white = android.graphics.Color.WHITE
        val orange = android.graphics.Color.rgb(255, 138, 30)
        val grey = android.graphics.Color.rgb(176, 184, 192)
        write("● " + w.city, 158f, 470f, 19f, white, 390f)
        write("${w.tempC}°C", 158f, 514f, 36f, orange, 120f)
        write(w.condition.replaceFirstChar { it.uppercase() }, 292f, 496f, 16f, white, 260f)
        write("ressenti ${w.feelsC}° · humidité ${w.humidity} % · vent ${w.windKmh} km/h", 292f, 516f, 13f, grey, 260f)
        w.forecast.take(3).forEachIndexed { i, d ->
            val x = 158f + i * 134f
            write(d.day, x, 540f, 14f, white, 120f)
            write("${d.max}° / ${d.min}°", x, 556f, 14f, grey, 120f)
        }
    }
}

private data class Quad(val x: Float, val y: Float, val r: Float, val way: Float)

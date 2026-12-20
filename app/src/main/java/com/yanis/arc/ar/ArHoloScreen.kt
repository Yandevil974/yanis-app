package com.yanis.arc.ar

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.LaunchedEffect
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Anchor
import com.google.ar.core.AugmentedImage
import com.google.ar.core.AugmentedImageDatabase
import com.google.ar.core.Camera
import com.google.ar.core.Frame
import com.google.ar.core.LightEstimate
import com.google.ar.core.Pose
import com.google.ar.core.exceptions.NotYetAvailableException
import com.google.ar.core.Config
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Plane
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.UnavailableException
import com.yanis.arc.R
import com.yanis.arc.analysis.ArRead
import com.yanis.arc.analysis.ArReader
import com.yanis.arc.analysis.DataAnalysis
import com.yanis.arc.analysis.PhoneAnalysis
import com.yanis.arc.analysis.PhoneFinding
import com.yanis.arc.analysis.TagKind
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import com.yanis.arc.analysis.PhoneMeasures
import com.yanis.arc.data.YanisNotificationService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.geometry.Size
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

private enum class Holo(val label: String, val res: Int?) {
    ARMURE("ARMURE", R.drawable.ar_armure_noire),
    SOLDAT("SOLDAT BLEU", R.drawable.ar_soldat_bleu),
    COEUR("CŒUR", null)
}

private enum class Mode(val label: String) {
    HOLO("HOLOGRAMME"), LIRE("LIRE"), MESURER("MESURER"), DONNEES("DONNÉES"),
    PANNEAUX("PANNEAUX"), CARTE("CARTE"), GUIDE("GUIDE")
}

/** Un point posé à l'écran (pixels). */
private data class ScreenPt(val x: Float, val y: Float)

/** Un repère du guide (numéro, position écran). */
private data class GuidePt(val i: Int, val x: Float, val y: Float)

/** Une flèche posée sur le trajet du guide : position, angle en degrés, taille en pixels. */
private data class Chevron(val x: Float, val y: Float, val angle: Float, val size: Float)

/** Cases de l'image où un objet réel est devant la figure (profondeur ARCore) : elles sont effacées. */
private class OcclusionMask(
    val left: Float, val top: Float, val cellW: Float, val cellH: Float,
    val cols: Int, val rows: Int, val bits: BooleanArray
) {
    override fun equals(other: Any?): Boolean =
        other is OcclusionMask && left == other.left && top == other.top && cols == other.cols && rows == other.rows && bits.contentEquals(other.bits)
    override fun hashCode(): Int = bits.contentHashCode() + cols * 31 + rows
}

/** Ce que le rendu ARCore transmet à l'écran à chaque image. */
private data class ArInfo(
    val tracking: Boolean = false, val planes: Int = 0, val placed: Boolean = false,
    val figure: ArMath.Figure? = null, val message: String = "",
    val pts: List<ScreenPt> = emptyList(), val meters: Float? = null,
    val panels: List<ScreenPt> = emptyList(), val camBearing: Float = 0f, val light: Float = 0.6f,
    val occlusion: OcclusionMask? = null, val cardSupported: Boolean = false, val cardSeen: Boolean = false,
    val guide: List<GuidePt> = emptyList(), val guideTotal: Int = 0, val chevrons: List<Chevron> = emptyList()
)

/** Un panneau flottant : titre, ligne d'information, action quand on le touche. */
private class PanelDef(val title: String, val line: String, val action: () -> Unit)

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}

/**
 * Hologramme posé dans la pièce : la caméra du téléphone, un toucher sur une table ou le sol, et la figure reste en place.
 * Version 1 : la figure est une image dessinée face à la caméra (pas de 3D), en mode « lumière » (le noir devient transparent).
 * [level] = niveau de voix de YANIS (0..1) ; [speaking] = YANIS parle ; [onMic] = touche le micro de YANIS.
 */
@Composable
fun ArHoloScreen(level: Float, speaking: Boolean, onMic: () -> Unit, onSpeak: (String) -> Unit, onClose: () -> Unit, agendaText: () -> String = { "" }) {
    val ctx = LocalContext.current
    val activity = remember { ctx.findActivity() }
    var hasCamera by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasCamera = it }
    LaunchedEffect(Unit) { if (!hasCamera) ask.launch(Manifest.permission.CAMERA) }

    Box(Modifier.fillMaxSize()) {
        if (activity == null) { Notice("Réalité augmentée indisponible ici.", onClose); return@Box }
        if (!hasCamera) { Notice("La caméra est nécessaire pour la réalité augmentée. Autorise-la dans les réglages Android de YANIS.", onClose); return@Box }
        ArContent(activity, level, speaking, onMic, onSpeak, agendaText, onClose)
    }
}

@Composable
private fun Notice(text: String, onClose: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, style = hudStyle(13), color = Color(0xFFE6F6FD))
        Box(Modifier.padding(top = 16.dp)) { HudButton("FERMER", onClose) }
    }
}

private fun hudStyle(size: Int) = TextStyle(fontFamily = FontFamily.Monospace, fontSize = size.sp)

@Composable
private fun HudButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier.border(BorderStroke(1.dp, Color(0xFF7FE3FF)), RoundedCornerShape(4.dp))
            .clickable { onClick() }.padding(horizontal = 14.dp, vertical = 9.dp)
    ) { Text(label, style = hudStyle(12), color = Color(0xFF7FE3FF)) }
}

private fun notifSpoken(list: List<com.yanis.arc.data.YanisNotif>): String {
    if (list.isEmpty()) return "Aucune notification en attente, ou l'accès aux notifications n'est pas accordé à YANIS."
    val top = list.take(3).joinToString(" ; ") { n -> "${n.appLabel.lowercase()} : ${n.title.ifBlank { "sans titre" }}" }
    return "Tu as ${list.size} notification${if (list.size > 1) "s" else ""}. Les plus récentes : $top."
}

private fun panelScale(fig: ArMath.Figure): Float = (fig.heightPx / 420f).coerceIn(0.55f, 1.3f)

/** Angle de la charnière du Fold (0 = fermé, 180 = à plat), null si le téléphone ne le donne pas. */
@Composable
private fun rememberHingeAngle(ctx: Context): Float? {
    var angle by remember { mutableStateOf<Float?>(null) }
    DisposableEffect(ctx) {
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = if (android.os.Build.VERSION.SDK_INT >= 30) sm?.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE) else null
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) { if (e.values.isNotEmpty()) angle = e.values[0] }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        if (sm != null && sensor != null) sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        onDispose { sm?.unregisterListener(l) }
    }
    return angle
}

@Composable
private fun ArContent(activity: Activity, level: Float, speaking: Boolean, onMic: () -> Unit, onSpeak: (String) -> Unit, agendaText: () -> String, onClose: () -> Unit) {
    var info by remember { mutableStateOf(ArInfo(message = "Préparation de la caméra…")) }
    var holo by remember { mutableStateOf(Holo.ARMURE) }
    val renderer = remember { ArRenderer(activity) { info = it } }
    var needInstall by remember { mutableStateOf(false) }
    val owner = LocalLifecycleOwner.current
    var mode by remember { mutableStateOf(Mode.HOLO) }
    var read by remember { mutableStateOf<ArRead?>(null) }
    var reading by remember { mutableStateOf(false) }
    var readMsg by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf<List<PhoneFinding>>(emptyList()) }
    var batt by remember { mutableStateOf<PhoneMeasures?>(null) }
    var guideStep by remember { mutableStateOf(0) }
    var flexForced by remember { mutableStateOf(false) }
    val hinge = rememberHingeAngle(activity)
    val flex = flexForced || (hinge != null && ArMath.isFlex(hinge))
    val notifs by YanisNotificationService.Repo.stream.collectAsState()
    val density = LocalDensity.current

    LaunchedEffect(mode) {
        renderer.mode = mode.ordinal
        if (mode == Mode.DONNEES) phone = PhoneAnalysis.judge(PhoneAnalysis.measure(activity))
        if (mode == Mode.PANNEAUX) {
            while (true) { batt = withContext(Dispatchers.IO) { PhoneAnalysis.measure(activity) }; delay(20_000) }
        }
    }
    LaunchedEffect(guideStep) { renderer.guideStep = guideStep }
    LaunchedEffect(info.guideTotal) { guideStep = (info.guideTotal - 1).coerceAtLeast(0) }

    fun doRead() {
        reading = true; readMsg = ""
        renderer.capture { bmp ->
            if (bmp == null) { reading = false; readMsg = "Je n'ai pas pu prendre l'image de la caméra." }
            else ArReader.recognize(bmp) { r ->
                reading = false
                if (r == null) readMsg = "La lecture a échoué. Réessaie."
                else { read = r; if (r.isEmpty) readMsg = "Je n'ai rien lu : rapproche-toi et ajoute de la lumière." }
            }
        }
    }

    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> needInstall = renderer.resume()
                Lifecycle.Event.ON_PAUSE -> renderer.pause()
                else -> {}
            }
        }
        owner.lifecycle.addObserver(obs)
        if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) needInstall = renderer.resume()
        onDispose { owner.lifecycle.removeObserver(obs); renderer.close() }
    }

    val bitmaps = remember {
        Holo.values().associateWith { h -> h.res?.let { runCatching { android.graphics.BitmapFactory.decodeResource(activity.resources, it)?.asImageBitmap() }.getOrNull() } }
    }
    var spin by remember { mutableStateOf(0f) }
    var yaw by remember { mutableStateOf(0f) }
    var tick by remember { mutableStateOf(0L) }
    var reactAt by remember { mutableStateOf(0L) }
    val bearingNow by rememberUpdatedState(info.camBearing)
    LaunchedEffect(info.placed || info.cardSeen) { yaw = bearingNow }
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { t ->
                spin = (t / 1_000_000L % 36000L) / 100f
                val dt = if (last == 0L) 0f else ((t - last) / 1_000_000_000f).coerceAtMost(0.1f)
                last = t
                yaw = ArMath.easeAngle(yaw, bearingNow, dt, 0.7f)
                tick = t
            }
        }
    }

    // Panneaux flottants : ce que chacun affiche et fait quand on le touche.
    val battLine = batt?.batteryPercent?.let { "$it %" + if (batt?.charging == true) " · charge" else "" } ?: "…"
    val notifLine = if (notifs.isEmpty()) "aucune" else "${notifs.size} en attente"
    val panels = listOf(
        PanelDef("AGENDA", "toucher : lire") { onSpeak(agendaText().ifBlank { "Je n'ai pas pu lire ton agenda." }) },
        PanelDef("NOTIFS", notifLine) { onSpeak(notifSpoken(notifs)) },
        PanelDef("BATTERIE", battLine) { onSpeak(PhoneAnalysis.spoken(PhoneAnalysis.judge(batt ?: PhoneAnalysis.measure(activity)))) }
    )
    val panelsNow by rememberUpdatedState(panels)
    val infoNow by rememberUpdatedState(info)
    val modeNow by rememberUpdatedState(mode)

    val rd = read
    val controls: @Composable () -> Unit = {
        Column(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (mode == Mode.LIRE && rd != null && !rd.isEmpty) ReadCard(rd, onSpeak, onClose)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Mode.values().forEach { m ->
                    Box(
                        Modifier.border(BorderStroke(1.dp, if (m == mode) Color(0xFF7FE3FF) else Color(0xFF2A3A45)), RoundedCornerShape(4.dp))
                            .clickable { mode = m }.padding(horizontal = 8.dp, vertical = 8.dp)
                    ) { Text(m.label, style = hudStyle(10), color = if (m == mode) Color(0xFF7FE3FF) else Color(0xFF7FA6B8)) }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                when (mode) {
                    Mode.HOLO -> Holo.values().forEach { h ->
                        Box(
                            Modifier.border(BorderStroke(1.dp, if (h == holo) Color(0xFF7FE3FF) else Color(0xFF2A3A45)), RoundedCornerShape(4.dp))
                                .clickable { holo = h }.padding(horizontal = 10.dp, vertical = 8.dp)
                        ) { Text(h.label, style = hudStyle(11), color = if (h == holo) Color(0xFF7FE3FF) else Color(0xFF7FA6B8)) }
                    }
                    Mode.LIRE -> HudButton(if (reading) "LECTURE…" else "LIRE MAINTENANT") { if (!reading) doRead() }
                    Mode.MESURER -> HudButton("EFFACER") { renderer.clearMeasure() }
                    Mode.DONNEES -> HudButton("ACTUALISER") { phone = PhoneAnalysis.judge(PhoneAnalysis.measure(activity)) }
                    Mode.PANNEAUX, Mode.CARTE -> {}
                    Mode.GUIDE -> {
                        HudButton("PRÉC.") { if (guideStep > 0) guideStep -= 1 }
                        HudButton("SUIV.") { if (guideStep < info.guideTotal - 1) guideStep += 1 }
                        HudButton("DIRE") { if (info.guideTotal > 0) onSpeak(ArMath.guideLabel(guideStep, info.guideTotal) + ".") }
                        HudButton("EFFACER") { renderer.clearGuide() }
                    }
                }
                HudButton("MICRO", onMic)
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier.weight(1f).fillMaxWidth().pointerInput(Unit) {
                detectTapGestures { off ->
                    val i = infoNow
                    val f = i.figure
                    if (modeNow == Mode.PANNEAUX && f != null) {
                        val sc = panelScale(f)
                        val halfW = 56.dp.toPx() * sc; val halfH = 28.dp.toPx() * sc
                        i.panels.forEachIndexed { idx, p ->
                            if (abs(off.x - p.x) <= halfW && abs(off.y - p.y) <= halfH) { panelsNow.getOrNull(idx)?.action?.invoke(); return@detectTapGestures }
                        }
                    }
                    val showsFigure = modeNow == Mode.HOLO || modeNow == Mode.PANNEAUX || modeNow == Mode.CARTE || modeNow == Mode.DONNEES
                    if (showsFigure && f != null && abs(off.x - f.centerX) <= f.heightPx * 0.30f && off.y >= f.bottomY - f.heightPx && off.y <= f.bottomY) {
                        reactAt = System.currentTimeMillis(); onMic(); return@detectTapGestures
                    }
                    renderer.queueTap(off.x, off.y)
                }
            }
        ) {
            AndroidView(factory = { renderer.view }, modifier = Modifier.fillMaxSize())

            // Figure posée : dessinée au bon endroit, avec ombre, lumière, tour vers toi et objets devant elle effacés.
            val fig = info.figure
            val showFigure = mode == Mode.HOLO || mode == Mode.DONNEES || mode == Mode.PANNEAUX || mode == Mode.CARTE
            if (fig != null && showFigure) Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
                val now = if (tick >= 0L) System.currentTimeMillis() else 0L
                val react = (1f - (now - reactAt) / 700f).coerceIn(0f, 1f)
                val bounce = 1f + level.coerceIn(0f, 1f) * 0.10f + 0.12f * react
                val halo = if (speaking) Color(0xFFFF9A4D) else Color(0xFF3FB8E0)
                val h = fig.heightPx * bounce
                val turn = ArMath.turnScale(ArMath.angleDiff(info.camBearing, yaw))
                val glow = ArMath.glowAlpha(info.light)
                val sw = h * 0.55f * turn
                drawOval(Color.Black.copy(alpha = ArMath.shadowAlpha(info.light)), Offset(fig.centerX - sw / 2f, fig.bottomY - h * 0.03f), Size(sw, h * 0.08f))
                scale(scaleX = turn, scaleY = 1f, pivot = Offset(fig.centerX, fig.bottomY)) {
                    drawRect(
                        brush = Brush.radialGradient(
                            listOf(halo.copy(alpha = (0.32f + level * 0.25f) * glow), Color.Transparent),
                            center = Offset(fig.centerX, fig.bottomY - h * 0.45f), radius = h * 0.75f
                        ), blendMode = BlendMode.Plus
                    )
                    val bmp = bitmaps[holo]
                    if (holo == Holo.COEUR || bmp == null) drawReactor(fig.centerX, fig.bottomY - h * 0.5f, h * 0.38f, spin, halo)
                    else {
                        val w = h * bmp.width / bmp.height
                        drawImage(
                            bmp, dstOffset = IntOffset((fig.centerX - w / 2).toInt(), (fig.bottomY - h).toInt()),
                            dstSize = IntSize(w.toInt(), h.toInt()), alpha = 0.92f * glow, blendMode = BlendMode.Plus
                        )
                    }
                }
                val o = info.occlusion
                if (o != null) for (r in 0 until o.rows) for (c in 0 until o.cols) {
                    if (o.bits[r * o.cols + c]) drawRect(
                        Color.Black, Offset(o.left + c * o.cellW, o.top + r * o.cellH),
                        Size(o.cellW + 1f, o.cellH + 1f), blendMode = BlendMode.Clear
                    )
                }
            }

            // Panneaux flottants autour de la figure.
            if (mode == Mode.PANNEAUX && fig != null && info.panels.size == 3) {
                Canvas(Modifier.fillMaxSize()) {
                    info.panels.forEach { p -> drawLine(Color(0x557FE3FF), Offset(fig.centerX, fig.bottomY - fig.heightPx * 0.5f), Offset(p.x, p.y), strokeWidth = 2f) }
                }
                val sc = panelScale(fig)
                info.panels.forEachIndexed { idx, p ->
                    val def = panels.getOrNull(idx) ?: return@forEachIndexed
                    Column(
                        Modifier.offset { IntOffset((p.x - 56.dp.toPx() * sc).toInt(), (p.y - 28.dp.toPx() * sc).toInt()) }
                            .width(112.dp * sc).height(56.dp * sc)
                            .background(Color(0xCC05090D), RoundedCornerShape(6.dp))
                            .border(BorderStroke(1.dp, Color(0xFF7FE3FF)), RoundedCornerShape(6.dp)).padding(6.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(def.title, style = hudStyle(max(9, (11 * sc).toInt())), color = Color(0xFF7FE3FF))
                        Text(def.line, style = hudStyle(max(9, (10 * sc).toInt())), color = Color(0xFFE6F6FD))
                    }
                }
            }

            // Guide : flèches sur le trajet et repères numérotés.
            if (mode == Mode.GUIDE) {
                Canvas(Modifier.fillMaxSize()) {
                    info.chevrons.forEach { c ->
                        rotate(c.angle, Offset(c.x, c.y)) {
                            val col = Color(0xFFFAC775)
                            drawLine(col, Offset(c.x - c.size, c.y - c.size * 0.6f), Offset(c.x, c.y), strokeWidth = 6f)
                            drawLine(col, Offset(c.x - c.size, c.y + c.size * 0.6f), Offset(c.x, c.y), strokeWidth = 6f)
                        }
                    }
                    info.guide.forEach { g ->
                        val cur = g.i == guideStep
                        drawCircle(if (cur) Color(0xFFF0997B) else Color(0xFF7FE3FF), if (cur) 22f else 14f, Offset(g.x, g.y), style = Stroke(if (cur) 6f else 3f))
                    }
                }
                info.guide.forEach { g ->
                    Box(Modifier.offset { IntOffset(g.x.toInt() - 8, g.y.toInt() - 52) }) {
                        Text("${g.i + 1}", style = hudStyle(15), color = if (g.i == guideStep) Color(0xFFF5C4B3) else Color(0xFF7FE3FF))
                    }
                }
            }

            // Mesure : deux points et la distance.
            if (mode == Mode.MESURER && info.pts.isNotEmpty()) {
                Canvas(Modifier.fillMaxSize()) {
                    val c = Color(0xFF7FE3FF)
                    if (info.pts.size == 2) drawLine(c, Offset(info.pts[0].x, info.pts[0].y), Offset(info.pts[1].x, info.pts[1].y), strokeWidth = 4f)
                    info.pts.forEach { drawCircle(c, 14f, Offset(it.x, it.y)) }
                }
                val m = info.meters
                if (m != null && info.pts.size == 2) {
                    val mx = (info.pts[0].x + info.pts[1].x) / 2f
                    val my = (info.pts[0].y + info.pts[1].y) / 2f
                    val txt = if (m < 1f) DataAnalysis.fmt(m * 100.0) + " cm" else DataAnalysis.fmt(m.toDouble()) + " m"
                    Box(
                        Modifier.offset { IntOffset(mx.toInt() - 70, my.toInt() - 70) }
                            .background(Color(0xE605090D), RoundedCornerShape(4.dp))
                            .border(BorderStroke(1.dp, Color(0xFF7FE3FF)), RoundedCornerShape(4.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) { Text(txt, style = hudStyle(16), color = Color(0xFFE6F6FD)) }
                }
            }

            // Lecture : cadres autour des lignes lues et des codes.
            if (mode == Mode.LIRE && rd != null) {
                Canvas(Modifier.fillMaxSize()) {
                    rd.tags.forEach { t ->
                        val col = when (t.kind) {
                            TagKind.MAX -> Color(0xFF5DCAA5); TagKind.MIN -> Color(0xFF7FE3FF)
                            TagKind.UNREADABLE -> Color(0xFFEF9F27); TagKind.NORMAL -> Color(0x887FE3FF)
                        }
                        drawRect(col, Offset(t.row.left.toFloat(), t.row.top.toFloat()),
                            Size((t.row.right - t.row.left).toFloat(), (t.row.bottom - t.row.top).toFloat()), style = Stroke(3f))
                    }
                    rd.barcodes.forEach { b ->
                        drawRect(Color(0xFF7FE3FF), Offset(b.left.toFloat(), b.top.toFloat()),
                            Size((b.right - b.left).toFloat(), (b.bottom - b.top).toFloat()), style = Stroke(4f))
                    }
                }
                rd.tags.forEach { t ->
                    val col = when (t.kind) { TagKind.UNREADABLE -> Color(0xFFFAC775); TagKind.MAX -> Color(0xFF9FE1CB); else -> Color(0xFFE6F6FD) }
                    Box(
                        Modifier.offset { IntOffset(maxOf(0, t.row.right - 150), maxOf(0, t.row.top - 36)) }
                            .background(Color(0xE605090D), RoundedCornerShape(3.dp)).padding(horizontal = 6.dp, vertical = 2.dp)
                    ) { Text(t.label, style = hudStyle(12), color = col) }
                }
                rd.barcodes.forEach { b ->
                    Box(
                        Modifier.offset { IntOffset(maxOf(0, b.left), b.bottom + 8) }
                            .background(Color(0xE605090D), RoundedCornerShape(3.dp)).padding(horizontal = 6.dp, vertical = 2.dp)
                    ) { Text(b.value.take(60), style = hudStyle(11), color = Color(0xFFE6F6FD)) }
                }
            }

            // Mesures du téléphone, à côté de l'hologramme.
            if (mode == Mode.DONNEES && phone.isNotEmpty()) {
                Column(
                    Modifier.align(Alignment.TopEnd).padding(top = 96.dp, end = 12.dp)
                        .background(Color(0xE605090D), RoundedCornerShape(6.dp)).border(BorderStroke(1.dp, Color(0xFF2A3A45)), RoundedCornerShape(6.dp)).padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    phone.forEach { f ->
                        Text("${f.label} : ${f.value}", style = hudStyle(11), color = if (f.warn) Color(0xFFFAC775) else Color(0xFFE6F6FD))
                        if (f.warn) Text(f.comment, style = hudStyle(10), color = Color(0xFFFAC775))
                    }
                    Text(PhoneAnalysis.LIMIT, style = hudStyle(10), color = Color(0xFF7FA6B8))
                }
            }

            // Bandeau d'état et boutons du haut.
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("YANIS · RÉALITÉ AUGMENTÉE", style = hudStyle(11), color = Color(0xFF7FE3FF))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        HudButton(if (flex) "FLEX ✓" else "FLEX") { flexForced = !flexForced }
                        HudButton("FERMER", onClose)
                    }
                }
                val hint = when {
                    needInstall -> "Installe « Services Google Play pour la RA » : l'écran va s'ouvrir, puis reviens ici."
                    info.message.isNotBlank() -> info.message
                    mode == Mode.LIRE -> when {
                        reading -> "Lecture en cours…"
                        readMsg.isNotBlank() -> readMsg
                        read == null -> "Vise un tableau ou un code, puis touche LIRE MAINTENANT."
                        else -> "Cadre vert : le plus grand. Cadre bleu : le plus petit. Orange : illisible, non compté."
                    }
                    mode == Mode.MESURER -> when {
                        !info.tracking -> "Bouge doucement le téléphone pour repérer le décor."
                        info.pts.isEmpty() -> "Touche le premier point."
                        info.pts.size == 1 -> "Touche le second point."
                        else -> "Précision de quelques centimètres : vérifie avec un mètre si c'est important."
                    }
                    mode == Mode.DONNEES -> "Mesures prises maintenant sur le téléphone."
                    mode == Mode.PANNEAUX -> when {
                        !info.tracking -> "Bouge doucement le téléphone pour repérer le décor."
                        !info.placed -> "Touche la table ou le sol pour poser YANIS : les panneaux apparaissent autour."
                        else -> "Touche un panneau pour l'écouter. Touche YANIS pour lui parler."
                    }
                    mode == Mode.CARTE -> when {
                        !info.cardSupported -> "La carte n'a pas pu être chargée sur ce téléphone."
                        !info.cardSeen -> "Montre la carte YANIS (imprimée ou sur un autre écran), bien éclairée, à 20-60 cm."
                        else -> "Carte reconnue : YANIS reste dessus. Touche-le pour lui parler."
                    }
                    mode == Mode.GUIDE -> when {
                        !info.tracking -> "Bouge doucement le téléphone pour repérer le décor."
                        info.guideTotal == 0 -> "Touche le sol ou un objet pour poser le repère 1 (5 repères au maximum)."
                        else -> ArMath.guideLabel(guideStep, info.guideTotal) + ". Touche pour ajouter un repère ; PRÉC. et SUIV. pour avancer."
                    }
                    !info.tracking -> "Bouge doucement le téléphone pour repérer le décor."
                    info.planes == 0 -> "Montre une table ou le sol, en bougeant lentement."
                    !info.placed -> "Touche l'écran sur la table ou le sol pour poser l'hologramme."
                    else -> "Touche YANIS pour lui parler, ailleurs pour le déplacer. Tourne autour !"
                }
                Text(hint, style = hudStyle(12), color = Color(0xFFE6F6FD))
            }
            if (!flex) Box(Modifier.align(Alignment.BottomCenter)) { controls() }
        }
        if (flex) Box(Modifier.weight(1f).fillMaxWidth().background(Color(0xFF05090D)), contentAlignment = Alignment.Center) { controls() }
    }
}

@Composable
private fun ReadCard(rd: ArRead, onSpeak: (String) -> Unit, onClose: () -> Unit) {
    val a = rd.analysis
    Column(
        Modifier.fillMaxWidth().background(Color(0xE605090D), RoundedCornerShape(6.dp))
            .border(BorderStroke(1.dp, Color(0xFF7FE3FF)), RoundedCornerShape(6.dp)).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        val s = a.stats
        if (s != null) {
            Text(
                "Moyenne ${DataAnalysis.fmt(s.mean)} · ${s.count} valeur${if (s.count > 1) "s" else ""} · max ${DataAnalysis.fmt(s.max)} (${s.maxSource}) · min ${DataAnalysis.fmt(s.min)} (${s.minSource})",
                style = hudStyle(12), color = Color(0xFFE6F6FD)
            )
        }
        a.notes.take(3).forEach { Text(it, style = hudStyle(11), color = Color(0xFFFAC775)) }
        if (rd.barcodes.isNotEmpty()) Text("Code lu : ${rd.barcodes.first().value.take(80)}. Je n'ouvre aucun lien.", style = hudStyle(11), color = Color(0xFFE6F6FD))
        HudButton("LIRE À VOIX HAUTE") {
            val extra = if (rd.barcodes.isNotEmpty()) " Code lu : ${rd.barcodes.first().value.take(120)}." else ""
            onSpeak(DataAnalysis.spoken("Lecture de la caméra", "", a) + extra); onClose()
        }
    }
}

/** Cœur-réacteur simple : anneaux, triangle qui tourne, noyau. */
private fun DrawScope.drawReactor(cx: Float, cy: Float, r: Float, spin: Float, color: Color) {
    drawCircle(color.copy(alpha = 0.18f), r * 1.25f, Offset(cx, cy), blendMode = BlendMode.Plus)
    drawCircle(color.copy(alpha = 0.8f), r, Offset(cx, cy), style = Stroke(r * 0.04f), blendMode = BlendMode.Plus)
    drawCircle(color.copy(alpha = 0.55f), r * 0.78f, Offset(cx, cy), style = Stroke(r * 0.02f), blendMode = BlendMode.Plus)
    rotate(spin * 0.9f, Offset(cx, cy)) {
        val p = androidx.compose.ui.graphics.Path().apply {
            moveTo(cx, cy - r * 0.62f); lineTo(cx + r * 0.54f, cy + r * 0.31f); lineTo(cx - r * 0.54f, cy + r * 0.31f); close()
        }
        drawPath(p, color, style = Stroke(r * 0.045f), blendMode = BlendMode.Plus)
    }
    drawCircle(Color.White.copy(alpha = 0.9f), r * 0.12f, Offset(cx, cy), blendMode = BlendMode.Plus)
}

/** Session ARCore + rendu de la caméra. Les appels ARCore se font sur le fil de rendu. */
private class ArRenderer(private val activity: Activity, private val onInfo: (ArInfo) -> Unit) : GLSurfaceView.Renderer {
    val view = GLSurfaceView(activity).apply {
        preserveEGLContextOnPause = true
        setEGLContextClientVersion(2)
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
    }
    private var session: Session? = null
    @Volatile private var installRequested = false
    @Volatile var mode: Int = 0
    @Volatile var guideStep: Int = 0
    @Volatile private var clearMeasureFlag = false
    @Volatile private var clearGuideFlag = false
    private val measureAnchors = ArrayList<Anchor>()
    private val guideAnchors = ArrayList<Anchor>()
    @Volatile private var tapX = -1f
    @Volatile private var tapY = -1f
    private var anchor: Anchor? = null
    private var panelRx = 1f
    private var panelRz = 0f
    private var cardImage: AugmentedImage? = null
    private var cardOk = false
    private var depthOk = false
    private var texture = 0
    private var program = 0
    private var aPos = 0; private var aTex = 0; private var uTex = 0
    private var width = 0; private var height = 0
    @Volatile private var geometryDirty = true
    private val quad: FloatBuffer = floatBuffer(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
    private val quadTex: FloatBuffer = floatBuffer(floatArrayOf(0f, 1f, 1f, 1f, 0f, 0f, 1f, 0f))
    private val proj = FloatArray(16); private val viewM = FloatArray(16)
    private var lastInfo = ArInfo()

    init {
        view.setRenderer(this)
        view.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        view.setWillNotDraw(false)
    }

    private fun floatBuffer(a: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(a); position(0) }

    fun queueTap(x: Float, y: Float) { tapX = x; tapY = y }

    fun clearMeasure() { clearMeasureFlag = true }

    fun clearGuide() { clearGuideFlag = true }

    /** Copie l'image affichée par la caméra (sans les dessins par-dessus). Le résultat arrive sur le fil principal. */
    fun capture(onBitmap: (Bitmap?) -> Unit) {
        val w = view.width; val h = view.height
        if (w <= 0 || h <= 0) { onBitmap(null); return }
        try {
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            PixelCopy.request(view, bmp, { result -> onBitmap(if (result == PixelCopy.SUCCESS) bmp else null) }, Handler(Looper.getMainLooper()))
        } catch (e: Exception) {
            onBitmap(null)
        }
    }

    /** Base d'images de ARCore avec la carte YANIS ; null si l'image n'a pas pu être chargée ou jugée assez riche. */
    private fun buildCardDb(s: Session): AugmentedImageDatabase? = try {
        val bmp = BitmapFactory.decodeResource(activity.resources, R.drawable.ar_carte_yanis)
        if (bmp == null) null else AugmentedImageDatabase(s).also { it.addImage("yanis", bmp) }
    } catch (e: Exception) {
        null
    }

    private fun applyConfig(s: Session, db: AugmentedImageDatabase?) {
        s.configure(s.config.apply {
            updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE
            planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
            if (s.isDepthModeSupported(Config.DepthMode.AUTOMATIC)) depthMode = Config.DepthMode.AUTOMATIC
            if (db != null) augmentedImageDatabase = db
            focusMode = Config.FocusMode.AUTO
        })
    }

    /** Retourne true si Google Play Services pour la RA doit être installé (l'écran d'installation s'ouvre alors). */
    fun resume(): Boolean {
        try {
            if (session == null) {
                when (ArCoreApk.getInstance().requestInstall(activity, !installRequested)) {
                    ArCoreApk.InstallStatus.INSTALL_REQUESTED -> { installRequested = true; return true }
                    ArCoreApk.InstallStatus.INSTALLED -> {}
                }
                val s = Session(activity)
                val db = buildCardDb(s)
                try { applyConfig(s, db); cardOk = db != null } catch (e: Exception) { applyConfig(s, null); cardOk = false }
                depthOk = s.isDepthModeSupported(Config.DepthMode.AUTOMATIC)
                session = s
            }
            session?.resume()
            view.onResume()
            geometryDirty = true
            return false
        } catch (e: UnavailableException) {
            session = null
            onInfo(ArInfo(message = "Réalité augmentée indisponible sur ce téléphone : ${e.javaClass.simpleName.removeSuffix("Exception")}."))
        } catch (e: SecurityException) {
            onInfo(ArInfo(message = "Autorisation de la caméra refusée."))
        } catch (e: Exception) {
            session = null
            onInfo(ArInfo(message = "Impossible de démarrer la caméra de réalité augmentée."))
        }
        return false
    }

    fun pause() { view.onPause(); session?.pause() }

    fun close() {
        runCatching { anchor?.detach() }; anchor = null
        measureAnchors.forEach { runCatching { it.detach() } }; measureAnchors.clear()
        guideAnchors.forEach { runCatching { it.detach() } }; guideAnchors.clear()
        cardImage = null
        runCatching { session?.close() }; session = null
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        val tex = IntArray(1); GLES20.glGenTextures(1, tex, 0); texture = tex[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texture)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        val vs = compile(GLES20.GL_VERTEX_SHADER,
            "attribute vec4 a_Position; attribute vec2 a_TexCoord; varying vec2 v_TexCoord;" +
                "void main(){ gl_Position = a_Position; v_TexCoord = a_TexCoord; }")
        val fs = compile(GLES20.GL_FRAGMENT_SHADER,
            "#extension GL_OES_EGL_image_external : require\nprecision mediump float; varying vec2 v_TexCoord;" +
                "uniform samplerExternalOES sTexture; void main(){ gl_FragColor = texture2D(sTexture, v_TexCoord); }")
        program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vs); GLES20.glAttachShader(program, fs); GLES20.glLinkProgram(program)
        aPos = GLES20.glGetAttribLocation(program, "a_Position")
        aTex = GLES20.glGetAttribLocation(program, "a_TexCoord")
        uTex = GLES20.glGetUniformLocation(program, "sTexture")
        session?.setCameraTextureName(texture)
    }

    private fun compile(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src); GLES20.glCompileShader(s)
        return s
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = w; height = h
        GLES20.glViewport(0, 0, w, h)
        geometryDirty = true
    }

    private fun hitSurface(frame: Frame, x: Float, y: Float) = frame.hitTest(x, y).firstOrNull { h ->
        val t = h.trackable
        (t is Plane && t.isPoseInPolygon(h.hitPose)) || t is com.google.ar.core.Point || t is com.google.ar.core.DepthPoint
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val s = session ?: return
        if (width == 0 || height == 0) return
        try {
            s.setCameraTextureName(texture)
            if (geometryDirty) {
                @Suppress("DEPRECATION")
                val rot = (activity.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.rotation
                s.setDisplayGeometry(rot, width, height)
                geometryDirty = false
            }
            val frame = s.update()
            val camera = frame.camera
            if (frame.hasDisplayGeometryChanged()) {
                quad.position(0); quadTex.position(0)
                frame.transformCoordinates2d(Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES, quad, Coordinates2d.TEXTURE_NORMALIZED, quadTex)
            }
            drawBackground()

            val tracking = camera.trackingState == TrackingState.TRACKING
            val planes = if (tracking) s.getAllTrackables(Plane::class.java).count { it.trackingState == TrackingState.TRACKING && it.subsumedBy == null } else 0
            val camPose = camera.pose
            val le = frame.lightEstimate
            val light = if (le.state == LightEstimate.State.VALID) le.pixelIntensity.coerceIn(0f, 1f) else 0.6f
            if (cardOk) for (img in frame.getUpdatedTrackables(AugmentedImage::class.java)) cardImage = img
            val ci = cardImage
            val cardSeen = ci != null && ci.trackingState == TrackingState.TRACKING &&
                ci.trackingMethod == AugmentedImage.TrackingMethod.FULL_TRACKING
            val mode = this.mode
            if (tracking) {
                camera.getProjectionMatrix(proj, 0, 0.05f, 50f)
                camera.getViewMatrix(viewM, 0)
            }

            if (clearMeasureFlag) {
                clearMeasureFlag = false
                measureAnchors.forEach { runCatching { it.detach() } }; measureAnchors.clear()
            }
            if (clearGuideFlag) {
                clearGuideFlag = false
                guideAnchors.forEach { runCatching { it.detach() } }; guideAnchors.clear()
            }
            val tx = tapX; val ty = tapY
            if (tx >= 0f) {
                tapX = -1f; tapY = -1f
                if (tracking) {
                    when (mode) {
                        2 -> {
                            val hit = hitSurface(frame, tx, ty)
                            if (hit != null) {
                                if (measureAnchors.size >= 2) { measureAnchors.forEach { runCatching { it.detach() } }; measureAnchors.clear() }
                                measureAnchors.add(hit.createAnchor())
                            }
                        }
                        0, 3, 4 -> {
                            val hit = frame.hitTest(tx, ty).firstOrNull { h ->
                                val t = h.trackable
                                t is Plane && t.isPoseInPolygon(h.hitPose) && t.type == Plane.Type.HORIZONTAL_UPWARD_FACING
                            }
                            if (hit != null) {
                                runCatching { anchor?.detach() }; anchor = hit.createAnchor()
                                val ax = camPose.xAxis
                                val r = ArMath.horizontalRight(ax[0], ax[2])
                                panelRx = r.first; panelRz = r.second
                            }
                        }
                        6 -> {
                            val hit = hitSurface(frame, tx, ty)
                            if (hit != null && guideAnchors.size < 5) guideAnchors.add(hit.createAnchor())
                        }
                        else -> {}
                    }
                }
            }

            val a = anchor
            val basePose: Pose? = when {
                !tracking -> null
                mode == 5 -> if (cardSeen) ci?.centerPose else null
                else -> a?.takeIf { it.trackingState == TrackingState.TRACKING }?.pose
            }
            val figure = basePose?.let { ArMath.figure(proj, viewM, it.tx(), it.ty(), it.tz(), 0.55f, width, height) }
            val bearing = basePose?.let { ArMath.bearing(camPose.tx(), camPose.tz(), it.tx(), it.tz()) } ?: 0f

            val panels: List<ScreenPt> = if (mode == 4 && basePose != null) {
                (0..2).mapNotNull { i ->
                    val w = ArMath.panelWorld(basePose.tx(), basePose.ty(), basePose.tz(), panelRx, panelRz, i)
                    ArMath.project(proj, viewM, w.x, w.y, w.z, width, height)?.let { ScreenPt(it.x, it.y) }
                }
            } else emptyList()

            val occl = if (depthOk && figure != null && (mode == 0 || mode == 3 || mode == 4 || mode == 5)) occlusion(frame, figure) else null

            var pts: List<ScreenPt> = emptyList()
            var meters: Float? = null
            if (tracking && measureAnchors.isNotEmpty()) {
                val live = measureAnchors.filter { it.trackingState == TrackingState.TRACKING }
                pts = live.mapNotNull { m ->
                    val p = m.pose
                    ArMath.project(proj, viewM, p.tx(), p.ty(), p.tz(), width, height)?.let { ScreenPt(it.x, it.y) }
                }
                if (live.size == 2 && pts.size == 2) {
                    val p0 = live[0].pose; val p1 = live[1].pose
                    meters = ArMath.distance(p0.tx(), p0.ty(), p0.tz(), p1.tx(), p1.ty(), p1.tz())
                }
            }

            var guide: List<GuidePt> = emptyList()
            var chevrons: List<Chevron> = emptyList()
            if (tracking && mode == 6 && guideAnchors.isNotEmpty()) {
                guide = guideAnchors.mapIndexedNotNull { i, g ->
                    if (g.trackingState != TrackingState.TRACKING) null
                    else g.pose.let { p -> ArMath.project(proj, viewM, p.tx(), p.ty(), p.tz(), width, height)?.let { GuidePt(i, it.x, it.y) } }
                }
                chevrons = guideChevrons()
            }

            val info = ArInfo(
                tracking = tracking, planes = planes, placed = if (mode == 5) cardSeen else a != null, figure = figure,
                pts = pts, meters = meters, panels = panels, camBearing = bearing, light = light, occlusion = occl,
                cardSupported = cardOk, cardSeen = cardSeen, guide = guide, guideTotal = guideAnchors.size, chevrons = chevrons
            )
            if (info != lastInfo) { lastInfo = info; onInfo(info) }
        } catch (e: com.google.ar.core.exceptions.CameraNotAvailableException) {
            onInfo(ArInfo(message = "La caméra est utilisée par une autre application."))
        } catch (e: Exception) {
            // une image perdue ne doit jamais arrêter l'écran
        }
    }

    /** Flèches posées entre le repère précédent et le repère courant du guide. */
    private fun guideChevrons(): List<Chevron> {
        val step = guideStep
        if (step < 1 || step >= guideAnchors.size) return emptyList()
        val a = guideAnchors[step - 1]; val b = guideAnchors[step]
        if (a.trackingState != TrackingState.TRACKING || b.trackingState != TrackingState.TRACKING) return emptyList()
        val pa = a.pose; val pb = b.pose
        val world = ArMath.segmentPoints(ArMath.P3(pa.tx(), pa.ty(), pa.tz()), ArMath.P3(pb.tx(), pb.ty(), pb.tz()), 0.25f, 0.2f)
        val scr = world.mapNotNull { ArMath.project(proj, viewM, it.x, it.y, it.z, width, height) }
        if (scr.size < 2) return emptyList()
        return scr.mapIndexed { i, p ->
            val forward = i < scr.size - 1
            val q = if (forward) scr[i + 1] else scr[i - 1]
            val dx = if (forward) q.x - p.x else p.x - q.x
            val dy = if (forward) q.y - p.y else p.y - q.y
            val dist = sqrt(dx * dx + dy * dy)
            Chevron(p.x, p.y, Math.toDegrees(atan2(dy, dx).toDouble()).toFloat(), (dist * 0.45f).coerceIn(10f, 60f))
        }
    }

    /**
     * Cases de l'image où la profondeur lue par ARCore montre un objet réel plus proche que la figure.
     * Sur une grille grossière autour de la figure ; null si la profondeur n'est pas disponible à cet instant.
     */
    private fun occlusion(frame: Frame, fig: ArMath.Figure): OcclusionMask? {
        val cols = 18; val rows = 26
        val half = fig.heightPx * 0.32f
        val left = fig.centerX - half; val top = fig.bottomY - fig.heightPx
        val cw = (2f * half) / cols; val ch = fig.heightPx / rows
        val n = cols * rows
        val inp = FloatArray(n * 2); val out = FloatArray(n * 2)
        for (r in 0 until rows) for (c in 0 until cols) {
            val i = (r * cols + c) * 2
            inp[i] = left + (c + 0.5f) * cw; inp[i + 1] = top + (r + 0.5f) * ch
        }
        val img = try { frame.acquireDepthImage16Bits() } catch (e: NotYetAvailableException) { return null } catch (e: Exception) { return null }
        try {
            frame.transformCoordinates2d(Coordinates2d.VIEW, inp, Coordinates2d.IMAGE_NORMALIZED, out)
            val plane = img.planes[0]
            val buf = plane.buffer.order(ByteOrder.nativeOrder())
            val bits = BooleanArray(n)
            var any = false
            for (k in 0 until n) {
                val u = out[2 * k]; val v = out[2 * k + 1]
                if (u < 0f || u > 1f || v < 0f || v > 1f) continue
                val px = (u * (img.width - 1)).toInt(); val py = (v * (img.height - 1)).toInt()
                val off = py * plane.rowStride + px * plane.pixelStride
                if (off < 0 || off + 1 >= buf.limit()) continue
                val mm = buf.getShort(off).toInt() and 0x1FFF
                if (ArMath.isOccluded(mm, fig.distance)) { bits[k] = true; any = true }
            }
            return if (any) OcclusionMask(left, top, cw, ch, cols, rows, bits) else null
        } finally {
            img.close()
        }
    }

    private fun drawBackground() {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST); GLES20.glDepthMask(false)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texture)
        GLES20.glUseProgram(program)
        GLES20.glUniform1i(uTex, 0)
        quad.position(0); quadTex.position(0)
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 0, quad)
        GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT, false, 0, quadTex)
        GLES20.glEnableVertexAttribArray(aPos); GLES20.glEnableVertexAttribArray(aTex)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(aPos); GLES20.glDisableVertexAttribArray(aTex)
        GLES20.glDepthMask(true)
    }
}

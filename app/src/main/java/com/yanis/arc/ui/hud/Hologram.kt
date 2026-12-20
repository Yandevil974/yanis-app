package com.yanis.arc.ui.hud

import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.widget.ImageView
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yanis.arc.R
import com.yanis.arc.ui.theme.LocalYanis
import kotlin.math.cos
import kotlin.math.sin

/* ============================================================
   HOLOGRAMME EDITH — version PHOTO
   Ta photo (edith_model.webp) comme base, avec :
     - balancement 3D
     - coloration cyan/bleu Far From Home
     - trame CRT + balayage lumineux
     - réticules et anneaux orbitaux
     - crochets d'annotation vers les zones tactiles
     - scintillement holographique
   ============================================================ */

enum class BodyZone(val label: String, val module: String) {
    HEAD("CASQUE", "Y.A.N.I.S. — IA"),
    CHEST("RÉACTEUR", "ÉNERGIE"),
    ARM_R("BRAS DROIT", "COMMUNICATIONS"),
    ARM_L("BRAS GAUCHE", "SÉCURITÉ"),
    WAIST("CEINTURE", "S.H.I.E.L.D. — CENTRE DE COMMANDE"),
    LEG_R("JAMBE DROITE", "NAVIGATION"),
    LEG_L("JAMBE GAUCHE", "DÉPLACEMENTS"),
    BACK("DORSAL", "PERFORMANCE")
}

/**
 * Côté/position d'affichage du menu pour chaque zone, comme sur la photo Iron Man.
 * "align" = Alignment Compose ; paddingStart/End/Top/Bottom en dp.
 */
data class ZoneAnchor(
    val align: Alignment,
    val offsetStart: Int = 0,
    val offsetEnd: Int = 0,
    val offsetTop: Int = 0,
    val offsetBottom: Int = 0,
    val slideFrom: Int // -1 = slide from left, +1 = slide from right
)

fun anchorFor(z: BodyZone): ZoneAnchor = when (z) {
    // Casque : menu en HAUT À DROITE (comme le panneau "days" sur la photo)
    BodyZone.HEAD    -> ZoneAnchor(
        Alignment.TopEnd, offsetEnd = 18, offsetTop = 60, slideFrom = 1
    )
    // Réacteur : menu en HAUT À GAUCHE (à hauteur du torse)
    BodyZone.CHEST   -> ZoneAnchor(
        Alignment.TopStart, offsetStart = 78, offsetTop = 180, slideFrom = -1
    )
    // Bras droit : MILIEU À DROITE
    BodyZone.ARM_R   -> ZoneAnchor(
        Alignment.CenterEnd, offsetEnd = 18, slideFrom = 1
    )
    // Bras gauche : MILIEU À GAUCHE
    BodyZone.ARM_L   -> ZoneAnchor(
        Alignment.CenterStart, offsetStart = 78, slideFrom = -1
    )
    // Ceinture : S.H.I.E.L.D. dashboard PLEIN ÉCRAN (overlay central)
    BodyZone.WAIST   -> ZoneAnchor(
        Alignment.Center, slideFrom = 0
    )
    // Jambe droite : BAS À DROITE
    BodyZone.LEG_R   -> ZoneAnchor(
        Alignment.BottomEnd, offsetEnd = 18, offsetBottom = 60, slideFrom = 1
    )
    // Jambe gauche : BAS À GAUCHE
    BodyZone.LEG_L   -> ZoneAnchor(
        Alignment.BottomStart, offsetStart = 78, offsetBottom = 60, slideFrom = -1
    )
    // Dorsal : CENTRE À DROITE
    BodyZone.BACK    -> ZoneAnchor(
        Alignment.CenterEnd, offsetEnd = 18, offsetTop = 40, slideFrom = 1
    )
}
private val ZONES: List<Pair<BodyZone, Rect>> = listOf(
    BodyZone.HEAD to Rect(0.40f, 0.00f, 0.60f, 0.16f),
    BodyZone.CHEST to Rect(0.34f, 0.16f, 0.66f, 0.42f),
    BodyZone.ARM_R to Rect(0.64f, 0.18f, 0.95f, 0.50f),
    BodyZone.ARM_L to Rect(0.05f, 0.18f, 0.36f, 0.50f),
    BodyZone.WAIST to Rect(0.34f, 0.50f, 0.66f, 0.60f),
    BodyZone.LEG_R to Rect(0.50f, 0.55f, 0.70f, 1.00f),
    BodyZone.LEG_L to Rect(0.30f, 0.55f, 0.50f, 1.00f),
    BodyZone.BACK to Rect(0.34f, 0.40f, 0.66f, 0.57f)
)

@Composable
fun IronHologram(
    modifier: Modifier = Modifier,
    selected: BodyZone? = null,
    onZone: (BodyZone) -> Unit
) {
    val y = LocalYanis.current

    val spin by rememberInfiniteTransition(label = "holo").animateFloat(
        -7f, 7f,
        infiniteRepeatable(tween(9000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "spinv"
    )
    // Vie au repos : respiration et légère lévitation, sans modifier l'image
    // approuvée ni détacher les zones tactiles de l'armure.
    val idle = rememberInfiniteTransition(label = "yanis-idle")
    val idleBreath by idle.animateFloat(
        0f, 1f, infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "idle-breath"
    )
    val idleDrift by idle.animateFloat(
        -1f, 1f, infiniteRepeatable(tween(4000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "idle-drift"
    )
    val spinRing by rememberSpin(7000)
    val spinRingCw by rememberSpin(11000)
    val scan by rememberScan(3800)
    val glow by rememberBreathe(2800, .60f, 1f)
    val flicker by rememberInfiniteTransition(label = "fl").animateFloat(
        0.82f, 1f,
        infiniteRepeatable(keyframes {
            durationMillis = 3100
            1f at 0; 1f at 2600; 0.82f at 2660; 1f at 2720; 0.9f at 2800; 1f at 3100
        }), label = "flv"
    )

    Box(
        modifier
            .aspectRatio(0.62f)
            .graphicsLayer {
                val idlePose = HologramIdleMotion.pose(idleBreath, idleDrift)
                rotationY = spin
                cameraDistance = 12f * density
                scaleX = idlePose.scaleX
                scaleY = idlePose.scaleY
                translationY = idlePose.riseDp * density
            }
            .pointerInput(Unit) {
                detectTapGestures { p ->
                    val nx = p.x / size.width
                    val ny = p.y / size.height
                    ZONES.firstOrNull { (_, r) ->
                        nx >= r.left && nx <= r.right && ny >= r.top && ny <= r.bottom
                    }?.let { onZone(it.first) }
                }
            }
    ) {
        // ---- halo périphérique subtil (sans voile gris derrière l'armure noire) ----
        Canvas(Modifier.fillMaxSize()) {
            val W = size.width; val H = size.height
            drawCircle(
                Brush.radialGradient(
                    listOf(
                        Color.Transparent,
                        y.holo.copy(alpha = 0.10f * glow),
                        Color.Transparent
                    ),
                    center = Offset(W / 2f, H * 0.42f), radius = W * 0.92f
                ),
                radius = W.toFloat(), center = Offset(W / 2f, H / 2f), blendMode = BlendMode.Screen
            )
        }

        // La boucle vidéo validée reste réversible : en cas d'échec, le GIF
        // précédent, puis l'image d'origine, restent disponibles en repli.
        val lifecycleOwner = LocalLifecycleOwner.current
        var videoReady by remember { mutableStateOf(false) }
        val holoBitmap = ImageBitmap.imageResource(id = R.drawable.edith_model)
        if (!videoReady) {
            HologramGifFallback(holoBitmap, lifecycleOwner)
        }
        AndroidView(
            factory = { ctx -> HologramVideoView(ctx, lifecycleOwner) { videoReady = it } },
            modifier = Modifier.fillMaxSize().align(Alignment.Center)
        )

        // ---- overlay HUD (anneaux, réticules, balayage, annotations) ----
        Canvas(Modifier.fillMaxSize()) {
            val W = size.width; val H = size.height
            val wire = y.holo.copy(alpha = 0.92f * flicker)
            val hot = y.accent2
            val cx = W / 2f; val cy = H * 0.36f

            /* ---------- ANNEAUX DE RÉTICULE EXTÉRIEURS ---------- */
            rotate(spinRingCw) {
                drawArc(wire, 20f, 70f, false,
                    topLeft = Offset(W*0.02f, H*0.02f),
                    size = Size(W*0.96f, W*0.96f),
                    style = Stroke(u(1.6f), cap = StrokeCap.Round))
                drawArc(wire, 140f, 40f, false,
                    topLeft = Offset(W*0.02f, H*0.02f),
                    size = Size(W*0.96f, W*0.96f),
                    style = Stroke(u(1.6f), cap = StrokeCap.Round))
                drawArc(wire, 240f, 90f, false,
                    topLeft = Offset(W*0.02f, H*0.02f),
                    size = Size(W*0.96f, W*0.96f),
                    style = Stroke(u(1.6f), cap = StrokeCap.Round))
            }
            rotate(spinRing) {
                drawCircle(
                    wire.copy(alpha = .30f), radius = W * 0.42f, center = Offset(cx, cy),
                    style = Stroke(u(0.9f), pathEffect = PathEffect.dashPathEffect(floatArrayOf(u(3f), u(6f))))
                )
            }

            /* ---------- croissants de verrouillage 4 coins ---------- */
            val cornerLen = W * 0.08f
            val pad = W * 0.04f
            val cornerCol = hot.copy(alpha = .9f * flicker)
            fun corner(ox: Float, oy: Float, dx: Int, dy: Int) {
                drawLine(cornerCol, Offset(ox, oy), Offset(ox + dx*cornerLen, oy), u(2f))
                drawLine(cornerCol, Offset(ox, oy), Offset(ox, oy + dy*cornerLen), u(2f))
            }
            corner(pad, pad, 1, 1)
            corner(W-pad, pad, -1, 1)
            corner(pad, H-pad*1.3f, 1, -1)
            corner(W-pad, H-pad*1.3f, -1, -1)

            // Pas de réticule fixe sur le cœur : il se déplace dans les animations.

            /* ---------- surbrillance zone sélectionnée ---------- */
            selected?.let { sel ->
                ZONES.firstOrNull { it.first == sel }?.second?.let { r ->
                    val l = r.left*W; val t = r.top*H
                    val ww = (r.right-r.left)*W; val hh = (r.bottom-r.top)*H
                    drawRect(hot.copy(alpha=0.10f), topLeft=Offset(l,t), size=Size(ww,hh))
                    drawRect(hot.copy(alpha=0.65f), topLeft=Offset(l,t), size=Size(ww,hh),
                        style=Stroke(u(1f), pathEffect=PathEffect.dashPathEffect(floatArrayOf(u(6f), u(5f)))))
                }
            }

            /* ---------- BALAYAGE HOLOGRAPHIQUE (conservé et affiné v85) ---------- */
            val sy = H * scan
            drawRect(
                Brush.verticalGradient(
                    listOf(Color.Transparent, y.core.copy(alpha=.30f), y.holo.copy(alpha=.18f), Color.Transparent),
                    startY = sy-H*0.07f, endY = sy+H*0.07f
                ),
                topLeft = Offset(0f, sy-H*0.07f), size = Size(W, H*0.14f),
                blendMode = BlendMode.Screen
            )
            drawLine(
                y.core.copy(alpha = 0.48f * flicker),
                Offset(W * 0.06f, sy),
                Offset(W * 0.94f, sy),
                u(1.1f)
            )

            /* ---------- particules ---------- */
            val t = (System.currentTimeMillis() / 50f) % 360f
            for (i in 0 until 16) {
                val a = Math.toRadians((i*22 + t*(1+i%3)).toDouble())
                val rad = W*(0.30f + 0.02f*kotlin.math.sin((t+i*30)*0.05f))
                drawCircle(
                    y.holo.copy(alpha=.4f*flicker), radius=u(1.2f),
                    center = Offset(cx + rad*kotlin.math.cos(a).toFloat(),
                                    cy*0.95f + rad*0.55f*kotlin.math.sin(a).toFloat())
                )
            }

            /* ---------- lignes d'annotation vers chaque zone ---------- */
            ZONES.forEach { (z, r) ->
                val on = selected == z
                val c = if (on) hot else y.accent.copy(alpha=.28f)
                val toRight = (r.left+r.right)/2f > 0.5f
                val ay = (r.top+r.bottom)/2f
                val ax = (if (toRight) r.right else r.left)
                val ex = if (toRight) 0.985f else 0.015f
                val axPx = ax*W; val ayPx = ay*H
                val exPx = ex*W
                drawLine(c, Offset(axPx, ayPx), Offset(axPx + (if (toRight) W*0.04f else -W*0.04f), ayPx), if(on)u(1.4f) else u(0.9f))
                drawLine(c, Offset(axPx + (if (toRight) W*0.04f else -W*0.04f), ayPx), Offset(exPx, ayPx), if(on)u(1.4f) else u(0.9f))
                val bx = if (toRight) exPx-W*0.012f else exPx+W*0.012f
                drawLine(c, Offset(exPx, ayPx-H*0.014f), Offset(exPx, ayPx+H*0.014f), if(on)u(1.6f) else u(1f))
                drawLine(c, Offset(exPx, ayPx-H*0.014f), Offset(bx, ayPx-H*0.014f), if(on)u(1.6f) else u(1f))
                drawLine(c, Offset(exPx, ayPx+H*0.014f), Offset(bx, ayPx+H*0.014f), if(on)u(1.6f) else u(1f))
                if (on) drawCircle(hot, radius=u(2.6f), center=Offset(axPx, ayPx))
            }
        }
    }
}


/** Ancien hologramme animé conservé en repli si la vidéo locale échoue. */
@Composable
private fun HologramGifFallback(holoBitmap: ImageBitmap, lifecycleOwner: androidx.lifecycle.LifecycleOwner) {
    val context = LocalContext.current
    val animatedHologram = remember(context) {
        runCatching {
            ImageDecoder.decodeDrawable(
                ImageDecoder.createSource(context.resources, R.raw.hologramme_essai)
            ) as? AnimatedImageDrawable
        }.getOrNull()
    }
    DisposableEffect(animatedHologram, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                animatedHologram?.start()
            } else {
                animatedHologram?.stop()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) animatedHologram?.start()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            animatedHologram?.stop()
        }
    }
    if (animatedHologram != null) {
        AndroidView(
            factory = { ctx -> ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageDrawable(animatedHologram)
                contentDescription = "YANIS"
                isClickable = false
            } },
            modifier = Modifier.fillMaxSize()
        )
    } else {
        Image(
            bitmap = holoBitmap,
            contentDescription = "YANIS",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit,
            filterQuality = FilterQuality.High
        )
    }
}

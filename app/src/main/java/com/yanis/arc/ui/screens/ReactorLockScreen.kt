package com.yanis.arc.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanis.arc.BuildConfig
import com.yanis.arc.R
import com.yanis.arc.data.SystemSnapshot
import com.yanis.arc.data.WeatherNow
import com.yanis.arc.data.YanisNotif
import com.yanis.arc.ui.hud.isCoverDisplay
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/* ============================================================================
   v87 — ÉCRAN DE DÉMARRAGE / VERROUILLAGE « RÉACTEUR MARK VI HAUTE DÉFINITION »
   (Essai 1 validé par Yanis : cockpit mécanique 2048×1152 rendu vivant à 120 Hz)
     - Fond Ultra-HD (reactor_mark6_bg.webp + FilterQuality.High) nettoyé de tout
       filigrane et texte anglais.
     - Animations temps réel :
         • Anneaux dentés blancs/cyan et 3 arcs d'énergie contre-rotatifs
         • Cœur triangulaire inversé Mark VI pulsant + plasma Screen
         • Oscilloscope PROCESSEUR #1 (CPU #1) animé en direct
         • Faisceau radar rotatif verrouillé sur la mire gauche
         • Balayage laser cyan sur les silhouettes d'armure gauche & droite
         • Vraie météo française (°C), heure/date et communications en direct
     - Interaction conservée sur le CŒUR TRIANGULAIRE CENTRAL :
         • 1er toucher : VEILLE -> ÉVEIL (illumination + accélération + voix)
         • 2e toucher  : SPIN-UP (1080°) + FLASH -> ouverture de l'hologramme YANIS
     - Couronne des pavés courbes autour du réacteur interactive (lancement rapide).
     - En format Z Fold 5 déplié vertical (5:6), bandes cockpit Stark haute et basse
       assorties (comme le Centre de commande S.H.I.E.L.D.).
   ============================================================================ */

private val CY = Color(0xFF38C6F4)
private val CY_BRIGHT = Color(0xFFA8F2FF)
private val GOLD = Color(0xFFF5B841)
private val WH = Color(0xFFF2FAFF)
private val DIMC = Color(0xFF8BB0CC)
private val REDL = Color(0xFFFF3B4E)

private enum class LockState { SLEEP, AWAKE }

private data class RingActionSlot(
    val slot24: Int,
    val id: String,
    val label: String
)

private val RING_SLOTS: List<RingActionSlot> = listOf(
    RingActionSlot(22, "VOIX", "ÉCOUTE VOCALE YANIS"),
    RingActionSlot(23, "SHIELD", "CENTRE S.H.I.E.L.D."),
    RingActionSlot(0, "APPS", "TOUTES LES APPLICATIONS"),
    RingActionSlot(1, "COMMS", "COMMUNICATIONS"),
    RingActionSlot(4, "BRAVE", "NAVIGATEUR"),
    RingActionSlot(5, "SPOTIFY", "SPOTIFY"),
    RingActionSlot(6, "SUNO", "SUNO"),
    RingActionSlot(7, "RÉGLAGES", "CERVEAU DE YANIS"),
    RingActionSlot(10, "WHATSAPP", "WHATSAPP"),
    RingActionSlot(11, "MAPS", "NAVIGATION MAPS"),
    RingActionSlot(12, "CAMÉRA", "APPAREIL PHOTO"),
    RingActionSlot(13, "LAMPE", "TORCHE"),
    RingActionSlot(16, "MÉTÉO", "BULLETIN MÉTÉO"),
    RingActionSlot(17, "SPOTIFY", "MUSIQUE"),
    RingActionSlot(18, "SHIELD", "S.H.I.E.L.D."),
    RingActionSlot(19, "APPS", "TIROIR APPS")
)

@Composable
fun ReactorLockScreen(
    sys: SystemSnapshot,
    clock: Triple<String, String, String>,
    notifCount: Int,
    lastNotif: YanisNotif? = null,
    weather: WeatherNow? = null,
    lines: List<com.yanis.arc.data.IdleLines.Line> = emptyList(),
    onSay: (String) -> Unit = {},
    onRingAction: ((String) -> Unit)? = null,
    onUnlock: () -> Unit
) {
    var state by remember { mutableStateOf(LockState.SLEEP) }
    var unlocking by remember { mutableStateOf(false) }
    var activeSlot by remember { mutableIntStateOf(-1) }
    var toastText by remember { mutableStateOf("") }

    val wake = remember { Animatable(0.54f) }
    val spinBoost = remember { Animatable(0f) }
    val flash = remember { Animatable(0f) }
    val parX = remember { Animatable(0f) }
    val parY = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    // Courbe temps réel PROCESSEUR #1 (48 points animés)
    val cpuSamples = remember {
        mutableStateListOf<Float>().apply {
            for (i in 0 until 48) {
                add(0.32f + 0.18f * sin(i * 0.35f))
            }
        }
    }
    var cpuPhase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(state) {
        while (true) {
            delay(95)
            cpuPhase += 0.38f
            val base = if (state == LockState.AWAKE) 0.48f else 0.30f
            val next = (base + 0.22f * sin(cpuPhase) + (Random.nextFloat() - 0.45f) * 0.28f)
                .coerceIn(0.10f, 0.94f)
            if (cpuSamples.isNotEmpty()) cpuSamples.removeAt(0)
            cpuSamples.add(next)
        }
    }

    LaunchedEffect(activeSlot) {
        if (activeSlot >= 0) {
            delay(2400)
            activeSlot = -1
            toastText = ""
        }
    }

    /** Un seul appui sur le cœur ouvre YANIS, sans parler : son accueil suit aussitôt. */
    fun triggerCentralCore() {
        if (unlocking) return
        unlocking = true
        state = LockState.AWAKE
        scope.launch { wake.animateTo(1f, tween(420, easing = FastOutSlowInEasing)) }
        scope.launch { spinBoost.animateTo(1080f, tween(980, easing = FastOutSlowInEasing)) }
        scope.launch {
            delay(300)
            flash.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
            onUnlock()
        }
    }

    val cover = isCoverDisplay()
    val inf = rememberInfiniteTransition(label = "mark6")
    val rotTicks by inf.animateFloat(
        360f, 0f,
        infiniteRepeatable(tween(24_000, easing = LinearEasing)), label = "rt"
    )
    val rotArcs by inf.animateFloat(
        0f, 360f,
        infiniteRepeatable(tween(30_000, easing = LinearEasing)), label = "ra"
    )
    val radarDeg by inf.animateFloat(
        0f, 360f,
        infiniteRepeatable(tween(3_200, easing = LinearEasing)), label = "rd"
    )
    val laserScan by inf.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(3_400, easing = LinearEasing)), label = "ls"
    )
    val corePulse by inf.animateFloat(
        0.88f, 1.04f,
        infiniteRepeatable(tween(1_900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "cp"
    )
    val hintAlpha by inf.animateFloat(
        0.55f, 1f,
        infiniteRepeatable(tween(1_300, easing = LinearEasing), RepeatMode.Reverse),
        label = "ha"
    )

    // Écran externe (petit écran Fold fermé) : Réacteur Mark VI orbital (Image 1)
    if (cover) {
        CoverMark6Lock(
            sys = sys,
            clock = clock,
            notifCount = notifCount,
            weather = weather,
            unlocking = unlocking,
            wakeVal = wake.value,
            spinBoost = spinBoost.value,
            rotArcs = rotArcs,
            flashVal = flash.value,
            onCentralTap = ::triggerCentralCore
        )
        return
    }

    val res = androidx.compose.ui.platform.LocalContext.current.resources
    val reactorBg: ImageBitmap = remember { com.yanis.arc.ui.hud.ReactorPhoto.get(res) }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF02060B))
            .pointerInput(Unit) {
                detectDragGestures(
                    onDrag = { change, amt ->
                        change.consume()
                        val tx = (parX.value + amt.x * 0.28f).coerceIn(-36f, 36f)
                        val ty = (parY.value + amt.y * 0.28f).coerceIn(-36f, 36f)
                        scope.launch {
                            parX.snapTo(tx)
                            parY.snapTo(ty)
                        }
                    },
                    onDragEnd = {
                        scope.launch { parX.animateTo(0f, spring(dampingRatio = 0.58f)) }
                        scope.launch { parY.animateTo(0f, spring(dampingRatio = 0.58f)) }
                    }
                )
            }
    ) {
        val den = LocalDensity.current.density
        val maxW = constraints.maxWidth.toFloat()
        val maxH = constraints.maxHeight.toFloat()

        // Ratio exact 16:9 de la photo HD 2048×1152 (comme ShieldFullScreen)
        val scale = minOf(maxW / 2048f, maxH / 1152f)
        val pwPx = 2048f * scale
        val phPx = 1152f * scale
        val pwDp = (pwPx / den).dp
        val phDp = (phPx / den).dp
        val bandPx = ((maxH - phPx) / 2f).coerceAtLeast(0f)
        val bandDp = (bandPx / den).dp
        val hasBands = bandPx > 72f * den

        // =====================================================================
        // BANDES COCKPIT HAUTE & BASSE (Z Fold 5 déplié en portrait 5:6)
        // =====================================================================
        if (hasBands) {
            TopCockpitBand(
                sys = sys,
                clock = clock,
                notifCount = notifCount,
                lastNotif = lastNotif,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(bandDp)
            )
            BottomCockpitBand(
                toastText = toastText,
                lines = lines.take(((bandDp.value - 64f) / 42f).toInt().coerceIn(0, 3)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(bandDp)
            )
        }

        // =====================================================================
        // COCKPIT CENTRAL ULTRA-HD 16:9 (ESSAI 1 HAUTE DÉFINITION + 120 HZ)
        // =====================================================================
        Box(
            Modifier
                .size(pwDp, phDp)
                .align(Alignment.Center)
                .offset {
                    IntOffset(
                        (parX.value * 0.45f).roundToInt(),
                        (parY.value * 0.45f).roundToInt()
                    )
                }
                .pointerInput(unlocking, state) {
                    detectTapGestures { pos ->
                        if (unlocking) return@detectTapGestures
                        val cx = size.width * 0.5000f
                        val cy = size.height * 0.5234f
                        val rMax = size.height * 0.445f
                        val dx = pos.x - cx
                        val dy = pos.y - cy
                        val dist = hypot(dx, dy)

                        // 1) CŒUR TRIANGULAIRE CENTRAL -> Réveil puis Ouverture
                        if (dist <= rMax * 0.52f) {
                            triggerCentralCore()
                            return@detectTapGestures
                        }

                        // 2) COURONNE DES PAVÉS COURBES AUTOUR DU RÉACTEUR
                        if (dist in (rMax * 0.54f)..(rMax * 0.82f)) {
                            var deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat() + 90f
                            if (deg < 0f) deg += 360f
                            val slot24 = ((deg / 15f).toInt()) % 24
                            activeSlot = slot24
                            if (state == LockState.SLEEP) {
                                state = LockState.AWAKE
                                scope.launch { wake.animateTo(1f, tween(700)) }
                            }
                            val mapped = RING_SLOTS.firstOrNull { it.slot24 == slot24 }
                            if (mapped != null) {
                                toastText = "◈ ${mapped.label}"
                                if (onRingAction != null) {
                                    onRingAction(mapped.id)
                                } else {
                                    onSay(mapped.label)
                                }
                            } else {
                                toastText = "◈ MODULE RÉACTEUR ACTIF"
                            }
                            return@detectTapGestures
                        }

                        // 3) Boutons VEILLE / OUVRIR en bas à droite de la plaque
                        if (pos.y >= size.height * 0.93f && pos.x >= size.width * 0.78f) {
                            if (pos.x < size.width * 0.855f) {
                                state = LockState.SLEEP
                                scope.launch { wake.animateTo(0.54f, tween(600)) }
                                onSay("Mode veille.")
                            } else {
                                triggerCentralCore()
                            }
                        }
                    }
                }
        ) {
            // 1. Image maître Ultra-HD 2048×1152 avec filtrage haute qualité
            Image(
                bitmap = reactorBg,
                contentDescription = "Cockpit Réacteur YANIS",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.FillBounds,
                filterQuality = FilterQuality.High
            )

            // 2. Surcouche vectorielle vivante 120 Hz (radar, CPU #1, laser, anneaux, cœur Mark VI)
            val wakeNow = wake.value
            val boostNow = spinBoost.value
            val speedK = 0.42f + 0.58f * wakeNow

            Canvas(Modifier.fillMaxSize()) {
                val W = size.width
                val H = size.height
                val u = H / 768f

                // Voile de veille progressif quand le réacteur est au repos
                if (wakeNow < 0.99f) {
                    drawRect(
                        Color(0xFF02060C).copy(alpha = (1f - wakeNow) * 0.52f),
                        size = size
                    )
                }

                // ---- A. Oscilloscope PROCESSEUR #1 (CPU #1) en temps réel ----
                val cx0 = W * 0.671f
                val cx1 = W * 0.826f
                val cy0 = H * 0.072f
                val cy1 = H * 0.131f
                if (cpuSamples.size >= 2) {
                    val fillPath = Path().apply {
                        moveTo(cx0, cy1)
                        cpuSamples.forEachIndexed { idx, v ->
                            val gx = cx0 + (idx.toFloat() / (cpuSamples.size - 1)) * (cx1 - cx0)
                            val gy = cy1 - v * (cy1 - cy0)
                            lineTo(gx, gy)
                        }
                        lineTo(cx1, cy1)
                        close()
                    }
                    drawPath(
                        fillPath,
                        Brush.verticalGradient(
                            listOf(
                                Color(0xFF4BD4FF).copy(alpha = 0.72f),
                                Color(0xFF125CA8).copy(alpha = 0.18f)
                            ),
                            startY = cy0, endY = cy1
                        )
                    )
                    for (idx in 0 until cpuSamples.size - 1) {
                        val xA = cx0 + (idx.toFloat() / (cpuSamples.size - 1)) * (cx1 - cx0)
                        val yA = cy1 - cpuSamples[idx] * (cy1 - cy0)
                        val xB = cx0 + ((idx + 1).toFloat() / (cpuSamples.size - 1)) * (cx1 - cx0)
                        val yB = cy1 - cpuSamples[idx + 1] * (cy1 - cy0)
                        drawLine(CY_BRIGHT, Offset(xA, yA), Offset(xB, yB), strokeWidth = 1.6f * u)
                    }
                }

                // ---- B. Faisceau Radar rotatif verrouillé sur la mire gauche ----
                val rx = W * 0.2130f
                val ry = H * 0.2904f
                val rr = W * 0.044f
                drawArc(
                    brush = Brush.radialGradient(
                        listOf(CY_BRIGHT.copy(alpha = 0.50f), CY.copy(alpha = 0.10f)),
                        center = Offset(rx, ry),
                        radius = rr
                    ),
                    startAngle = radarDeg - 34f,
                    sweepAngle = 34f,
                    useCenter = true,
                    topLeft = Offset(rx - rr, ry - rr),
                    size = Size(rr * 2f, rr * 2f)
                )
                val radRad = Math.toRadians(radarDeg.toDouble())
                drawLine(
                    WH.copy(alpha = 0.92f),
                    Offset(rx, ry),
                    Offset(rx + cos(radRad).toFloat() * rr, ry + sin(radRad).toFloat() * rr),
                    strokeWidth = 1.8f * u
                )

                // ---- C. Balayage laser cyan sur les silhouettes d'armure gauche & droite ----
                val syLeft = H * (0.38f + 0.33f * laserScan)
                drawRect(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, CY_BRIGHT.copy(alpha = 0.38f), Color.Transparent),
                        startY = syLeft - 9f * u, endY = syLeft + 9f * u
                    ),
                    topLeft = Offset(W * 0.155f, syLeft - 9f * u),
                    size = Size(W * 0.090f, 18f * u)
                )
                drawLine(
                    WH.copy(alpha = 0.78f),
                    Offset(W * 0.155f, syLeft),
                    Offset(W * 0.245f, syLeft),
                    strokeWidth = 1.2f * u
                )

                val rightScan = (laserScan + 0.5f) % 1f
                val syRight = H * (0.19f + 0.33f * rightScan)
                drawRect(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, CY_BRIGHT.copy(alpha = 0.34f), Color.Transparent),
                        startY = syRight - 9f * u, endY = syRight + 9f * u
                    ),
                    topLeft = Offset(W * 0.785f, syRight - 9f * u),
                    size = Size(W * 0.195f, 18f * u)
                )
                drawLine(
                    WH.copy(alpha = 0.72f),
                    Offset(W * 0.785f, syRight),
                    Offset(W * 0.980f, syRight),
                    strokeWidth = 1.2f * u
                )

                // ---- D. GRAND RÉACTEUR MARK VI TRIANGULAIRE AU CENTRE ----
                val rCx = W * 0.5000f
                val rCy = H * 0.5234f
                val R = H * 0.445f
                val center = Offset(rCx, rCy)

                // 1) Couronne dentée blanche/cyan contre-rotative (72 graduations)
                rotate(rotTicks * speedK - boostNow * 0.75f, pivot = center) {
                    for (k in 0 until 72) {
                        val a = Math.toRadians((k * 5.0))
                        val maj = k % 6 == 0
                        val r1 = R * (if (maj) 0.465f else 0.476f)
                        val r2 = R * (if (maj) 0.536f else 0.512f)
                        val col = if (maj) {
                            WH.copy(alpha = (0.45f + 0.55f * wakeNow))
                        } else {
                            CY.copy(alpha = (0.28f + 0.48f * wakeNow))
                        }
                        drawLine(
                            col,
                            Offset(rCx + cos(a).toFloat() * r1, rCy + sin(a).toFloat() * r1),
                            Offset(rCx + cos(a).toFloat() * r2, rCy + sin(a).toFloat() * r2),
                            strokeWidth = (if (maj) 2.2f else 1.0f) * u
                        )
                    }
                }

                // 2) 3 grands arcs d'énergie cyan rotatifs externes
                val rOuterArc = R * 0.86f
                rotate(rotArcs * speedK + boostNow * 0.45f, pivot = center) {
                    for (k in 0 until 3) {
                        drawArc(
                            color = CY.copy(alpha = 0.38f + 0.52f * wakeNow),
                            startAngle = k * 120f,
                            sweepAngle = 52f,
                            useCenter = false,
                            topLeft = Offset(rCx - rOuterArc, rCy - rOuterArc),
                            size = Size(rOuterArc * 2f, rOuterArc * 2f),
                            style = Stroke(width = 2.8f * u, cap = StrokeCap.Round)
                        )
                    }
                }

                // 3) Surbrillance du pavé courbe touché
                if (activeSlot in 0..23) {
                    val startDeg = -90f + activeSlot * 15f + 0.8f
                    val sweepDeg = 13.4f
                    val rOutSeg = R * 0.725f
                    val rInSeg = R * 0.56f
                    val segPath = Path().apply {
                        arcTo(
                            Rect(rCx - rOutSeg, rCy - rOutSeg, rCx + rOutSeg, rCy + rOutSeg),
                            startDeg, sweepDeg, forceMoveTo = true
                        )
                        arcTo(
                            Rect(rCx - rInSeg, rCy - rInSeg, rCx + rInSeg, rCy + rInSeg),
                            startDeg + sweepDeg, -sweepDeg, forceMoveTo = false
                        )
                        close()
                    }
                    drawPath(segPath, CY.copy(alpha = 0.36f))
                    drawPath(segPath, WH, style = Stroke(width = 2.0f * u))
                }

                // 4) Halo plasma + Triangle équilatéral inversé Mark VI pulsant au centre
                rotate(boostNow, pivot = center) {
                    val auraR = R * 0.42f * corePulse
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(
                                Color.White.copy(alpha = (0.32f + 0.46f * wakeNow)),
                                CY_BRIGHT.copy(alpha = (0.18f + 0.32f * wakeNow)),
                                Color.Transparent
                            ),
                            center = center,
                            radius = auraR
                        ),
                        radius = auraR,
                        center = center,
                        blendMode = BlendMode.Screen
                    )

                    val yOff = R * 0.02f
                    val triRad = R * 0.285f * corePulse
                    val triPath = Path().apply {
                        val angles = doubleArrayOf(-Math.PI / 6.0, Math.PI / 2.0, 7.0 * Math.PI / 6.0)
                        angles.forEachIndexed { idx, a ->
                            val px = rCx + cos(a).toFloat() * triRad
                            val py = rCy + sin(a).toFloat() * triRad + yOff
                            if (idx == 0) moveTo(px, py) else lineTo(px, py)
                        }
                        close()
                    }
                    drawPath(
                        triPath,
                        color = Color.White.copy(alpha = 0.55f + 0.45f * wakeNow),
                        style = Stroke(width = 3.0f * u)
                    )
                }
            }

            // 3. Textes français haute netteté positionnés sur les zones nettoyées du cockpit
            val fontScale = (phPx / den) / 420f

            // Bandeau supérieur de télémétrie (quand pas déjà affiché dans la bande haute portrait)
            if (!hasBands) {
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = ((phPx * 0.010f) / den).dp)
                ) {
                    BasicText(
                        "YANIS EN LIGNE  ·  BAT ${sys.batteryPct}%  ·  ${clock.second}  ·  $notifCount COMMS",
                        style = lockMono(WH, (10.5f * fontScale).coerceIn(9f, 15f).sp)
                    )
                }
            } else {
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = ((phPx * 0.011f) / den).dp)
                ) {
                    BasicText(
                        "NIVEAU D'ÉNERGIE À ${sys.batteryPct} %  —  SYSTÈMES STABLES",
                        style = lockMono(CY_BRIGHT, (10f * fontScale).coerceIn(8.5f, 14f).sp)
                    )
                }
            }

            // Heure (avec secondes) & Date en direct incrustées dans la couronne du réacteur Mark VI
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(top = ((phPx * 0.264f) / den).dp),
                contentAlignment = Alignment.TopCenter
            ) {
                BasicText(
                    clock.second,
                    style = lockMono(WH, (9.0f * fontScale).coerceIn(7.5f, 12.5f).sp)
                )
            }
            val shortDate = remember(clock.third) {
                val parts = clock.third.split(" ")
                if (parts.size >= 3) {
                    val m = parts[2].uppercase()
                    val mShort = when {
                        m.startsWith("JAN") -> "JAN"
                        m.startsWith("FÉV") || m.startsWith("FEV") -> "FÉV"
                        m.startsWith("MAR") -> "MARS"
                        m.startsWith("AVR") -> "AVR"
                        m.startsWith("MAI") -> "MAI"
                        m.startsWith("JUIN") -> "JUIN"
                        m.startsWith("JUIL") -> "JUIL"
                        m.startsWith("AOÛ") || m.startsWith("AOU") -> "AOÛT"
                        m.startsWith("SEP") -> "SEPT"
                        m.startsWith("OCT") -> "OCT"
                        m.startsWith("NOV") -> "NOV"
                        m.startsWith("DÉC") || m.startsWith("DEC") -> "DÉC"
                        else -> m.take(3)
                    }
                    "${parts[1]} $mShort"
                } else clock.third.take(7)
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(top = ((phPx * 0.742f) / den).dp),
                contentAlignment = Alignment.TopCenter
            ) {
                BasicText(
                    shortDate,
                    style = lockMono(CY_BRIGHT, (9f * fontScale).coerceIn(7.5f, 12.5f).sp)
                )
            }

            // Colonne Météo française en direct à droite (remplace "Redlands, CO 35°F")
            Column(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(
                        start = ((pwPx * 0.725f) / den).dp,
                        top = ((phPx * 0.246f) / den).dp
                    )
            ) {
                val city = (weather?.city ?: "LE TAMPON").uppercase()
                val temp = weather?.tempC ?: 24
                val cond = weather?.condition ?: "Éclaircies"
                val hum = weather?.humidity ?: 68
                val wind = weather?.windKmh ?: 12

                BasicText(city, style = lockMono(CY, (9.5f * fontScale).coerceIn(8f, 13f).sp), maxLines = 1)
                BasicText("${temp}°C", style = lockMono(WH, (19f * fontScale).coerceIn(14f, 26f).sp), maxLines = 1)
                BasicText(cond, style = lockMono(CY_BRIGHT, (9f * fontScale).coerceIn(7.5f, 12f).sp), maxLines = 1)
                BasicText("Hum : $hum %", style = lockMono(DIMC, (8.2f * fontScale).coerceIn(7f, 11f).sp), maxLines = 1)
                BasicText("Vent: $wind km/h", style = lockMono(DIMC, (8.2f * fontScale).coerceIn(7f, 11f).sp), maxLines = 1)

                val fc = weather?.forecast?.take(2).orEmpty()
                if (fc.isNotEmpty()) {
                    Spacer(Modifier.height(((phPx * 0.12f) / den).dp))
                    fc.forEach { f ->
                        BasicText(
                            f.day.uppercase(),
                            style = lockMono(CY, (8.5f * fontScale).coerceIn(7f, 11.5f).sp),
                            maxLines = 1
                        )
                        BasicText(
                            "${f.max}° / ${f.min}°C",
                            style = lockMono(WH, (9f * fontScale).coerceIn(7.5f, 12f).sp),
                            maxLines = 1
                        )
                        Spacer(Modifier.height(3.dp))
                    }
                }
            }

            // En paysage 16:9 : aucune consigne écrite permanente (uniquement retour bref si pavé touché)
            if (!hasBands && toastText.isNotBlank()) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = ((phPx * 0.015f) / den).dp)
                        .background(Color(0xFF040B13).copy(alpha = 0.88f), RoundedCornerShape(3.dp))
                        .padding(horizontal = 14.dp, vertical = 3.dp)
                ) {
                    BasicText(
                        toastText,
                        style = lockMono(
                            CY_BRIGHT,
                            (10.5f * fontScale).coerceIn(9f, 14f).sp,
                            align = TextAlign.Center
                        )
                    )
                }
            }

            // Libellés français VEILLE / OUVRIR en bas à droite du châssis
            Row(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(
                        end = ((pwPx * 0.088f) / den).dp,
                        bottom = ((phPx * 0.008f) / den).dp
                    ),
                horizontalArrangement = Arrangement.spacedBy(((pwPx * 0.024f) / den).dp)
            ) {
                BasicText("VEILLE", style = lockMono(DIMC, (8.5f * fontScale).coerceIn(7.5f, 11.5f).sp))
                BasicText("OUVRIR", style = lockMono(CY_BRIGHT, (8.5f * fontScale).coerceIn(7.5f, 11.5f).sp))
            }
        }

        // Flash blanc-cyan à l'ouverture vers l'hologramme YANIS
        if (flash.value > 0.001f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0xFFC8F4FF).copy(alpha = flash.value * 0.90f))
            )
        }
    }
}

/* ============================================================================
   BANDES COCKPIT HAUTE & BASSE (pour Z Fold 5 déplié en vertical 5:6)
   ============================================================================ */

@Composable
private fun TopCockpitBand(
    sys: SystemSnapshot,
    clock: Triple<String, String, String>,
    notifCount: Int,
    lastNotif: YanisNotif?,
    modifier: Modifier = Modifier
) {
    Box(
        modifier
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0A131E), Color(0xFF040910), Color(0xFF02060B))
                )
            )
            .padding(horizontal = 22.dp, vertical = 12.dp)
    ) {
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicText("◈ YANIS — EN LIGNE", style = lockMono(CY, 11.5.sp))
                Spacer(Modifier.weight(1f))
                BasicText(
                    "BAT ${sys.batteryPct} %${if (sys.charging) " ⚡" else ""}  ·  ${sys.network} ${"▮".repeat(sys.signalBars.coerceAtLeast(1))}",
                    style = lockMono(DIMC, 10.5.sp)
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                BasicText(
                    clock.second,
                    style = TextStyle(
                        color = WH,
                        fontSize = 46.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.sp
                    ),
                    maxLines = 1
                )
                Spacer(Modifier.height(2.dp))
                BasicText(clock.third.uppercase(), style = lockMono(CY_BRIGHT, 12.sp))
                if (notifCount > 0) {
                    Spacer(Modifier.height(5.dp))
                    BasicText(
                        "$notifCount COMMUNICATION${if (notifCount > 1) "S" else ""} EN ATTENTE",
                        style = lockMono(REDL, 10.5.sp)
                    )
                    if (lastNotif != null) {
                        Spacer(Modifier.height(2.dp))
                        BasicText(
                            "DERNIÈRE : ${lastNotif.appLabel.uppercase()} — ${lastNotif.title}",
                            style = lockMono(DIMC, 9.5.sp),
                            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(CY.copy(alpha = 0.32f))
            )
        }
    }
}

/** Prochain rendez-vous, séance du jour, atelier : à lire seulement, rien à toucher. */
@Composable
private fun IdleLineList(lines: List<com.yanis.arc.data.IdleLines.Line>) {
    Column(Modifier.fillMaxWidth(0.72f)) {
        lines.forEachIndexed { i, line ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(CY.copy(alpha = 0.18f)))
            Row(Modifier.fillMaxWidth().height(41.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = androidx.compose.ui.res.painterResource(
                        when (line.kind) {
                            com.yanis.arc.data.IdleLines.Kind.AGENDA -> R.drawable.ic_line_agenda
                            com.yanis.arc.data.IdleLines.Kind.SPORT -> R.drawable.ic_line_sport
                            com.yanis.arc.data.IdleLines.Kind.ATELIER -> R.drawable.ic_line_atelier
                        }
                    ),
                    contentDescription = null,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column {
                    BasicText(line.label, style = lockMono(CY, 9.5.sp), maxLines = 1)
                    BasicText(
                        line.text, style = lockMono(WH, 13.sp), maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomCockpitBand(
    toastText: String,
    lines: List<com.yanis.arc.data.IdleLines.Line>,
    modifier: Modifier = Modifier
) {
    Box(
        modifier
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF02060B), Color(0xFF050C15), Color(0xFF0B1522))
                )
            )
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(CY.copy(alpha = 0.32f))
            )

            if (lines.isNotEmpty()) IdleLineList(lines)

            // Aucune consigne écrite permanente (l'audio guide l'ouverture)
            if (toastText.isNotBlank()) {
                BasicText(
                    toastText,
                    style = lockMono(CY_BRIGHT, 12.sp, align = TextAlign.Center)
                )
            } else {
                Spacer(Modifier.height(1.dp))
            }

            BasicText(
                "BUILD v${BuildConfig.VERSION_NAME}  ·  MARK VI HD  ·  GLISSER : PARALLAXE",
                style = lockMono(DIMC.copy(alpha = 0.8f), 9.sp)
            )
        }
    }
}

/* ============================================================================
   ÉCRAN EXTERNE PLIÉ (Petit écran Cover Display) : Réacteur Mark VI Orbital (Image 1)
   ============================================================================ */

@Composable
private fun CoverMark6Lock(
    sys: SystemSnapshot,
    clock: Triple<String, String, String>,
    notifCount: Int,
    weather: WeatherNow?,
    unlocking: Boolean,
    wakeVal: Float,
    spinBoost: Float,
    rotArcs: Float,
    flashVal: Float,
    onCentralTap: () -> Unit
) {
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF030A12))
    ) {
        val rSize = minOf(maxWidth * 0.84f, maxHeight * 0.44f)
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // En-tête épuré : état + heure HH:mm + météo
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    BasicText("◈ YANIS", style = lockMono(CY, 11.sp))
                    Spacer(Modifier.weight(1f))
                    BasicText(
                        "BAT ${sys.batteryPct}%${if (sys.charging) " ⚡" else ""}",
                        style = lockMono(DIMC, 10.5.sp)
                    )
                }
                Spacer(Modifier.height(12.dp))
                BasicText(
                    clock.second,
                    style = TextStyle(
                        color = WH,
                        fontSize = 40.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.5.sp
                    ),
                    maxLines = 1
                )
                Spacer(Modifier.height(2.dp))
                BasicText(clock.third.uppercase(), style = lockMono(CY_BRIGHT, 11.sp))
                if (weather != null) {
                    Spacer(Modifier.height(4.dp))
                    BasicText(
                        "${weather.tempC}°C · ${weather.city.uppercase()}",
                        style = lockMono(DIMC, 10.sp)
                    )
                }
                if (notifCount > 0) {
                    Spacer(Modifier.height(4.dp))
                    BasicText("$notifCount COMMS EN ATTENTE", style = lockMono(REDL, 10.sp))
                }
            }

            // Réacteur Mark VI Orbital exact de la 1re image (vivant en continu)
            Box(
                Modifier
                    .size(rSize)
                    .clickable(enabled = !unlocking) { onCentralTap() },
                contentAlignment = Alignment.Center
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    drawMark6OrbitalReactor(
                        t = 1f,
                        continuousDeg = rotArcs,
                        coreBoostDeg = spinBoost,
                        wakeFactor = wakeVal
                    )
                }
            }

            // Signature YANIS OS identique à la 1re image (sans consignes écrites)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                BasicText("YANIS OS", style = lockMono(DIMC, 11.sp, TextAlign.Center))
                Spacer(Modifier.height(3.dp))
                BasicText("MODULES YANIS .......... OK", style = lockMono(DIMC.copy(alpha = 0.65f), 9.5.sp, TextAlign.Center))
                BasicText("CAPTEURS & COMMS ............. OK", style = lockMono(DIMC.copy(alpha = 0.65f), 9.5.sp, TextAlign.Center))
                Spacer(Modifier.height(4.dp))
                BasicText("SYSTEM ONLINE — YANIS", style = lockMono(CY, 11.sp, TextAlign.Center))
                BasicText("BUILD v${BuildConfig.VERSION_NAME}", style = lockMono(DIMC.copy(alpha = 0.8f), 9.5.sp, TextAlign.Center))
            }
        }

        if (flashVal > 0.001f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0xFFC8F4FF).copy(alpha = flashVal * 0.90f))
            )
        }
    }
}

private fun lockMono(
    color: Color,
    size: TextUnit,
    align: TextAlign = TextAlign.Start
) = TextStyle(
    color = color,
    fontSize = size,
    fontFamily = FontFamily.Monospace,
    fontWeight = FontWeight.Bold,
    letterSpacing = 1.1.sp,
    textAlign = align
)

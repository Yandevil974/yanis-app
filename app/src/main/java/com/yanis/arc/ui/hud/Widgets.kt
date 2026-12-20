package com.yanis.arc.ui.hud

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanis.arc.EdithApp
import com.yanis.arc.EdithApps
import com.yanis.arc.data.MusicNow
import com.yanis.arc.data.SystemSnapshot
import com.yanis.arc.data.WeatherNow
import com.yanis.arc.listInstalledApps
import com.yanis.arc.ui.theme.LocalYanis
import com.yanis.arc.ui.theme.YanisType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

/** Grand cadran à droite. */
@Composable
fun BigDial(sys: SystemSnapshot, music: MusicNow, weather: WeatherNow, notifCount: Int) {
    val y = LocalYanis.current
    val spinSlow by rememberSpin(30_000)
    val spinFast by rememberSpin(6_000)

    Canvas(Modifier.aspectRatio(1f).fillMaxSize()) {
        val R = size.minDimension / 2f
        val cx = center.x; val cy = center.y
        for (i in 0..3) {
            drawCircle(y.holo.copy(alpha = 0.35f - i * 0.06f), radius = R * (1f - i * 0.10f), style = Stroke(u(1.4f)))
        }
        rotate(spinSlow) { drawTickRing(0.92f, 72, 0.03f, y.holo.copy(alpha = .55f), 1.3f) }
        drawArc(y.holo.copy(alpha = .85f), -100f, 280f, false,
            topLeft = Offset(cx-R*.78f, cy-R*.78f), size = Size(R*1.56f, R*1.56f),
            style = Stroke(u(4f), cap = StrokeCap.Round))
        val sweepB = 260f * (sys.batteryPct / 100f)
        drawArc(y.accent2.copy(alpha = .85f), -100f, sweepB, false,
            topLeft = Offset(cx-R*.78f, cy-R*.78f), size = Size(R*1.56f, R*1.56f),
            style = Stroke(u(4f), cap = StrokeCap.Round))
        rotate(spinFast) {
            listOf(-90f, 60f, 180f).forEach { st ->
                drawLine(y.alert, Offset(cx, cy),
                    Offset(cx + R*0.55f*kotlin.math.cos(Math.toRadians(st.toDouble())).toFloat(),
                           cy + R*0.55f*kotlin.math.sin(Math.toRadians(st.toDouble())).toFloat()), u(2f))
            }
        }
        drawCircle(y.bg0, radius = R*.22f)
        drawCircle(y.holo.copy(alpha = .6f), radius = R*.22f, style = Stroke(u(2f)))
        drawCircle(y.core, radius = R*.08f)
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            BasicText("FLIGHT", style = YanisType.labelSm.copy(color = y.holo, letterSpacing = 2.sp))
            BasicText("${sys.batteryPct}%", style = YanisType.dataLg.copy(color = y.ink, fontSize = 18.sp))
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BasicText("N", style = YanisType.labelSm.copy(color = y.alert))
                BasicText("S", style = YanisType.labelSm.copy(color = y.holo))
            }
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val R = size.minDimension/2f*0.98f; val cx = center.x; val cy = center.y
        val days = listOf("LUN","MAR","MER","JEU","VEN","SAM","DIM")
        days.forEachIndexed { i, _ ->
            val ang = Math.toRadians((-90 + i*360.0/7))
            drawCircle(y.holo.copy(alpha = .25f), radius = u(6f),
                center = Offset(cx+R*cos(ang).toFloat(), cy+R*sin(ang).toFloat()))
        }
    }
}

/** Jauge verticale. */
@Composable
fun VerticalGauge(label: String, value: Float, color: Color) {
    val y = LocalYanis.current
    val v = value.coerceIn(0f, 1f)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        BasicText(label, style = YanisType.labelSm.copy(color = y.inkDim))
        Spacer(Modifier.height(3.dp))
        Box(
            Modifier.width(18.dp).height(120.dp)
                .border(1.dp, y.holo.copy(.3f)).background(y.bg2.copy(.4f))
        ) {
            Box(Modifier.fillMaxWidth().fillMaxHeight(v).align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(color, color.copy(alpha=.4f)))))
        }
        Spacer(Modifier.height(3.dp))
        BasicText("${(v*100).toInt()}%", style = YanisType.labelSm.copy(color = color))
    }
}

/**
 * Menu d'applications pour une zone. Se referme au bout de 10s.
 * Long-press sur une icône → liste de TOUTES les applis installées pour la remplacer.
 */
@Composable
fun AppMenu(zone: BodyZone, onApp: (EdithApp) -> Unit, onClose: () -> Unit) {
    val y = LocalYanis.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs: SharedPreferences = remember { ctx.getSharedPreferences("yanis_apps", Context.MODE_PRIVATE) }

    var apps by remember(zone.name) {
        // Charger les overrides sauvegardés
        val defaults = EdithApps.forZone(zone)
        val saved = defaults.mapIndexed { i, a ->
            val pkg = prefs.getString("${zone.name}_$i", null)
            val lbl = prefs.getString("${zone.name}_${i}_label", null)
            val emo = prefs.getString("${zone.name}_${i}_emoji", null)
            // v39 : entrée NEUTRE — l'override n'hérite PLUS de l'intent
            // ni des keywords du slot par défaut. Bug : une appli assignée
            // sur l'ancien slot « Paramètres » ouvrait les réglages Android.
            if (pkg != null) EdithApp(
                label = lbl ?: a.label,
                emoji = emo ?: a.emoji,
                packages = listOf(pkg)
            ) else a
        }
        mutableStateOf(saved)
    }
    var pickForIndex by remember { mutableStateOf<Int?>(null) }
    var countdown by remember { mutableStateOf(10) }

    LaunchedEffect(zone) { countdown = 10; while (countdown>0) { delay(1000); countdown-- } }

    // Popup "choisir une appli"
    if (pickForIndex != null) {
        val idx = pickForIndex!!
        val allApps = remember { listInstalledApps(ctx) }
        Box(Modifier
            .width(280.dp).height(360.dp)
            .background(y.bg2.copy(.97f), RoundedCornerShape(4.dp))
            .border(1.dp, y.holo, RoundedCornerShape(4.dp))
            .padding(8.dp)
        ) {
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    BasicText("◈ CHOISIR UNE APPLI", style = YanisType.label.copy(color = y.holo))
                    BasicText("✕",
                        Modifier.clickable { pickForIndex = null },
                        style = YanisType.label.copy(color = y.alert))
                }
                Spacer(Modifier.height(6.dp))
                BasicText("Reste appuyé longtemps sur une appli pour l'assigner à cet emplacement.",
                    style = YanisType.labelSm.copy(color = y.inkDim))
                Spacer(Modifier.height(6.dp))
                Column(Modifier.verticalScroll(rememberScrollState()).weight(1f)) {
                    allApps.forEach { a ->
                        Box(Modifier.fillMaxWidth()
                            .clickable {
                                // Sauvegarder l'override
                                prefs.edit()
                                    .putString("${zone.name}_$idx", a.packages.first())
                                    .putString("${zone.name}_${idx}_label", a.label)
                                    .putString("${zone.name}_${idx}_emoji", a.emoji)
                                    .apply()
                                apps = apps.mapIndexed { i, existing ->
                                    if (i == idx) a.copy(color = 0xFF00E5FF) else existing
                                }
                                pickForIndex = null
                            }
                            .padding(vertical = 6.dp, horizontal = 4.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                // v14 : icône EDITH au lieu du vieux symbole texte "▸"
                                EdithIcon(glyph = glyphFor(a), modifier = Modifier.size(18.dp), accent = accentFor(a))
                                BasicText(a.label, style = YanisType.labelSm.copy(color = y.ink))
                            }
                        }
                    }
                }
            }
        }
    } else {
        Column(
            Modifier.width(276.dp)
                .background(Brush.verticalGradient(listOf(y.bg2.copy(.94f), y.bg0.copy(.88f))),
                    RoundedCornerShape(topStart = 12.dp, bottomEnd = 12.dp))
                .border(1.dp, y.holo.copy(.55f), RoundedCornerShape(topStart = 12.dp, bottomEnd = 12.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                BasicText("◈ ${zone.module}", style = YanisType.label.copy(color = y.holo), maxLines = 1)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BasicText("$countdown s", style = YanisType.labelSm.copy(color = y.inkFaint))
                    BasicText("✕",
                        Modifier.clickable(onClick = onClose),
                        style = YanisType.label.copy(color = y.alert))
                }
            }
            BasicText(zone.label, style = YanisType.labelSm.copy(color = y.inkFaint))
            Box(Modifier.fillMaxWidth().height(2.dp).background(y.holo.copy(.10f))) {
                Box(Modifier.fillMaxWidth(countdown/10f).height(2.dp).background(y.holo.copy(.6f)))
            }
            Spacer(Modifier.height(2.dp))
            apps.chunked(2).forEachIndexed { rowIdx, row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEachIndexed { colIdx, app ->
                        val i = rowIdx*2 + colIdx
                        Box(
                            Modifier.weight(1f)
                                .background(y.bg1.copy(.8f), RoundedCornerShape(2.dp))
                                .border(1.dp, Color(app.color).copy(alpha=.6f), RoundedCornerShape(2.dp))
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onLongPress = { pickForIndex = i },
                                        onTap = { onApp(app) }
                                    )
                                }
                                .padding(horizontal = 5.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                EdithIcon(glyph = glyphFor(app), modifier = Modifier.size(20.dp), accent = accentFor(app))
                                BasicText(app.label, style = YanisType.labelSm.copy(color = y.ink, fontSize = 9.5.sp), maxLines = 1)
                            }
                        }
                    }
                }
            }
            BasicText(
                "▸ Appuie brièvement = lancer l'appli.\n▸ Reste appuyé longtemps = changer l'appli pour tes propres applis installées.",
                style = YanisType.labelSm.copy(color = y.inkFaint, fontSize = 8.sp)
            )
        }
    }
}

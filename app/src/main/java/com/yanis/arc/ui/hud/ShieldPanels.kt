package com.yanis.arc.ui.hud

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanis.arc.data.MusicNow
import com.yanis.arc.data.SystemSnapshot
import com.yanis.arc.data.WeatherNow
import com.yanis.arc.ui.theme.LocalYanis
import com.yanis.arc.ui.theme.YanisType
import kotlin.math.roundToInt

/**
 * Dashboard SHIELD identique à la photo Iron Man :
 *  - Logo SHIELD en haut à gauche
 *  - Panneau RAM USAGE en haut à gauche (barres noires/rouges)
 *  - Panneau DISK STATUS / AUX FAN / DOWNLOAD sous les jauges
 *  - Dock d'applications en bas
 *  - Panneau météo en bas à gauche
 *  - Module musique en bas à droite
 */
/** v32 — plaque à coins chanfreinés (même esprit HUD que la plaque météo du dashboard). */
class TechPlate(val cutDp: Float) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(
        size: androidx.compose.ui.geometry.Size,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        density: androidx.compose.ui.unit.Density
    ): androidx.compose.ui.graphics.Outline {
        val k = with(density) { cutDp.dp.toPx() }
        val p = Path()
        p.moveTo(k, 0f); p.lineTo(size.width - k, 0f); p.lineTo(size.width, k)
        p.lineTo(size.width, size.height - k); p.lineTo(size.width - k, size.height)
        p.lineTo(k, size.height); p.lineTo(0f, size.height - k); p.lineTo(0f, k); p.close()
        return Outline.Generic(p)
    }
}

@Composable
fun ShieldLogo() {
    val y = LocalYanis.current
    val breathe by rememberBreathe()
    Box(contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(48.dp)) {
            val R = size.minDimension/2f
            drawCircle(y.holo.copy(alpha = .15f + breathe*.10f), R)
            drawCircle(y.holo.copy(alpha = .7f), R, style = Stroke(u(1.5f)))
            drawCircle(y.alert.copy(alpha = .8f), R*.6f, style = Stroke(u(1.5f)))
            drawLine(y.holo, center.copy(x=0f), center.copy(x=size.width), u(1.2f))
            drawLine(y.holo, center.copy(y=0f), center.copy(y=size.height), u(1.2f))
        }
        BasicText("S", style = TextStyle(color = y.alert, fontSize = 14.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold))
    }
}

@Composable
fun RamPanel(sys: SystemSnapshot) {
    val y = LocalYanis.current
    val seg = 8
    val used = (sys.ramFrac * seg).roundToInt().coerceIn(0, seg)
    Box(
        Modifier.width(122.dp)
            .background(
                Brush.verticalGradient(listOf(y.bg2.copy(.92f), y.bg1.copy(.78f))),
                TechPlate(9f)
            )
            .border(1.dp, y.holo.copy(.5f), TechPlate(9f))
            .padding(7.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            BasicText("RAM USAGE", style = YanisType.labelSm.copy(color = y.holo), maxLines = 1)
            Spacer(Modifier.height(2.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                for (i in 0 until seg/2) {
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        repeat(seg/2) { j ->
                            val idx = i*(seg/2) + j
                            val usedB = idx < used
                            val color = if (usedB) {
                                if (idx >= seg-2) y.alert else y.holo
                            } else y.inkFaint.copy(.15f)
                            Box(Modifier.weight(1f).height(6.dp).background(color))
                        }
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
            BasicText("${(sys.ramFrac*100).toInt()}%", style = YanisType.labelSm.copy(color = y.holo))
        }
    }
}

@Composable
fun SystemBars(sys: SystemSnapshot) {
    val y = LocalYanis.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.width(126.dp)
            .background(
                Brush.verticalGradient(listOf(y.bg2.copy(.92f), y.bg1.copy(.78f))),
                TechPlate(9f)
            )
            .border(1.dp, y.holo.copy(.5f), TechPlate(9f))
            .padding(7.dp)
    ) {
        BasicText("SYSTEM STATUS", style = YanisType.labelSm.copy(color = y.holo), maxLines = 1)
        Spacer(Modifier.height(1.dp))
        val low = sys.batteryPct <= 20
        BasicText("BATTERIE", style = YanisType.labelSm.copy(color = y.ink), maxLines = 1)
        BasicText("${sys.batteryPct} %", style = YanisType.label.copy(color = if (low) y.alert else y.holo, fontSize = 20.sp), maxLines = 1)
        Box(Modifier.fillMaxWidth().height(4.dp).background(y.inkFaint.copy(.15f))) {
            Box(Modifier.fillMaxWidth((sys.batteryPct / 100f).coerceIn(0f, 1f)).fillMaxHeight().background(if (low) y.alert else y.holo))
        }
        StatusRow("DISK", 0.38f, y.holo)
        StatusRow("CPU", (sys.ramFrac*1.2f).coerceAtMost(1f), y.accent2)
        StatusRow("TEMP", (sys.tempC/50f).coerceIn(0f, 1f), y.alert)
        StatusRow("NET", if (sys.network != "--") 0.75f else 0.1f, y.core)
    }
}

@Composable
private fun StatusRow(label: String, v: Float, color: Color) {
    val y = LocalYanis.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        BasicText(label, style = YanisType.labelSm.copy(color = y.inkDim, fontSize = 9.sp))
        Box(Modifier.weight(1f).height(5.dp).background(y.inkFaint.copy(.15f))) {
            Box(Modifier.fillMaxWidth(v.coerceIn(0f, 1f)).fillMaxHeight().background(color))
        }
    }
}

@Composable
fun WeatherPanel(w: WeatherNow) {
    val y = LocalYanis.current
    Box(
        Modifier.width(148.dp)
            .background(
                Brush.verticalGradient(listOf(y.bg2.copy(.92f), y.bg1.copy(.78f))),
                TechPlate(11f)
            )
            .border(1.dp, y.holo.copy(.5f), TechPlate(11f))
            .padding(8.dp)
    ) {
        Column {
            BasicText("MÉTÉO", style = YanisType.labelSm.copy(color = y.holo))
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicText("☀", style = TextStyle(fontSize = 24.sp, color = y.accent2))
                Column {
                    BasicText("${w.tempC}°", style = YanisType.dataLg.copy(color = y.ink, fontSize = 22.sp))
                    BasicText(w.city.take(11).uppercase(), style = YanisType.labelSm.copy(color = y.inkDim, fontSize = 9.sp), maxLines = 1)
                }
            }
            BasicText("VENT ${w.windKmh} KM/H · HUM ${w.humidity}%",
                style = YanisType.labelSm.copy(color = y.inkFaint, fontSize = 8.5.sp, letterSpacing = 0.4.sp),
                maxLines = 1)
        }
    }
}

@Composable
fun MusicPanel(m: MusicNow) {
    val y = LocalYanis.current
    val progress by rememberInfiniteTransition("p").animateFloat(
        0f, 1f, infiniteRepeatable(tween(8000), RepeatMode.Restart), label = "mp"
    )
    Box(
        Modifier.width(156.dp)
            .background(
                Brush.verticalGradient(listOf(y.bg2.copy(.92f), y.bg1.copy(.78f))),
                TechPlate(11f)
            )
            .border(1.dp, y.holo.copy(.5f), TechPlate(11f))
            .padding(8.dp)
    ) {
        Column {
            BasicText("♪ ${if (m.active) "LECTURE" else "ATTENTE"}", style = YanisType.labelSm.copy(color = y.holo), maxLines = 1)
            Spacer(Modifier.height(2.dp))
            BasicText(m.title.take(15).uppercase(), style = YanisType.label.copy(color = y.ink, fontSize = 11.sp), maxLines = 1)
            BasicText(m.artist.take(15).uppercase(), style = YanisType.labelSm.copy(color = y.inkDim, fontSize = 9.5.sp), maxLines = 1)
            Spacer(Modifier.height(4.dp))
            Box(Modifier.fillMaxWidth().height(2.dp).background(y.inkFaint.copy(.15f))) {
                Box(Modifier.fillMaxWidth(if (m.active) progress else 0f).fillMaxHeight().background(y.holo))
            }
        }
    }
}

/** Dock d'applications en bas (Pictures, Music, Desktop, etc.) */
@Composable
fun DockBar(ctx: android.content.Context, onApp: (com.yanis.arc.EdithApp) -> Unit) {
    val y = LocalYanis.current
    val items = listOf(
        "🖼" to com.yanis.arc.EdithApp("GALERIE", "🖼", listOf("com.sec.android.gallery3d", "com.google.android.apps.photos")),
        "🎵" to com.yanis.arc.EdithApp("MUSIC", "🎵", listOf("com.spotify.music", "com.google.android.apps.youtube.music", "com.sec.android.app.music")),
        "📁" to com.yanis.arc.EdithApp("FICHIERS", "📁", listOf("com.sec.android.app.myfiles", "com.google.android.files")),
        "📷" to com.yanis.arc.EdithApp("CAMÉRA", "📷", listOf("com.sec.android.app.camera")),
        "🔍" to com.yanis.arc.EdithApp("RECHERCHE", "🔍", listOf("com.google.android.googlequicksearchbox"))
    )
    Row(
        Modifier
            .background(y.bg2.copy(.9f), RoundedCornerShape(4.dp))
            .border(1.dp, y.alert.copy(.5f), RoundedCornerShape(4.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items.forEach { (_, app) ->
            Box(
                Modifier.width(40.dp).height(40.dp)
                    .background(y.bg1.copy(.7f))
                    .border(1.dp, y.holo.copy(.3f))
                    .clickable { onApp(app) },
                contentAlignment = Alignment.Center
            ) {
                // v15 : glyphe EDITH dessiné au trait (plus d'emoji natif)
                EdithIcon(glyph = glyphFor(app), modifier = Modifier.size(28.dp), accent = accentFor(app))
            }
        }
    }
}

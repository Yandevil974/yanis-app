package com.yanis.arc.ui.hud

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanis.arc.data.Atelier
import com.yanis.arc.data.Atelier.Step
import kotlinx.coroutines.delay

private val blue = Color(0xFF6CC9EE)
private val orange = Color(0xFFEF9F27)
private val green = Color(0xFF5DCAA5)
private val red = Color(0xFFF87171)

private fun tint(p: Atelier.Project) = when {
    p.running -> blue
    p.waiting -> orange
    p.step == Step.FAILED -> red
    else -> green
}

/** Point qui bat pendant le travail, fixe sinon. */
@Composable
private fun Dot(p: Atelier.Project) {
    val beat = if (p.running) rememberInfiniteTransition(label = "projet").animateFloat(1f, .25f,
        infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "point").value else 1f
    Box(Modifier.size(9.dp).alpha(beat).background(tint(p), CircleShape))
}

/** Voyant : « Claude code », « Maquette à valider », « Prêt »… Il informe, rien à toucher. */
@Composable
private fun Beacon(p: Atelier.Project) {
    Row(Modifier.background(Color.Black.copy(alpha = .6f), RoundedCornerShape(50)).border(1.dp, tint(p), RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Dot(p)
        BasicText(Atelier.label(p), style = TextStyle(color = Color(0xFFC8F0FF), fontSize = 14.sp))
    }
}

/** Écran de la tâche en cours : voyant, appli, demande et étapes. Aucune discussion affichée. */
@Composable
fun ProjectPanel(p: Atelier.Project, modifier: Modifier = Modifier) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(p.issue) { while (true) { now = System.currentTimeMillis(); delay(15_000) } }
    val at = when (p.step) {
        Step.SENT -> 0
        Step.CODING, Step.QUESTION, Step.MOCKUP, Step.FAILED -> 1
        Step.BUILDING -> 2
        Step.READY, Step.DONE -> 4
    }
    val steps = if (p.keeping) listOf("Demande envoyée", "Enregistrement", "Version gardée") else listOf("Demande envoyée", "Claude code", "Fabrication de l'APK", "Prêt")
    val note = when (p.step) {
        Step.SENT, Step.CODING, Step.BUILDING -> Atelier.minutes(p, now).let { if (it < 1) "Depuis moins d'une minute" else "Depuis $it min" }
        Step.QUESTION -> "Réponds à voix haute"
        Step.MOCKUP -> "Dis oui, ou ce que tu veux changer"
        Step.READY -> if (p.version.isEmpty()) "APK disponible" else "Version ${p.version}"
        Step.DONE -> ""
        Step.FAILED -> "Demande « qu'est-ce qui bloque ? »"
    }
    Column(modifier.widthIn(max = 420.dp).padding(horizontal = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Beacon(p)
        Column(Modifier.padding(top = 14.dp).fillMaxWidth().background(Color.Black.copy(alpha = .6f), RoundedCornerShape(14.dp))
            .border(1.dp, Color(0xFF23435A), RoundedCornerShape(14.dp)).padding(horizontal = 16.dp, vertical = 12.dp)) {
            BasicText(p.app, style = TextStyle(color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium))
            BasicText(p.request, Modifier.padding(top = 2.dp, bottom = 6.dp), style = TextStyle(color = Color(0xFFB9C4CC), fontSize = 13.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            steps.forEachIndexed { i, name ->
                Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val c = if (i < at) green else if (i == at) tint(p) else Color(0xFF66757F)
                    Box(Modifier.size(11.dp).border(1.5.dp, c, CircleShape).then(if (i <= at) Modifier.background(c, CircleShape) else Modifier))
                    BasicText(name, style = TextStyle(color = if (i <= at) Color(0xFFE8F4FB) else Color(0xFF8A99A3), fontSize = 14.sp))
                }
            }
            if (note.isNotEmpty()) BasicText(note, Modifier.padding(top = 4.dp), style = TextStyle(color = Color(0xFF9FB0BB), fontSize = 12.sp))
        }
    }
}

/** Maquette envoyée par l'atelier, à la place du cœur. */
@Composable
fun ProjectMock(p: Atelier.Project, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val image = remember(p.issue) {
        runCatching {
            val path = Atelier.mockFile(ctx).path
            val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(path, o)
            o.inSampleSize = maxOf(1, maxOf(o.outWidth, o.outHeight) / 1600); o.inJustDecodeBounds = false
            android.graphics.BitmapFactory.decodeFile(path, o)?.asImageBitmap()
        }.getOrNull()
    }
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        if (image != null) Image(image, "Maquette proposée", Modifier.fillMaxSize().padding(12.dp), contentScale = ContentScale.Fit)
    }
}

/** Projet masqué ou conversation fermée : une petite pastille, tant qu'il y a quelque chose à suivre. */
@Composable
fun ProjectPill(p: Atelier.Project, modifier: Modifier = Modifier) {
    Row(modifier.background(Color.Black.copy(alpha = .65f), RoundedCornerShape(50)).border(1.dp, tint(p), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Dot(p)
        BasicText("${p.app.removePrefix("Yanis ")} · ${Atelier.label(p).lowercase()}", style = TextStyle(color = Color.White, fontSize = 11.sp), maxLines = 1)
    }
}

package com.yanis.arc.analysis

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.yanis.arc.control.HandisportBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val BG = Color(0xFF05090D)
private val CYAN = Color(0xFF7FE3FF)
private val INK = Color(0xFFE6F6FD)
private val DIM = Color(0xFF7FA6B8)
private val CARD = Color(0xFF0D1820)
private val AMBER = Color(0xFFFFB84D)

private fun st(size: Int) = TextStyle(fontFamily = FontFamily.Monospace, fontSize = size.sp)

/** Ce qui est affiché après une analyse. */
private data class Shown(
    val title: String, val unit: String, val analysis: Analysis?,
    val findings: List<PhoneFinding>, val spoken: String, val higherIsBetter: Boolean?
)

@Composable
private fun Btn(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.border(BorderStroke(1.dp, CYAN), RoundedCornerShape(4.dp)).clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) { Text(label, style = st(12), color = CYAN) }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.border(BorderStroke(1.dp, if (selected) CYAN else Color(0xFF2A3A45)), RoundedCornerShape(4.dp))
            .clickable { onClick() }.padding(horizontal = 10.dp, vertical = 8.dp)
    ) { Text(label, style = st(11), color = if (selected) CYAN else DIM) }
}

@Composable
private fun Metric(label: String, value: String, sub: String, modifier: Modifier = Modifier) {
    Column(modifier.background(CARD, RoundedCornerShape(6.dp)).padding(12.dp)) {
        Text(label, style = st(11), color = DIM)
        Text(value, style = st(20), color = INK)
        if (sub.isNotBlank()) Text(sub, style = st(10), color = DIM)
    }
}

/**
 * Analyse de données poussée, version 1 : une photo de tableau, les relevés Yanis Handisport, les mesures du téléphone.
 * Tout est calculé dans le téléphone ; chaque chiffre garde sa source et les limites sont dites.
 */
@Composable
fun AnalysisScreen(onSpeak: (String) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(0) }
    var shown by remember { mutableStateOf<Shown?>(null) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var showDetail by remember { mutableStateOf(false) }
    var rawLines by remember { mutableStateOf<List<String>>(emptyList()) }
    var athletes by remember { mutableStateOf<List<AthleteSeries>?>(null) }
    var chosenAthlete by remember { mutableStateOf<AthleteSeries?>(null) }
    var photoUri by remember { mutableStateOf<Uri?>(null) }

    fun reset() { shown = null; message = ""; showDetail = false; rawLines = emptyList() }

    fun runPhoto(uri: Uri) {
        busy = true; message = "Lecture de la photo…"
        recognizeRows(ctx, uri) { rows ->
            busy = false
            if (rows == null || rows.isEmpty()) {
                message = "Je n'ai pas réussi à lire cette photo. Essaie avec plus de lumière, en cadrant bien le tableau."
                shown = null
            } else {
                val parsed = DataAnalysis.parseLines(rows)
                val a = DataAnalysis.analyze(parsed.readings, parsed.unreadable, ordered = false)
                rawLines = rows
                message = ""
                shown = Shown("Photo du tableau", "", a, emptyList(), DataAnalysis.spoken("Photo du tableau", "", a), null)
            }
        }
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) { reset(); runPhoto(uri) } }
    val take = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = photoUri
        if (ok && u != null) { reset(); runPhoto(u) } else message = "Aucune photo prise."
    }
    fun launchCamera() {
        try {
            val dir = File(ctx.cacheDir, "analysis").apply { mkdirs() }
            val f = File(dir, "tableau.jpg")
            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
            photoUri = uri
            take.launch(uri)
        } catch (e: Exception) {
            message = "Impossible d'ouvrir l'appareil photo. Utilise « Choisir une photo »."
        }
    }
    val askCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCamera() else message = "L'appareil photo est refusé : utilise « Choisir une photo »."
    }

    fun measurePhone() {
        reset()
        val m = PhoneAnalysis.measure(ctx)
        val f = PhoneAnalysis.judge(m)
        shown = Shown("Téléphone", "", null, f, PhoneAnalysis.spoken(f), null)
        if (f.isEmpty()) message = "Je n'ai pas pu lire les mesures du téléphone."
    }

    LaunchedEffect(tab) {
        reset()
        if (tab == 1 && athletes == null) {
            busy = true
            val json = withContext(Dispatchers.IO) { HandisportBridge.series(ctx) }
            busy = false
            val list = json?.let { HandisportSeries.parse(it) }
            if (list == null) message = "Je n'arrive pas à lire Yanis Handisport. Vérifie qu'elle est installée, puis rouvre cet écran."
            else if (list.isEmpty()) message = "Aucun relevé enregistré dans Yanis Handisport pour l'instant."
            athletes = list
        }
        if (tab == 2) measurePhone()
    }

    Column(Modifier.fillMaxSize().background(BG).statusBarsPadding().padding(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("YANIS · ANALYSE DE DONNÉES", style = st(12), color = CYAN)
            Btn("FERMER", onClose)
        }
        Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("PHOTO", tab == 0) { tab = 0 }
            Chip("HANDISPORT", tab == 1) { tab = 1 }
            Chip("TÉLÉPHONE", tab == 2) { tab = 2 }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (tab) {
                0 -> {
                    Text("Photographie un tableau de chiffres : je lis les lignes, je calcule, et je te dis ce que je n'ai pas pu lire.", style = st(12), color = INK)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Btn("PRENDRE UNE PHOTO", {
                            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) launchCamera()
                            else askCamera.launch(Manifest.permission.CAMERA)
                        })
                        Btn("CHOISIR UNE PHOTO", { pick.launch("image/*") })
                    }
                }
                1 -> {
                    val list = athletes
                    if (list != null && list.isNotEmpty()) {
                        Text("Choisis un sportif, puis une discipline.", style = st(12), color = INK)
                        list.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pair.forEach { a -> Chip(a.name, chosenAthlete?.id == a.id) { chosenAthlete = a; shown = null; showDetail = false } }
                            }
                        }
                        chosenAthlete?.let { a ->
                            a.disciplines.chunked(2).forEach { pair ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    pair.forEach { d ->
                                        Chip("${d.name} (${d.points.size})", false) {
                                            val an = DataAnalysis.analyze(HandisportSeries.readings(d), emptyList(), ordered = true)
                                            val title = "${a.name}, ${d.name}"
                                            shown = Shown(title, d.unit, an, emptyList(), DataAnalysis.spoken(title, d.unit, an), d.higherIsBetter)
                                            showDetail = false
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                else -> {
                    Text("Mesures prises maintenant sur le téléphone.", style = st(12), color = INK)
                    Btn("MESURER DE NOUVEAU", { measurePhone() })
                }
            }

            if (busy) Text("Un instant…", style = st(12), color = DIM)
            if (message.isNotBlank()) Text(message, style = st(12), color = AMBER)

            val s = shown
            if (s != null) {
                if (s.analysis != null) AnalysisCard(s, rawLines, showDetail)
                if (s.findings.isNotEmpty()) PhoneCard(s.findings)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (s.analysis?.stats != null) Btn(if (showDetail) "MASQUER LE DÉTAIL" else "VÉRIFIER LES CHIFFRES", { showDetail = !showDetail })
                    Btn("LIRE À VOIX HAUTE", { onSpeak(s.spoken); onClose() })
                }
            }
        }
    }
}

@Composable
private fun AnalysisCard(s: Shown, rawLines: List<String>, showDetail: Boolean) {
    val a = s.analysis ?: return
    val unit = if (s.unit.isBlank()) "" else " ${s.unit}"
    Text(s.title, style = st(13), color = CYAN)
    if (a.readings.isNotEmpty() || a.unreadable.isNotEmpty()) {
        Column(Modifier.fillMaxWidth().background(CARD, RoundedCornerShape(6.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Ce que j'ai lu", style = st(11), color = DIM)
            a.readings.forEach { r ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${r.source} · ${r.label}", style = st(12), color = INK, modifier = Modifier.weight(1f))
                    Text(DataAnalysis.fmt(r.value) + unit, style = st(12), color = INK)
                }
            }
            a.unreadable.forEach { u ->
                Text("${u.source} · illisible", style = st(12), color = AMBER)
            }
        }
    }
    val st0 = a.stats
    if (st0 != null) {
        val maxLabel = when (s.higherIsBetter) { true -> "Meilleur"; else -> "Maximum" }
        val minLabel = when (s.higherIsBetter) { false -> "Meilleur"; else -> "Minimum" }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Metric("Moyenne", DataAnalysis.fmt(st0.mean) + unit, "${st0.count} valeur${if (st0.count > 1) "s" else ""} lue${if (st0.count > 1) "s" else ""}", Modifier.weight(1f))
            Metric("Médiane", DataAnalysis.fmt(st0.median) + unit, "", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Metric(maxLabel, DataAnalysis.fmt(st0.max) + unit, "Source : ${st0.maxSource}", Modifier.weight(1f))
            Metric(minLabel, DataAnalysis.fmt(st0.min) + unit, "Source : ${st0.minSource}", Modifier.weight(1f))
        }
        a.trend?.let { t ->
            val txt = when (t.direction) {
                TrendDirection.UP -> "Tendance à la hausse : ${DataAnalysis.fmt(t.firstHalfMean)} puis ${DataAnalysis.fmt(t.secondHalfMean)}$unit (début puis fin)."
                TrendDirection.DOWN -> "Tendance à la baisse : ${DataAnalysis.fmt(t.firstHalfMean)} puis ${DataAnalysis.fmt(t.secondHalfMean)}$unit (début puis fin)."
                TrendDirection.FLAT -> "Pas de changement net entre le début et la fin."
            }
            Text(txt, style = st(12), color = INK)
        }
    }
    if (a.notes.isNotEmpty()) {
        Column(Modifier.fillMaxWidth().background(CARD, RoundedCornerShape(6.dp)).border(BorderStroke(1.dp, AMBER), RoundedCornerShape(6.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            a.notes.forEach { Text(it, style = st(12), color = AMBER) }
        }
    }
    if (showDetail && st0 != null) {
        Column(Modifier.fillMaxWidth().background(CARD, RoundedCornerShape(6.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Vérification", style = st(11), color = DIM)
            val sum = a.readings.sumOf { it.value }
            Text("Somme : " + a.readings.joinToString(" + ") { DataAnalysis.fmt(it.value) } + " = " + DataAnalysis.fmt(sum), style = st(12), color = INK)
            Text("Moyenne : ${DataAnalysis.fmt(sum)} ÷ ${st0.count} = ${DataAnalysis.fmt(st0.mean)}", style = st(12), color = INK)
            st0.stdDev?.let { Text("Écart-type : ${DataAnalysis.fmt(it)}", style = st(12), color = INK) }
            if (rawLines.isNotEmpty()) {
                Text("Texte lu sur la photo :", style = st(11), color = DIM)
                rawLines.take(40).forEach { Text(it, style = st(11), color = DIM) }
            }
        }
    }
}

@Composable
private fun PhoneCard(findings: List<PhoneFinding>) {
    Column(Modifier.fillMaxWidth().background(CARD, RoundedCornerShape(6.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        findings.forEach { f ->
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(f.label, style = st(12), color = INK)
                    Text(f.value, style = st(12), color = if (f.warn) AMBER else CYAN)
                }
                Text(f.comment + "  · source : " + f.source, style = st(10), color = if (f.warn) AMBER else DIM)
            }
        }
        Text(PhoneAnalysis.LIMIT, style = st(11), color = AMBER)
    }
}

/** Lecture du texte de la photo dans le téléphone ; remet le résultat (lignes de tableau) sur le fil principal. */
private fun recognizeRows(ctx: Context, uri: Uri, onDone: (List<String>?) -> Unit) {
    try {
        val image = InputImage.fromFilePath(ctx, uri)
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        recognizer.process(image)
            .addOnSuccessListener { text ->
                val pieces = text.textBlocks.flatMap { it.lines }.mapNotNull { line ->
                    line.boundingBox?.let { b -> OcrPiece(line.text, b.left, b.top, b.bottom) }
                }
                recognizer.close()
                onDone(OcrRows.group(pieces))
            }
            .addOnFailureListener { recognizer.close(); onDone(null) }
    } catch (e: Exception) {
        onDone(null)
    }
}

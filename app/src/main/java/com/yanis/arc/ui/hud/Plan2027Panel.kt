package com.yanis.arc.ui.hud

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanis.arc.data.Plan2027
import com.yanis.arc.data.Plan2027Store
import com.yanis.arc.ui.theme.LocalYanis
import com.yanis.arc.ui.theme.YanisType
import java.time.LocalDate

/** Petite case « MON 2027 » à côté de la météo. Elle se lit, elle ne se touche pas : on demande à la voix. */
@Composable
fun Plan2027Box() {
    val y = LocalYanis.current
    val s by Plan2027Store.state.collectAsState()
    val today = LocalDate.now()
    Column(
        Modifier.width(128.dp)
            .background(y.bg2.copy(.9f), TechPlate(11f))
            .border(1.dp, y.holo.copy(.5f), TechPlate(11f))
            .padding(8.dp)
    ) {
        BasicText("■ MON 2027", style = YanisType.labelSm.copy(color = y.holo), maxLines = 1)
        if (!s.started) {
            BasicText("DIS « ON PRÉPARE 2027 »", style = YanisType.labelSm.copy(color = y.inkDim, fontSize = 9.sp), maxLines = 2)
        } else {
            val (done, planned) = Plan2027.sport(s, today)
            BasicText("${s.log(today).percent} %", style = YanisType.label.copy(color = y.accent2, fontSize = 20.sp), maxLines = 1)
            val next = s.blocksOf(today.dayOfWeek.value).firstOrNull()
            BasicText(next?.let { "${it.time} ${it.title}".uppercase() } ?: "SÉANCES $done/$planned",
                style = YanisType.labelSm.copy(color = y.inkDim, fontSize = 9.sp), maxLines = 1)
        }
    }
}

@Composable
private fun Head(text: String) {
    val y = LocalYanis.current
    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).background(y.alert))
        Spacer(Modifier.width(7.dp))
        BasicText(text, style = YanisType.labelSm.copy(color = y.holo))
    }
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun Line(left: String, right: String = "", ratio: Float? = null) {
    val y = LocalYanis.current
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(Modifier.fillMaxWidth()) {
            BasicText(left, Modifier.weight(1f), style = YanisType.label.copy(color = y.ink))
            if (right.isNotEmpty()) BasicText(right, Modifier.padding(start = 8.dp), style = YanisType.label.copy(color = y.accent2))
        }
        if (ratio != null) Box(Modifier.fillMaxWidth().padding(top = 3.dp).height(3.dp).background(y.holo.copy(.15f))) {
            Box(Modifier.fillMaxWidth(ratio.coerceIn(0f, 1f)).fillMaxHeight().background(y.holo))
        }
    }
}

/** Le panneau prend la place du grand décor ; l'heure reste en haut, YANIS en bas. « Ferme » ou un appui le retire. */
@Composable
fun Plan2027Panel(view: String, modifier: Modifier = Modifier) {
    val y = LocalYanis.current
    val s by Plan2027Store.state.collectAsState()
    val today = LocalDate.now()
    BackHandler { Plan2027Store.view.value = null }
    Box(
        modifier.background(y.bg0).pointerInput(Unit) { detectTapGestures { Plan2027Store.view.value = null } },
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            Modifier.padding(horizontal = 14.dp).widthIn(max = 520.dp).fillMaxWidth()
                .background(y.bg1.copy(.95f), TechPlate(16f))
                .border(1.dp, y.holo.copy(.55f), TechPlate(16f))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            val title = when (view) { "goals" -> "OBJECTIFS 2027"; "week" -> "MA SEMAINE"; else -> "AUJOURD'HUI · ${Plan2027.DAYS[today.dayOfWeek.value - 1].uppercase()} ${today.dayOfMonth}" }
            BasicText("◈ $title", style = YanisType.label.copy(color = y.holo, fontSize = 15.sp))
            if (!s.started) Line("Dis « on prépare 2027 ».")
            else when (view) {
                "goals" -> s.goals.forEach { g ->
                    Head(g.title.uppercase())
                    if (g.why.isNotEmpty()) BasicText(g.why, style = YanisType.labelSm.copy(color = y.inkDim))
                    g.steps.forEach { Line((if (it.done) "■ " else "□ ") + it.text) }
                    Line("Avancement", "${g.percent} %", g.percent / 100f)
                }
                "week" -> {
                    Plan2027.weekDates(today).forEachIndexed { i, d ->
                        Head("${Plan2027.DAYS[i].uppercase()} ${d.dayOfMonth}${if (d == today) " · AUJOURD'HUI" else ""}")
                        val blocks = s.blocksOf(i + 1)
                        if (blocks.isEmpty()) BasicText("libre", style = YanisType.labelSm.copy(color = y.inkDim))
                        else blocks.forEach { Line(it.title, it.time) }
                    }
                    val logs = Plan2027.weekDates(today).filter { it <= today }.map { s.log(it) }
                    val (done, planned) = Plan2027.sport(s, today)
                    Head("SEMAINE EN COURS")
                    Line("Séances", "$done / $planned")
                    Line("Eau, en moyenne", "${logs.sumOf { it.water } / logs.size} / ${Plan2027.WATER_GOAL}")
                    Line("Pages lues", "${logs.sumOf { it.pages }}")
                }
                else -> {
                    val log = s.log(today)
                    val (done, planned) = Plan2027.sport(s, today)
                    Line("Ma journée", "${log.percent} %", log.percent / 100f)
                    Head("SUIVI")
                    Line("Eau", "${log.water} / ${Plan2027.WATER_GOAL}", log.water.toFloat() / Plan2027.WATER_GOAL)
                    Line("Lecture", "${log.pages} / ${Plan2027.PAGES_GOAL} p.", log.pages.toFloat() / Plan2027.PAGES_GOAL)
                    Line("Sommeil", log.sleep.ifEmpty { "-" })
                    Line("Préparer demain", if (log.prep) "■ fait" else "□")
                    Line("Séances de la semaine", "$done / $planned")
                    Head("PLAN DU JOUR")
                    val blocks = s.blocksOf(today.dayOfWeek.value)
                    if (blocks.isEmpty()) BasicText("libre", style = YanisType.labelSm.copy(color = y.inkDim))
                    else blocks.forEach { Line(it.title, it.time) }
                    Head("OBJECTIFS 2027")
                    s.goals.forEach { Line(it.title, "${it.percent} %", it.percent / 100f) }
                }
            }
            Spacer(Modifier.height(8.dp))
            BasicText("DIS « FERME » POUR REVENIR", style = YanisType.labelSm.copy(color = y.inkDim, fontSize = 9.sp))
        }
    }
}

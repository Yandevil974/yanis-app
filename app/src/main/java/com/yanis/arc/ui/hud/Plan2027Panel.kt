package com.yanis.arc.ui.hud

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.yanis.arc.control.PhoneCalendar
import com.yanis.arc.data.Plan2027
import com.yanis.arc.data.Plan2027Screen
import com.yanis.arc.data.Plan2027Store
import com.yanis.arc.ui.theme.LocalYanis
import com.yanis.arc.ui.theme.YanisType
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
            val next = (s.fitOn(today).filter { !it.done && it.status == "planned" }.map { it.time to it.name } +
                s.blocksOn(today).filter { Plan2027.key(it.time, it.title) !in s.log(today).done }.map { it.time to it.title }).minByOrNull { it.first }
            BasicText(next?.let { "${it.first} ${it.second}".uppercase() } ?: "SÉANCES $done/$planned",
                style = YanisType.labelSm.copy(color = y.inkDim, fontSize = 9.sp), maxLines = 1)
        }
    }
}

/** Les touches de l'écran. Appelées hors du fil principal ; les index sont revérifiés. */
private class Plan2027Bridge(private val ctx: android.content.Context) {
    private fun today() = LocalDate.now()
    private fun day(change: (Plan2027.Log) -> Plan2027.Log) { Plan2027Store.update(ctx) { Plan2027.edit(it, today(), change) } }

    @Volatile var drawn: () -> Unit = {}
    @JavascriptInterface fun shown() = drawn()
    @JavascriptInterface fun open(view: String) {
        if (Regex("map|today|week:-?\\d{1,2}|goal:\\d|sub:\\d:\\d").matches(view)) Plan2027Store.view.value = view
    }
    @JavascriptInterface fun week(step: Int) {
        val now = Plan2027Screen.offset(Plan2027Store.view.value ?: "week:0")
        Plan2027Store.view.value = "week:${(now + step.coerceIn(-1, 1)).coerceIn(-52, 52)}"
    }
    @JavascriptInterface fun color() { Plan2027Store.update(ctx) { it.copy(color = if (it.color == "bleu") "orange" else "bleu") } }
    @JavascriptInterface fun check(key: String) { Plan2027Store.update(ctx) { Plan2027.toggle(it, today(), key.take(120)) } }
    @JavascriptInterface fun water(n: Int) = day { it.copy(water = (it.water + n.coerceIn(-1, 1)).coerceIn(0, 40)) }
    @JavascriptInterface fun meal(i: Int) { if (i in 0..3) day { it.copy(meals = it.meals xor (1 shl i)) } }
    @JavascriptInterface fun move(n: Int) = day { it.copy(move = (it.move + n.coerceIn(0, 60)).coerceAtMost(600)) }
    @JavascriptInterface fun mood(n: Int) { if (n in 1..5) day { it.copy(mood = n) } }
    @JavascriptInterface fun energy(n: Int) { if (n in 1..5) day { it.copy(energy = n) } }
    @JavascriptInterface fun habit(i: Int) = day {
        when (i) {
            0 -> it.copy(move = if (it.move >= 30) 0 else 30)
            1 -> it.copy(phone = !it.phone)
            2 -> it.copy(prep = !it.prep)
            else -> it
        }
    }
    @JavascriptInterface fun note(text: String) { Plan2027Store.update(ctx) { Plan2027.note(it, today(), text) } }
    @JavascriptInterface fun scheduleStep(goal: Int, step: Int) {
        val next = Plan2027Store.update(ctx) { s -> s.goals.getOrNull(goal)?.steps?.getOrNull(step)?.let { Plan2027.schedule(s, it) } ?: s }
        if (next.goals.getOrNull(goal)?.steps?.getOrNull(step) != null) Plan2027Store.view.value = "week:0"
    }
    @JavascriptInterface fun addToday(goal: Int, step: Int) {
        Plan2027Store.update(ctx) { s ->
            val st = s.goals.getOrNull(goal)?.steps?.getOrNull(step)?.takeIf { !it.fit } ?: return@update s
            if (s.blocksOn(today()).any { it.title == st.text }) s
            else s.copy(blocks = (s.blocks + Plan2027.Block(today().dayOfWeek.value, st.time, st.text, today().toString())).takeLast(60))
        }
    }
    @JavascriptInterface fun moveBlock(index: Int, column: Int, minutes: Int) {
        if (column !in 0..6) return
        val date = Plan2027Screen.monday(Plan2027Store.view.value ?: "week:0", today()).plusDays(column.toLong())
        Plan2027Store.update(ctx) { Plan2027.move(it, index, date, minutes) }
    }
}

/**
 * L'écran « Mon 2027 » : la carte, la journée et le semainier. La page est dans l'application
 * (assets/mon2027) : ni réseau, ni autre page. Il prend la place du grand décor ; YANIS reste en bas.
 */
@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
@Composable
fun Plan2027Panel(view: String, modifier: Modifier = Modifier) {
    val y = LocalYanis.current
    val ctx = LocalContext.current.applicationContext
    val s by Plan2027Store.state.collectAsState()
    var web by remember { mutableStateOf<WebView?>(null) }
    var ready by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(false) }
    var trouble by remember { mutableStateOf("") }
    var late by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(4_000L); late = true }
    // Ce qui change dans Fitness se voit ici, sans rien toucher.
    LaunchedEffect(Unit) { while (true) { withContext(Dispatchers.IO) { runCatching { Plan2027Store.syncSport(ctx) } }; kotlinx.coroutines.delay(20_000L) } }
    BackHandler {
        Plan2027Store.view.value = when {
            view.startsWith("sub:") -> "goal:" + view.split(':')[1]
            view == "map" -> null
            else -> "map"
        }
    }
    LaunchedEffect(ready, s, view) {
        val page = web ?: return@LaunchedEffect
        if (!ready) return@LaunchedEffect
        val data = withContext(Dispatchers.IO) {
            val today = LocalDate.now()
            val rdv = when {
                view == "today" -> PhoneCalendar.upcoming(ctx, today, 1)
                view.startsWith("week:") -> PhoneCalendar.upcoming(ctx, Plan2027Screen.monday(view, today), 7)
                else -> emptyList()
            }
            Plan2027Screen.model(s, view, today, rdv, if (view.startsWith("week:")) com.yanis.arc.voice.gemini.PhoneDesk.routines(ctx) else emptyList()).toString()
        }
        page.evaluateJavascript("try{render($data);YanisPlan.shown();''}catch(e){String(e)}") { r ->
            if (r != null && r != "null" && r != "\"\"") trouble = r.take(200)
        }
    }
    Box(modifier.background(y.bg0)) {
        AndroidView(factory = { x ->
            WebView(x).apply {
                layoutParams = android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
                settings.javaScriptEnabled = true
                settings.blockNetworkLoads = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean = true
                    override fun onPageFinished(v: WebView, url: String) { ready = true }
                }
                setBackgroundColor(android.graphics.Color.rgb(22, 22, 23))
                webChromeClient = object : android.webkit.WebChromeClient() {
                    override fun onConsoleMessage(m: android.webkit.ConsoleMessage): Boolean {
                        if (m.messageLevel() == android.webkit.ConsoleMessage.MessageLevel.ERROR) trouble = m.message().take(200)
                        return true
                    }
                }
                addJavascriptInterface(Plan2027Bridge(x.applicationContext).also { b -> b.drawn = { post { shown = true } } }, "YanisPlan")
                loadUrl("file:///android_asset/mon2027/index.html")
                web = this
            }
        }, modifier = Modifier.fillMaxSize(), onRelease = { web = null; ready = false; it.destroy() })
        // Jamais d'écran noir muet : on dit ce qui se passe.
        if (late && !shown) BasicText(
            "La carte ne s'affiche pas. Fais une capture de ce message.\n" + (if (!ready) "Page non chargée." else trouble.ifEmpty { "Page chargée, rien de dessiné." }),
            Modifier.align(androidx.compose.ui.Alignment.Center).padding(24.dp), style = YanisType.label.copy(color = y.ink))
        // Toujours une sortie, même si la page ne répond pas.
        BasicText("✕ FERMER", Modifier.align(androidx.compose.ui.Alignment.TopEnd).padding(6.dp)
            .background(y.bg2, TechPlate(8f)).border(1.dp, y.holo.copy(.6f), TechPlate(8f))
            .clickable { Plan2027Store.view.value = null }.padding(horizontal = 12.dp, vertical = 8.dp),
            style = YanisType.labelSm.copy(color = y.holo))
    }
}

package com.yanis.arc.ui.hud

import com.yanis.arc.assistant.YanisAssistant

import android.content.Context
import android.os.StatFs
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanis.arc.EdithApp
import com.yanis.arc.R
import com.yanis.arc.data.MusicBridge
import com.yanis.arc.data.MusicNow
import com.yanis.arc.data.SystemSnapshot
import com.yanis.arc.data.WeatherNow
import com.yanis.arc.data.YanisNotif
import com.yanis.arc.data.wmoLabel
import com.yanis.arc.launch
import com.yanis.arc.listInstalledApps
import kotlinx.coroutines.delay
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/* ============================================================================
   v25 — LE DASHBOARD CEINTURE DEVIENT UN SYSTÈME MÉCANIQUE VIVANT.
   - La PHOTO ORIGINALE reste le rendu du dashboard, JAMAIS modifiée.
   - Au démarrage : VEILLE. Les 4 grands cercles de la photo (cadran FLIGHT
     central, roue des jours, radial, DAY STATUS) sont éteints sous des voiles
     noirs avec un NOYAU COMPACT pulsant au centre de chacun.
   - Toucher un cercle : DÉPLOIEMENT PROGRESSIF (noyau -> anneaux -> écartement
     -> graduations -> indicateurs -> données) jusqu'à l'état exact de la photo.
   - Retoucher le cercle ouvert : FERMETURE en sens inverse, retour exact.
   - Chaque anneau tourne indépendamment (vitesses / sens désynchronisés).
   - Centre de commande (noyau central + couronne), roue des VRAIES applis,
     carte SYSTÈME + communications, module MUSIQUE (transport réel).
   - Zones tactiles v22 (voix réelles, power, COMMS, tiroir) conservées.
   ============================================================================ */

private val RED = Color(0xFFE01A33)
private val CYAN = Color(0xFF35C8F0)
private val INK = Color(0xFFF6FAFF)
private val DIM = Color(0xFFB8C4CE)
private val PANEL = Color(0xFF17191D)
private val GRAY = Color(0xFF86929E)

/** v26.9 — les 3 etats d'un cercle : eteint / allume / onglets ouverts. */
private enum class NodeState { OFF, ON, CHIPS }

/* v26.5 — palette MULTI-COULEURS pour les puces (fini le tout-cyan) :
   orange, vert, violet, jaune, turquoise, rose, bleu clair, rouge.
   Chaque appli garde LA MEME couleur partout (roue, couronne, cartes). */
private val CHIP_HEX = listOf(
    0xFFFF9E3D, 0xFF7ED957, 0xFFB18CFF, 0xFFFFD166,
    0xFF4DE3C2, 0xFFFF7EB6, 0xFF5AA9FF, 0xFFE8574A
)

/* v38 : couleur de MARQUE en priorité (accentFor public de EdithIcons.kt) ;
   sans marque connue on garde la variété multi-couleurs v26.5. */
private fun chipAccent(app: EdithApp): Color =
    accentFor(app, Color(CHIP_HEX[kotlin.math.abs(app.label.hashCode()) % CHIP_HEX.size]))

@Composable
fun ShieldFullScreen(
    sys: SystemSnapshot,
    weather: WeatherNow,
    music: MusicNow,
    clock: Triple<String, String, String>,
    notifs: List<YanisNotif>,
    ctx: Context,
    musicBridge: MusicBridge,
    onClose: () -> Unit,
    onPowerOff: () -> Unit,
    onRestart: () -> Unit,
    onOpenComms: () -> Unit,
    onOpenDrawer: () -> Unit,
    onSay: (String) -> Unit,
    assistant: YanisAssistant? = null
) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val den = LocalDensity.current.density
        val s = minOf(constraints.maxWidth / 1024f, constraints.maxHeight / 576f)
        val d = Dsl(s, den)

        // v50 — ÉCRAN EXTÉRIEUR : la photo est en 16:9, l'écran extérieur est à
        // ~2,5:1. La réduire à la largeur laisserait 78 % de l'écran vide. On
        // bascule donc sur une mise en page VERTICALE dédiée (voir ShieldCover.kt).
        val coverDisplay = isCoverDisplay()
        val ramPct = (sys.ramFrac * 100).roundToInt()
        val cal = Calendar.getInstance()
        val dayName = listOf("DIMANCHE", "LUNDI", "MARDI", "MERCREDI", "JEUDI", "VENDREDI", "SAMEDI")[cal.get(Calendar.DAY_OF_WEEK) - 1]

        val installed = remember(ctx) { listInstalledApps(ctx) }
        fun slice(from: Int, n: Int, fb: List<EdithApp>): List<EdithApp> =
            if (installed.size >= from + n) installed.subList(from, from + n) else fb
        val wheelApps = slice(0, 8, topApps() + bridgeApps()).take(8)

        // ---- v40 : applis ASSIGNABLES du dashboard (demandes utilisateur) ----
        // 1) les 6 onglets du bandeau haut de la photo : restaurés (retirés par
        //    erreur en v39) + appui long = choisir l'appli
        // 2) la puce MUSIQUE (quai + couronne) ouvre l'appli choisie (défaut Spotify)
        val prefs = remember(ctx) { ctx.getSharedPreferences("yanis_apps", Context.MODE_PRIVATE) }
        fun savedApp(key: String, default: EdithApp): EdithApp {
            val pkg = prefs.getString("${key}_pkg", null) ?: return default
            val lbl = prefs.getString("${key}_label", null) ?: "Appli"
            return EdithApp(label = lbl, packages = listOf(pkg))
        }
        fun saveApp(key: String, app: EdithApp) {
            prefs.edit().putString("${key}_pkg", app.packages.first())
                .putString("${key}_label", app.label).apply()
        }
        val defaultMusic = EdithApp("Spotify",
            packages = listOf("com.spotify.music", "com.spotify.lite", "com.google.android.apps.youtube.music"),
            keywords = listOf("spotify", "musique", "yt music"))
        var musicApp by remember { mutableStateOf(savedApp("musicapp", defaultMusic)) }
        var dashTabs by remember(ctx) {
            mutableStateOf(List(6) { i -> savedApp("dashtab_$i", installed.getOrNull(i) ?: topApps()[i]) })
        }
        // v41 : sélecteur universel — "music" | "call" | "param" | "tab-<i>" | "wheel-<i>"
        var pick by remember { mutableStateOf<String?>(null) }
        // v41 : les 8 puces de la ROUE des applications sont assignables aussi
        var wheelSlots by remember(ctx) {
            mutableStateOf(List(8) { i -> savedApp("wheelapp_$i", wheelApps.getOrElse(i) { topApps()[i] }) })
        }
        // v42 : la BARRE DE MENU DE GAUCHE (colonne BRIDGE CONTROL de la photo)
        // revient — retirée par erreur en v39, comme les onglets — et ASSIGNABLE
        var bridgeTabs by remember(ctx) {
            mutableStateOf(List(6) { i -> savedApp("bridge_$i", installed.getOrNull(6 + i) ?: bridgeApps()[i]) })
        }
        // v43 : PETITE COLONNE DE DROITE restaurée (demande explicite Yanis) —
        // sous le cercle système — assignable comme partout
        var bridgeRTabs by remember(ctx) {
            mutableStateOf(List(6) { i -> savedApp("bridgeR_$i", installed.getOrNull(12 + i) ?: bridgeApps()[i]) })
        }

        // v41 : APPEL et PARAM (couronne centrale) deviennent ASSIGNABLES
        var callApp by remember {
            mutableStateOf(savedApp("callapp", EdithApp("Téléphone",
                packages = listOf("com.samsung.android.dialer", "com.google.android.dialer", "com.android.dialer"))))
        }
        var paramApp by remember {
            mutableStateOf(savedApp("paramapp", EdithApp("Paramètres",
                packages = listOf("com.android.settings", "com.samsung.android.settings"))))
        }

        // ---- états des nœuds (FERMÉS au démarrage = veille) ----
        var zoom by remember { mutableStateOf<Triple<EdithApp, Float, Float>?>(null) }
        var zoomSlot by remember { mutableStateOf<String?>(null) } // v42 : emplacement d'origine de la carte

        // v26.6 : une carte d'appli ouverte se referme SEULE apres 5 s
        LaunchedEffect(zoom) {
            if (zoom != null) {
                delay(5000)
                zoom = null
            }
        }
        // v26.9 — machine a TROIS etats par cercle (demande utilisateur) :
        // OFF (veille, rond rouge) -> 1er tap : ON (allume)
        // -> 2e tap : CHIPS (onglets, auto-fermeture 5 s) -> 3e tap : OFF
        var centralSt by remember { mutableStateOf(NodeState.OFF) }
        var wheelSt by remember { mutableStateOf(NodeState.OFF) }
        var radialSt by remember { mutableStateOf(NodeState.OFF) }
        var daySt by remember { mutableStateOf(NodeState.OFF) }

        // v41/v43 : l'appli MUSIQUE choisie s'ouvre depuis le quai, la couronne
        // ET le nœud MUSIQUE/JOUR (allumé d'abord, appli au 2e tap) ;
        // « Lecteur EDITH » = lecteur interne MusicPlate
        fun openMusic() {
            if (musicApp.packages.firstOrNull() == "edith-player") {
                daySt = if (daySt == NodeState.CHIPS) NodeState.OFF else NodeState.CHIPS
                if (daySt == NodeState.CHIPS) onSay("Lecteur YANIS.")
            } else onSay(musicApp.launch(ctx))
        }

        // onglets ouverts : auto-fermeture apres 5 s (le cercle reste allume)
        LaunchedEffect(centralSt) { if (centralSt == NodeState.CHIPS) { delay(5000); centralSt = NodeState.ON } }
        LaunchedEffect(wheelSt) { if (wheelSt == NodeState.CHIPS) { delay(5000); wheelSt = NodeState.ON } }
        LaunchedEffect(radialSt) { if (radialSt == NodeState.CHIPS) { delay(5000); radialSt = NodeState.ON } }
        LaunchedEffect(daySt) { if (daySt == NodeState.CHIPS) { delay(5000); daySt = NodeState.ON } }

        val anyOpen = centralSt != NodeState.OFF || wheelSt != NodeState.OFF ||
            radialSt != NodeState.OFF || daySt != NodeState.OFF
        val gAnim = remember { Animatable(0f) }
        LaunchedEffect(anyOpen) {
            gAnim.animateTo(if (anyOpen) 1f else 0f, tween(700, easing = LinearEasing))
        }
        val globalT = gAnim.value

        // anneaux par nœud : rayons alignés sur la PHOTO, rotations désynchronisées
        val centralRings = remember {
            listOf(
                RingSpec(.97f, 62f, ticks = 60, tickLen = 7f, color = CYAN, alphaM = .5f, winA = .50f, winB = .72f),
                RingSpec(.88f, -44f, ticks = 24, tickLen = 10f, color = CYAN, alphaM = .45f, winA = .22f, winB = .48f),
                RingSpec(.70f, 33f, arcSweep = 300f, color = CYAN, alphaM = .5f, winA = .35f, winB = .62f),
                RingSpec(.80f, -26f, ticks = 3, tickLen = 14f, color = RED, widthF = 2f, alphaM = .6f, winA = .60f, winB = .80f)
            )
        }
        val wheelRings = remember {
            listOf(
                RingSpec(.97f, 54f, ticks = 48, tickLen = 6f, color = CYAN, alphaM = .45f, winA = .35f, winB = .60f),
                RingSpec(.78f, -46f, ticks = 30, tickLen = 9f, color = CYAN, alphaM = .5f, winA = .25f, winB = .50f),
                RingSpec(.55f, 30f, arcSweep = 260f, color = CYAN, alphaM = .55f, winA = .30f, winB = .55f)
            )
        }
        val radialRings = remember {
            listOf(
                RingSpec(.95f, 48f, ticks = 36, tickLen = 7f, color = GRAY, alphaM = .5f, winA = .35f, winB = .60f),
                RingSpec(.72f, -36f, ticks = 18, tickLen = 10f, color = CYAN, alphaM = .45f, winA = .28f, winB = .55f)
            )
        }
        val dayRings = remember {
            listOf(
                RingSpec(.90f, 24f, ticks = 24, tickLen = 5f, color = CYAN, alphaM = .5f, winA = .30f, winB = .55f),
                RingSpec(.60f, -16f, arcSweep = 300f, color = CYAN, alphaM = .5f, winA = .35f, winB = .60f)
            )
        }

        // ---- ÉCRAN EXTÉRIEUR : cockpit vertical, puis on s'arrête là ----
        if (coverDisplay) {
            YanisCoverCockpit(
                sys = sys, weather = weather, music = music, clock = clock,
                notifCount = notifs.size, assistant = assistant,
                apps = (wheelSlots + dashTabs).distinctBy { it.label },
                onSay = onSay,
                onOpenDrawer = onOpenDrawer,
                onOpenComms = onOpenComms,
                onLock = onPowerOff
            )
            return@BoxWithConstraints
        }

        // ---- LA PHOTO, INTACTE ----
        Image(
            painter = painterResource(id = R.drawable.shield_bg),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit
        )

        // ---- v26 : BANDES PORTRAIT (option D — cockpit complet) ----
        // La photo est centree Fit : en portrait il reste une bande en haut
        // et une en bas. On les comble SANS JAMAIS toucher a la photo.
        val pw = 1024f * s
        val ph = 576f * s
        val photoL = (constraints.maxWidth.toFloat() - pw) / 2f
        val photoT = (constraints.maxHeight.toFloat() - ph) / 2f
        val bandPx = photoT
        val bandU = bandPx / s
        val hasBands = bandU > 60f
        if (hasBands) {
            BandAmbience(d, photoL, photoT, photoL + pw, photoT + ph)
            HeaderBand(
                d, clock, sys, weather,
                Modifier.fillMaxWidth().height((bandPx / den).dp)
            )
            DockBand(
                d, sys, notifs.size, music,
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height((bandPx / den).dp),
                bandU,
                onApps = { onSay("Toutes les applications."); onOpenDrawer() },
                onComms = { onOpenComms() },
                onMusic = { openMusic() },
                onMusicLong = { pick = "music" },
                anyOpen = anyOpen,
                onCloseAll = {
                    zoom = null
                    centralSt = NodeState.OFF
                    wheelSt = NodeState.OFF
                    radialSt = NodeState.OFF
                    daySt = NodeState.OFF
                    onSay("Tous les cercles fermés. Systèmes en veille.")
                },
                onLock = onPowerOff,
                assistant = assistant
            )
        }

        // Sans bandes (écran 16:9 pur), la console YANIS reste accessible en bas.
        if (assistant != null && !hasBands) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = (12f * s / den).dp)
            ) {
                YanisTopConsole(assistant, orbSize = (54f * s / den).dp)
            }
        }

        Box(Modifier.size(d.du(1024f), d.du(576f)).align(Alignment.Center)) {
            // ---- v26.5 : les deux "11:06" FIGES de la photo ----
            // 1) celui du cadran : simplement masque (la zone est noire
            //    autour = raccord invisible)
            Box(d.rect(404f, 82f, 68f, 28f).background(Color(0xFF06080B)))
            // 2) celui du pointeur radial : remplace par la VRAIE heure
            Row(
                d.rect(576f, 420f, 68f, 22f).background(Color(0xFF0C0E11)),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(d.du(3f))
            ) {
                BasicText(clock.first, style = mono(INK, 9.5f, d), maxLines = 1)
                Canvas(Modifier.size(d.du(9f))) {
                    val p = Path().apply {
                        moveTo(size.width, 0f)
                        lineTo(0f, size.height / 2f)
                        lineTo(size.width, size.height)
                        close()
                    }
                    drawPath(p, RED)
                }
            }

            // ---- couche vivante globale (scan + halo COMMS), faible en veille ----
            AliveLayer(d, notifs.isNotEmpty(), globalT)

            // ---- v26.7 : cadran météo FONCTIONNEL, recalé EXACTEMENT sur le
            // widget de la photo (146-564 x 452-576) pour tout couvrir,
            // restylé comme l'original (température orange, triangle
            // lecture, arc orange) pour se fondre dans la photo ----
            val plateShape = remember { TechShape() }
            Box(
                d.rect(146f, 452f, 418f, 124f)
                    .clip(plateShape)
                    .background(Color(0xFF0A0D12), plateShape)
                    .border(d.du(1f), GRAY.copy(alpha = .55f), plateShape)
                    .clickable {
                        val f0 = weather.forecast.getOrNull(0)
                        onSay("${weather.city} : ${weather.tempC} degrés, ${weather.condition}. " +
                            "Humidité ${weather.humidity} pour cent. Vent ${weather.windKmh} kilomètres-heure." +
                            (if (f0 != null) " Demain : ${f0.max} max, ${f0.min} min." else ""))
                    }
                    .padding(d.du(14f), d.du(9f))
            ) {
                // reflet balayant + liseré interieur + ticks (cadre haute techno)
                val shim by rememberInfiniteTransition().animateFloat(
                    0f, 1f, infiniteRepeatable(tween(5200, easing = LinearEasing))
                )
                Canvas(Modifier.matchParentSize()) {
                    val x = (shim * 1.6f - .3f) * size.width
                    drawLine(CYAN.copy(alpha = .07f), Offset(x, 0f),
                        Offset(x - size.height * .4f, size.height), 3f * d.s)
                }
                Box(
                    Modifier.matchParentSize()
                        .padding(d.du(3.5f))
                        .border(d.du(0.8f), CYAN.copy(alpha = .28f), plateShape)
                )
                Row(Modifier.matchParentSize(), horizontalArrangement = Arrangement.SpaceBetween) {
                    repeat(4) {
                        Box(Modifier.width(d.du(14f)).height(d.du(1f)).background(CYAN.copy(alpha = .35f)))
                    }
                    repeat(4) {
                        Box(Modifier.width(d.du(14f)).height(d.du(1f)).background(CYAN.copy(alpha = .35f)))
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(d.du(5f))) {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(d.du(6f))) {
                        Box(Modifier.size(d.du(6f)).background(RED))
                        BasicText(weather.city.uppercase(), style = mono(INK, 13f, d), maxLines = 1)
                        Spacer(Modifier.weight(1f))
                        BasicText("HUM ${weather.humidity} % · VENT ${weather.windKmh} km/h",
                            style = mono(DIM, 8f, d, bold = false), maxLines = 1)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(d.du(12f))) {
                        BasicText("${weather.tempC}°C",
                            style = mono(Color(0xFFFF8C1A), 30f, d), maxLines = 1)
                        Column {
                            BasicText(weather.condition, style = mono(INK, 10f, d), maxLines = 1)
                            val f0 = weather.forecast.getOrNull(0)
                            if (f0 != null) {
                                BasicText("${f0.max}° / ${f0.min}° demain",
                                    style = mono(DIM, 8.5f, d, bold = false), maxLines = 1)
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        // dessin du temps REEL : soleil/lune/nuage/pluie/neige/orage
                        WeatherDraw(
                            d,
                            kind = weather.kind,
                            isDay = weather.isDay,
                            m = Modifier.size(d.du(58f), d.du(48f))
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(d.du(18f))) {
                        weather.forecast.drop(1).take(2).forEach { f ->
                            Row(verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(d.du(5f))) {
                                EdithIcon(glyph = EdithGlyph.WEATHER,
                                    modifier = Modifier.size(d.du(15f)),
                                    accent = Color(0xFFFFD166), frame = false)
                                BasicText("${f.day.take(4).uppercase()} ${f.max}°/${f.min}°",
                                    style = mono(INK, 9.5f, d), maxLines = 1)
                            }
                        }
                    }
                }
            }

            // ---- zones tactiles invisibles (v22) : voix réelles, power ----
            Hot(d, 8f, 10f, 88f, 90f) { onSay("S.H.I.E.L.D. en ligne. À votre service, Yanis.") }
            Hot(d, 98f, 25f, 112f, 55f) { onSay("Interface S.H.I.E.L.D. version 03123955. Utilisateur : Yanis 974.") }
            Hot(d, 343f, 22f, 50f, 16f) { onPowerOff() }
            Hot(d, 404f, 22f, 44f, 16f) { onRestart() }
            Hot(d, 464f, 22f, 40f, 16f) {
                onSay("Session fermée. À bientôt, Yanis.")
                onPowerOff()
            }
            Hot(d, 196f, 66f, 154f, 288f) {
                onSay("Diagnostics système. Processeur 46 %. Mémoire $ramPct %. Batterie ${sys.batteryPct} %. Température ${sys.tempC} degrés.")
            }
            Hot(d, 615f, 265f, 110f, 100f) {
                val free = listOf("/system", "/data", "/cache").sumOf { p ->
                    try { StatFs(p).availableBlocksLong * StatFs(p).blockSizeLong / 1_000_000_000L } catch (e: Exception) { 0L }
                }
                onSay("Stockage : $free gigaoctets libres sur le système.")
            }
            Hot(d, 980f, 268f, 40f, 292f) {
                onSay("Batterie ${sys.batteryPct} pour cent.${if (sys.charging) " En charge." else ""}")
            }
            Hot(d, 18f, 368f, 74f, 196f) { onSay("Mémoire vive : $ramPct pour cent utilisée.") }
            Hot(d, 994f, 0f, 30f, 16f) { onClose() }

            // ================= NŒUD CENTRAL : CENTRE DE COMMANDE =================
            val centralT = ShieldNode(
                d, 515f, 218f, 162f,
                open = centralSt != NodeState.OFF, rings = centralRings, openMs = 2400, sweep = true,
                onToggle = {
                    zoom = null
                    centralSt = when (centralSt) {
                        NodeState.OFF -> NodeState.ON
                        NodeState.ON -> NodeState.CHIPS
                        NodeState.CHIPS -> NodeState.OFF
                    }
                },
                onOpened = {
                    onSay("Centre de commande allumé. Il est ${clock.first}. " +
                        "Batterie ${sys.batteryPct} pour cent. Mémoire $ramPct pour cent. Liaison ${sys.network}. " +
                        "Retouchez pour les commandes.")
                },
                onClosed = {
                    onSay("Système en veille.")
                }
            )
            // ligne de données réelles sous le cadran (apparaît en fin de déploiement)
            if (centralT > .8f) {
                BasicText(
                    "PWR ${sys.batteryPct}%  MEM $ramPct%  ${clock.second}",
                    d.rect(540f, 396f, 250f, 16f),
                    style = mono(CYAN, 8f, d, bold = false)
                        .copy(color = CYAN.copy(alpha = .85f * frac(centralT, .8f, .95f))),
                    maxLines = 1
                )
            }

            // ---- invitation de veille sous le noyau central ----
            if (centralT < .06f) {
                val hintInf = rememberInfiniteTransition()
                val hintA by hintInf.animateFloat(
                    .45f, 1f,
                    infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Reverse)
                )
                BasicText(
                    "TOUCHER POUR ACTIVER",
                    d.rect(515f - 70f, 218f + 36f, 140f, 14f),
                    style = mono(CYAN, 8.5f, d, bold = false, align = TextAlign.Center)
                        .copy(color = CYAN.copy(alpha = hintA * (1f - centralT / .06f))),
                    maxLines = 1
                )
            }

            // ================= NŒUD ROUE DROITE : APPLICATIONS ===================
            val wheelT = ShieldNode(
                d, 860f, 172f, 150f,
                open = wheelSt != NodeState.OFF, rings = wheelRings, openMs = 2400,
                onToggle = {
                    zoom = null
                    wheelSt = when (wheelSt) {
                        NodeState.OFF -> NodeState.ON
                        NodeState.ON -> NodeState.CHIPS
                        NodeState.CHIPS -> NodeState.OFF
                    }
                },
                onOpened = {
                    onSay("Roue des applications allumée. ${weather.tempC} degrés à ${weather.city}. " +
                        "Retouchez pour afficher les modules.")
                }
            )
            if (wheelSt == NodeState.CHIPS && wheelT > .5f) {
                HudDiscBack(d, 860f, 172f, 122f)
                wheelSlots.forEachIndexed { i, app ->
                    val a = (i * 45f - 90f) * PI.toFloat() / 180f
                    val px = 860f + cos(a) * 92f
                    val py = 172f + sin(a) * 92f
                    HudNodeChip(d, px, py, 54f, 54f, glyphFor(app),
                        app.label.take(8).uppercase(), accent = chipAccent(app),
                        onLong = { pick = "wheel-$i" }) {
                        onSay(app.launch(ctx))
                    }
                }
            }

            // ================= NŒUD RADIAL : SYSTÈME + COMMS =====================
            val radialT = ShieldNode(
                d, 805f, 425f, 131f,
                open = radialSt != NodeState.OFF, rings = radialRings, openMs = 2400,
                onToggle = {
                    zoom = null
                    radialSt = when (radialSt) {
                        NodeState.OFF -> NodeState.ON
                        NodeState.ON -> NodeState.CHIPS
                        NodeState.CHIPS -> NodeState.OFF
                    }
                },
                onOpened = {
                    onSay("Système. Batterie ${sys.batteryPct} pour cent. " +
                        "Stockage ${sys.storageUsedGb.roundToInt()} gigaoctets utilisés sur ${sys.storageTotalGb.roundToInt()}. " +
                        "Mémoire $ramPct pour cent. ${if (notifs.isEmpty()) "Aucune communication." else "${notifs.size} communications."}")
                }
            )

            // ================= NŒUD DAY STATUS : MUSIQUE / JOUR ==================
            val dayT = ShieldNode(
                d, 420f, 380f, 50f,
                open = daySt != NodeState.OFF, rings = dayRings, openMs = 2400,
                onToggle = {
                    zoom = null
                    // v42/v43 : machine 3 états — le cercle S'ALLUME d'abord,
                    // puis au 2e tap il OUVRE L'APPLI MUSIQUE CHOISIE (défaut
                    // Spotify ; « Lecteur EDITH » = lecteur interne) et passe
                    // en mode lecteur (MusicPlate affiche la piste en cours).
                    // 3e tap : extinction.
                    when (daySt) {
                        NodeState.OFF -> daySt = NodeState.ON
                        NodeState.ON -> {
                            if (musicApp.packages.firstOrNull() != "edith-player") {
                                onSay(musicApp.launch(ctx))
                            }
                            daySt = NodeState.CHIPS
                        }
                        NodeState.CHIPS -> daySt = NodeState.OFF
                    }
                },
                onLong = { pick = "music" }, // v43 : maintenir le cercle = changer d'appli
                onOpened = {
                    if (music.active) {
                        onSay("${music.title}, ${music.artist}. ${if (music.playing) "Lecture en cours." else "En pause."}")
                    } else {
                        val prog = ((cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)) / 14.4f).roundToInt()
                        onSay("Nous sommes $dayName ${cal.get(Calendar.DAY_OF_MONTH)}. Journée écoulée à $prog pour cent. Aucune lecture en cours.")
                    }
                }
            )

            // ---- contrôles prioritaires (au-dessus des nœuds) ----
            // v39 : zones invisibles retirées (décision Yanis) : colonnes « bridge »,
            // 7 « contrôles » de la photo (chevauchaient les cercles), mini APPLIS fantôme.
            // v40 : les 6 ONGLETS du bandeau haut sont RESTAURÉS (retirés par erreur
            // en v39 — les puces sont visibles dans la photo) et ASSIGNABLES :
            // appui court = carte d'ouverture, appui long = choisir l'appli.
            dashTabs.forEachIndexed { i, app ->
                Hot(d, 580f + i * 68f, 16f, 66f, 26f,
                    onClick = {
                        zoomSlot = "tab-$i"
                        zoom = Triple(app, 580f + i * 68f + 33f, 42f)
                    },
                    onLong = { pick = "tab-$i" })
            }
            // v42 : BARRE DE MENU DE GAUCHE restaurée (retrait v39 = erreur,
            // comme les onglets) : 6 puces de la colonne BRIDGE CONTROL de la
            // photo, ASSIGNABLES comme partout (appui long = choisir l'appli).
            bridgeTabs.forEachIndexed { i, app ->
                Hot(d, 66f, 128f + i * 38f, 104f, 32f,
                    onClick = {
                        zoomSlot = "bridge-$i"
                        zoom = Triple(app, 176f, 128f + i * 38f + 16f)
                    },
                    onLong = { pick = "bridge-$i" })
            }
            // v43 : PETITE COLONNE DE DROITE (demande explicite Yanis) —
            // sous le cercle système, 6 puces assignables comme partout
            bridgeRTabs.forEachIndexed { i, app ->
                Hot(d, 856f, 298f + i * 20f, 108f, 18f,
                    onClick = {
                        zoomSlot = "bridgeR-$i"
                        zoom = Triple(app, 856f, 298f + i * 20f)
                    },
                    onLong = { pick = "bridgeR-$i" })
            }
            // icône COMMS conservée : VISIBLE dans la photo
            Hot(d, 816f, 301f, 38f, 23f) { onOpenComms() }

            // ---- cartes ouvertes des nœuds ----
            if (radialSt == NodeState.CHIPS && radialT > .5f) SystemPlate(d, sys, notifs) { radialSt = NodeState.ON }
            if (daySt == NodeState.CHIPS && dayT > .5f) MusicPlate(d, music, musicBridge, onSay)

            // ================= COURONNE DU CENTRE DE COMMANDE ====================
            if (centralSt == NodeState.CHIPS && centralT > .9f) {
                Box(Modifier.fillMaxSize().clickable { centralSt = NodeState.ON }.background(Color.Black.copy(alpha = .25f)))
                HudDiscBack(d, 515f, 218f, 128f)
                val cmds: List<Triple<EdithGlyph, String, () -> Unit>> = listOf(
                    Triple(EdithGlyph.APPS_GRID, "APPLIS") {
                        centralSt = NodeState.ON
                        onSay("Toutes les applications.")
                        onOpenDrawer()
                    },
                    Triple(EdithGlyph.MESSAGE, "COMMS") {
                        centralSt = NodeState.ON
                        onOpenComms()
                    },
                    Triple(EdithGlyph.MUSIC, "MUSIQUE") {
                        centralSt = NodeState.ON
                        openMusic()
                    },
                    Triple(EdithGlyph.PHONE, "APPEL") {
                        centralSt = NodeState.ON
                        onSay(callApp.launch(ctx))
                    },
                    Triple(EdithGlyph.SETTINGS, "PARAM") {
                        centralSt = NodeState.ON
                        onSay(paramApp.launch(ctx))
                    },
                    Triple(EdithGlyph.TOOL, "DIAG") {
                        val free = listOf("/system", "/data", "/cache").sumOf { p ->
                            try { StatFs(p).availableBlocksLong * StatFs(p).blockSizeLong / 1_000_000_000L } catch (e: Exception) { 0L }
                        }
                        onSay("Diagnostic. Batterie ${sys.batteryPct} pour cent. Mémoire $ramPct pour cent. " +
                            "Stockage $free gigaoctets libres. Température ${sys.tempC} degrés. ${sys.network}.")
                    },
                    Triple(EdithGlyph.WIFI, "RÉSEAU") {
                        onSay("Liaison ${sys.network}. Signal ${sys.signalBars} sur 4. Batterie ${sys.batteryPct} pour cent.")
                    },
                    Triple(EdithGlyph.LOCK, "VEILLE") {
                        centralSt = NodeState.OFF
                    }
                )
                // v41 : appui long sur MUSIQUE / APPEL / PARAM = changer l'appli
                val cmdLong: Map<String, () -> Unit> = mapOf(
                    "MUSIQUE" to { pick = "music" },
                    "APPEL" to { pick = "call" },
                    "PARAM" to { pick = "param" }
                )
                cmds.forEachIndexed { i, (g, label, act) ->
                    val a = (i * 45f - 90f) * PI.toFloat() / 180f
                    val px = 515f + cos(a) * 86f
                    val py = 218f + sin(a) * 86f
                    HudNodeChip(d, px, py, 48f, 48f, g, label,
                        accent = Color(CHIP_HEX[i % CHIP_HEX.size]),
                        onLong = cmdLong[label]) { act() }
                }
            }

            // ---- carte EDITH zoom — v26.5 : DESSINÉE EN DERNIER = au-dessus de
            // tout (plus jamais derrière un cercle) ; ouverture vers le HAUT
            // pour les onglets du haut (dans la bande), couleur de l'appli ----
            val z = zoom
            if (z != null) {
                Box(Modifier.fillMaxSize().clickable { zoom = null })
            }
            AnimatedVisibility(
                visible = z != null,
                enter = fadeIn(tween(180)) + scaleIn(tween(220), initialScale = .25f,
                    transformOrigin = TransformOrigin(.5f, 1f)),
                exit = fadeOut(tween(140)) + scaleOut(tween(160), targetScale = .3f,
                    transformOrigin = TransformOrigin(.5f, 1f))
            ) {
                z?.let { (app, zx, zy) ->
                    val yTop = if (hasBands) zy - 96f else maxOf(0f, zy - 96f)
                    Column(
                        d.rect(maxOf(0f, zx - 45f), yTop, 190f, 96f)
                            .background(PANEL.copy(alpha = .96f))
                            .border(d.du(1f), chipAccent(app).copy(alpha = .85f))
                            .clickable {
                                onSay(app.launch(ctx))
                                zoom = null
                            }
                            .padding(d.du(10f), d.du(8f)),
                        verticalArrangement = Arrangement.spacedBy(d.du(5f))
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(d.du(8f))) {
                            EdithIcon(glyph = glyphFor(app), modifier = Modifier.size(d.du(36f)),
                                accent = chipAccent(app), frame = false)
                            BasicText(app.label.take(16), style = mono(INK, 12f, d), maxLines = 1)
                        }
                        BasicText("TOUCHER POUR OUVRIR", style = mono(CYAN, 7f, d, bold = false))
                        BasicText("◈ CHANGER L'APPLI (ou maintenir la puce)",
                            style = mono(CYAN, 6.5f, d, bold = false), maxLines = 1,
                            modifier = Modifier.clickable {
                                val s = zoomSlot
                                if (s != null) pick = s
                                zoom = null
                            })
                    }
                }
            }

            // ---- v40/v41 : sélecteur d'appli UNIVERSEL (onglets, roue, MUSIQUE,
            // APPEL, PARAM) — appui long sur la puce, ou bouton de la carte ----
            if (pick != null) {
                val slotName = when (pick) {
                    "music" -> "MUSIQUE"
                    "call" -> "APPEL"
                    "param" -> "PARAMÈTRES"
                    else -> {
                        val p = pick ?: ""
                        val t = p.removePrefix("tab-").removePrefix("wheel-")
                            .removePrefix("bridge-").toIntOrNull() ?: 0
                        when {
                            p.startsWith("wheel-") -> "ROUE ${t + 1}"
                            p.startsWith("bridge-") -> "MENU GAUCHE ${t + 1}"
                            p.startsWith("bridgeR-") -> "MENU DROIT ${t + 1}"
                            else -> "ONGLET ${t + 1}"
                        }
                    }
                }
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .6f))
                    .clickable { pick = null }) {
                    Column(
                        Modifier.align(Alignment.Center)
                            .width(d.du(310f)).height(d.du(400f))
                            .background(PANEL.copy(alpha = .97f))
                            .border(d.du(1f), CYAN)
                            .padding(d.du(12f))
                    ) {
                        BasicText("◈ CHOISIR L'APPLI — $slotName",
                            style = mono(CYAN, 11f, d), maxLines = 1)
                        Spacer(Modifier.height(d.du(4f)))
                        BasicText("Toucher une appli pour l'assigner. Hors cadre = annuler.",
                            style = mono(DIM, 8f, d, bold = false), maxLines = 1)
                        Spacer(Modifier.height(d.du(8f)))
                        Column(Modifier.verticalScroll(rememberScrollState()).weight(1f)) {
                            if (pick == "music") {
                                Box(Modifier.fillMaxWidth()
                                    .clickable {
                                        val player = EdithApp("Lecteur EDITH", packages = listOf("edith-player"))
                                        saveApp("musicapp", player)
                                        musicApp = player
                                        pick = null
                                    }
                                    .padding(vertical = d.du(6f), horizontal = d.du(4f))
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(d.du(6f))) {
                                        EdithIcon(glyph = EdithGlyph.MUSIC, modifier = Modifier.size(d.du(18f)),
                                            accent = CYAN)
                                        BasicText("♫ LECTEUR YANIS (interne)",
                                            style = mono(INK, 10f, d, bold = false), maxLines = 1)
                                    }
                                }
                            }
                            installed.forEach { a ->
                                Box(Modifier.fillMaxWidth()
                                    .clickable {
                                        when (val slot = pick) {
                                            "music" -> { saveApp("musicapp", a); musicApp = a }
                                            "call" -> { saveApp("callapp", a); callApp = a }
                                            "param" -> { saveApp("paramapp", a); paramApp = a }
                                            else -> if (slot != null && slot.startsWith("tab-")) {
                                                val i = slot.removePrefix("tab-").toInt()
                                                saveApp("dashtab_$i", a)
                                                dashTabs = dashTabs.toMutableList().apply { set(i, a) }
                                            } else if (slot != null && slot.startsWith("wheel-")) {
                                                val i = slot.removePrefix("wheel-").toInt()
                                                saveApp("wheelapp_$i", a)
                                                wheelSlots = wheelSlots.toMutableList().apply { set(i, a) }
                                            } else if (slot != null && slot.startsWith("bridge-")) {
                                                val i = slot.removePrefix("bridge-").toInt()
                                                saveApp("bridge_$i", a)
                                                bridgeTabs = bridgeTabs.toMutableList().apply { set(i, a) }
                                            } else if (slot != null && slot.startsWith("bridgeR-")) {
                                                val i = slot.removePrefix("bridgeR-").toInt()
                                                saveApp("bridgeR_$i", a)
                                                bridgeRTabs = bridgeRTabs.toMutableList().apply { set(i, a) }
                                            }
                                        }
                                        pick = null
                                    }
                                    .padding(vertical = d.du(6f), horizontal = d.du(4f))
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(d.du(6f))) {
                                        EdithIcon(glyph = glyphFor(a), modifier = Modifier.size(d.du(18f)),
                                            accent = accentFor(a))
                                        BasicText(a.label, style = mono(INK, 10f, d, bold = false), maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/* ------------------------- couche vivante globale ------------------------- */

@Composable
private fun AliveLayer(d: Dsl, commsPulse: Boolean, awake: Float) {
    val inf = rememberInfiniteTransition()
    val scan by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(7000, easing = LinearEasing)))
    val pul by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing)))
    val dim = .3f + .7f * awake

    Canvas(Modifier.fillMaxSize()) {
        var y = 0f
        while (y < size.height) {
            drawLine(CYAN.copy(alpha = .02f * dim), Offset(0f, y), Offset(size.width, y), 1f)
            y += 4f * d.s
        }
        val sy = scan * (size.height + 200f * d.s) - 100f * d.s
        drawRect(
            androidx.compose.ui.graphics.Brush.verticalGradient(
                listOf(Color.Transparent, CYAN.copy(alpha = .05f * dim), Color.Transparent)
            ),
            topLeft = Offset(0f, sy), size = Size(size.width, 120f * d.s)
        )
    }
    // halo pulsant sur la puce COMMS
    if (commsPulse) {
        Canvas(d.rect(810f, 295f, 50f, 35f)) {
            val c = Offset(size.width / 2f, size.height / 2f)
            drawCircle(RED.copy(alpha = .35f * dim * (1f - pul)), (10f + 8f * pul) * d.s, c,
                style = androidx.compose.ui.graphics.drawscope.Stroke(1.5f * d.s))
        }
    }
}

/* ------------------------------ outils ----------------------------------- */

@Composable
// v40 : onClick en DERNIER paramètre pour que les lambdas finales
// (Hot(...) { ... }) se lient à onClick — onLong reste nommé.
private fun Hot(
    d: Dsl, x: Float, y: Float, w: Float, h: Float,
    onLong: (() -> Unit)? = null, onClick: () -> Unit
) {
    Box(
        d.rect(x, y, w, h).then(
            if (onLong != null) Modifier.pointerInput(Unit) {
                detectTapGestures(onTap = { onClick() }, onLongPress = { onLong() })
            } else Modifier.clickable(onClick = onClick)
        )
    )
}

private fun topApps() = listOf(
    EdithApp("Brave", packages = listOf("com.brave.browser", "com.android.chrome")),
    EdithApp("SFR Mail", packages = listOf("com.sfr.android.mail", "com.google.android.gm")),
    EdithApp("WhatsApp", packages = listOf("com.whatsapp")),
    EdithApp("Spotify", packages = listOf("com.spotify.music")),
    EdithApp("Galerie", packages = listOf("com.sec.android.gallery3d")),
    EdithApp("Caméra", packages = listOf("com.sec.android.app.camera"))
)

private fun bridgeApps() = listOf(
    EdithApp("Téléphone", packages = listOf("com.samsung.android.dialer", "com.google.android.dialer")),
    EdithApp("Messages", packages = listOf("com.samsung.android.messaging", "com.google.android.apps.messaging")),
    EdithApp("Maps", packages = listOf("com.google.android.apps.maps")),
    EdithApp("Waze", packages = listOf("com.waze")),
    EdithApp("Netflix", packages = listOf("com.netflix.mediaclient")),
    EdithApp("Calcul", packages = listOf("com.sec.android.app.calculator", "com.google.android.calculator"))
)

/* ============================================================================
   v26 — BANDES PORTRAIT (option D « cockpit complet »).
   Tout est dessine AUTOUR de la photo (jamais par-dessus).
   ============================================================================ */

@Composable
private fun BandAmbience(d: Dsl, pl: Float, pt: Float, pr: Float, pb: Float) {
    val inf = rememberInfiniteTransition()
    val rot1 by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(90000, easing = LinearEasing)))
    val rot2 by inf.animateFloat(360f, 0f, infiniteRepeatable(tween(130000, easing = LinearEasing)))
    Canvas(Modifier.fillMaxSize()) {
        val W = size.width
        val H = size.height

        // ---- grille d'ambiance (hors photo) ----
        val step = 45f * d.s
        var i = 0
        var x = 0f
        while (x <= W) {
            val c = if (i % 4 == 0) CYAN.copy(alpha = .055f) else GRAY.copy(alpha = .07f)
            drawLine(c, Offset(x, 0f), Offset(x, pt), 1f)
            drawLine(c, Offset(x, pb), Offset(x, H), 1f)
            x += step; i++
        }
        var j = 0
        var y = 0f
        while (y <= H) {
            if (y < pt || y > pb) {
                val c = if (j % 4 == 0) CYAN.copy(alpha = .055f) else GRAY.copy(alpha = .07f)
                drawLine(c, Offset(0f, y), Offset(W, y), 1f)
            }
            y += step; j++
        }

        // ---- fines scanlines (hors photo) ----
        var sy = 0f
        while (sy <= H) {
            if (sy < pt || sy > pb) {
                drawLine(CYAN.copy(alpha = .03f), Offset(0f, sy), Offset(W, sy), 1f)
            }
            sy += 5f * d.s
        }

        // ---- lueur le long des bords de la dalle ----
        for (k in 0..20) {
            val a = (1f - k / 20f) * .16f
            drawLine(CYAN.copy(alpha = a), Offset(0f, pt - 4f - k * d.s), Offset(W, pt - 4f - k * d.s), 1f)
            drawLine(CYAN.copy(alpha = a), Offset(0f, pb + 4f + k * d.s), Offset(W, pb + 4f + k * d.s), 1f)
        }
        drawLine(CYAN.copy(alpha = .45f), Offset(0f, pt - 3f * d.s), Offset(W, pt - 3f * d.s), 1.5f * d.s)
        drawLine(CYAN.copy(alpha = .45f), Offset(0f, pb + 3f * d.s), Offset(W, pb + 3f * d.s), 1.5f * d.s)
        drawLine(CYAN.copy(alpha = .30f), Offset(pl - 3f * d.s, pt), Offset(pl - 3f * d.s, pb), 1.5f * d.s)
        drawLine(CYAN.copy(alpha = .30f), Offset(pr + 3f * d.s, pt), Offset(pr + 3f * d.s, pb), 1.5f * d.s)

        // ---- equerres aux 4 coins de la photo ----
        val arm = 46f * d.s
        val ew = 4f * d.s
        val ca = CYAN.copy(alpha = .8f)
        drawLine(ca, Offset(pl + arm, pt - 14f * d.s), Offset(pl, pt - 14f * d.s), ew)
        drawLine(ca, Offset(pl + 14f * d.s, pt - 14f * d.s), Offset(pl + 14f * d.s, pt), ew)
        drawLine(ca, Offset(pr - arm, pt - 14f * d.s), Offset(pr, pt - 14f * d.s), ew)
        drawLine(ca, Offset(pr - 14f * d.s, pt - 14f * d.s), Offset(pr - 14f * d.s, pt), ew)
        drawLine(ca, Offset(pl + arm, pb + 14f * d.s), Offset(pl, pb + 14f * d.s), ew)
        drawLine(ca, Offset(pl + 14f * d.s, pb + 14f * d.s), Offset(pl + 14f * d.s, pb), ew)
        drawLine(ca, Offset(pr - arm, pb + 14f * d.s), Offset(pr, pb + 14f * d.s), ew)
        drawLine(ca, Offset(pr - 14f * d.s, pb + 14f * d.s), Offset(pr - 14f * d.s, pb), ew)

        // ---- arcs gradues animes dans les 4 coins de l'ecran ----
        val bandMin = minOf(pt, H - pb, pl, W - pr)
        if (bandMin > 60f * d.s) {
            val rr = (bandMin * .72f).coerceIn(70f * d.s, 210f * d.s)
            val corners = listOf(
                Triple(Offset(0f, 0f), 0f, 1f),
                Triple(Offset(W, 0f), 90f, -1f),
                Triple(Offset(W, H), 180f, 1f),
                Triple(Offset(0f, H), 270f, -1f)
            )
            corners.forEach { (cpt, base, dir) ->
                val dash = PathEffect.dashPathEffect(floatArrayOf(12f * d.s, 9f * d.s))
                rotate(rot1 * dir, pivot = cpt) {
                    drawArc(CYAN.copy(alpha = .38f), base + 8f, 74f, false,
                        topLeft = Offset(cpt.x - rr, cpt.y - rr), size = Size(rr * 2f, rr * 2f),
                        style = Stroke(2.5f * d.s, pathEffect = dash))
                }
                val rr2 = rr * 1.18f
                rotate(rot2 * dir, pivot = cpt) {
                    drawArc(GRAY.copy(alpha = .30f), base + 12f, 66f, false,
                        topLeft = Offset(cpt.x - rr2, cpt.y - rr2), size = Size(rr2 * 2f, rr2 * 2f),
                        style = Stroke(1.8f * d.s, pathEffect = dash))
                }
                for (k in 0..17) {
                    val ang = Math.toRadians((base + 8f + k * (74f / 17f)).toDouble())
                    val r0 = rr * .80f
                    val r1 = rr * (if (k % 3 == 0) .90f else .85f)
                    val col = if (k % 3 == 0) CYAN.copy(alpha = .35f) else GRAY.copy(alpha = .28f)
                    drawLine(col,
                        Offset(cpt.x + r0 * cos(ang).toFloat(), cpt.y + r0 * sin(ang).toFloat()),
                        Offset(cpt.x + r1 * cos(ang).toFloat(), cpt.y + r1 * sin(ang).toFloat()),
                        1.6f * d.s)
                }
            }
        }
    }
}


/* ============================================================================
   v26.8 — DESSIN DU TEMPS REEL (camoufle le soleil/nuage de la photo).
   Vectoriel EDITH anime, choisi selon la vraie meteo :
   CLEAR + jour = soleil rayonnant tournant ; CLEAR + nuit = croissant de
   lune + etoiles scintillantes ; CLOUD = double nuage ; RAIN = nuage +
   gouttes qui tombent ; SNOW = nuage + flocons qui derivent ;
   STORM = nuage sombre + eclair qui clignote.
   ============================================================================ */

@Composable
private fun WeatherDraw(d: Dsl, kind: com.yanis.arc.data.WeatherKind, isDay: Boolean, m: Modifier) {
    val inf = rememberInfiniteTransition()
    val spin by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(24000, easing = LinearEasing)))
    val fall by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing)))
    val twinkle by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Reverse))
    val boltA by inf.animateFloat(.25f, 1f, infiniteRepeatable(tween(700, easing = LinearEasing), RepeatMode.Reverse))

    Canvas(m) {
        val W = size.width
        val H = size.height
        val cx = W / 2f
        val groundY = H * .60f

        // ---------------- NUAGE (partage CLOUD / RAIN / SNOW / STORM) ----------
        fun drawCloud(dark: Color) {
            val cl = if (kind == com.yanis.arc.data.WeatherKind.STORM)
                Color(0xFF6B7480) else Color(0xFFAEB9C2)
            val r1 = W * .16f
            // nuage arriere, plus petit
            val bx = cx - W * .10f
            val by = groundY - H * .10f
            drawArc(cl.copy(alpha = .35f), -180f, 180f, false,
                topLeft = Offset(bx - r1 * .8f, by - r1 * .8f),
                size = Size(r1 * 1.6f, r1 * 1.6f), style = Stroke(1.4f * d.s))
            // nuage principal : 3 arcs + base
            val r2 = W * .20f
            val yBase = groundY
            drawArc(dark, 150f, 120f, false,
                topLeft = Offset(cx - r2 * 1.55f, yBase - r2 * 1.05f),
                size = Size(r2 * 1.5f, r2 * 1.5f), style = Stroke(2f * d.s))
            drawArc(dark, 190f, 160f, false,
                topLeft = Offset(cx - r2 * .75f, yBase - r2 * 1.75f),
                size = Size(r2 * 1.5f, r2 * 1.5f), style = Stroke(2f * d.s))
            drawArc(dark, 270f, 120f, false,
                topLeft = Offset(cx + r2 * .05f, yBase - r2 * 1.05f),
                size = Size(r2 * 1.5f, r2 * 1.5f), style = Stroke(2f * d.s))
            drawLine(dark, Offset(cx - r2 * 1.45f, yBase), Offset(cx + r2 * 1.45f, yBase), 2f * d.s)
        }

        when (kind) {
            com.yanis.arc.data.WeatherKind.CLEAR -> {
                if (isDay) {
                    // ---- SOLEIL : disque + rayons qui tournent ----
                    val rs = W * .17f
                    drawCircle(Color(0xFFFF8C1A).copy(alpha = .16f), rs * 1.9f, Offset(cx, H * .42f))
                    drawCircle(Color(0xFFFF8C1A), rs, Offset(cx, H * .42f),
                        style = Stroke(2.2f * d.s))
                    drawCircle(Color(0xFFFFD166).copy(alpha = .8f), rs * .45f, Offset(cx, H * .42f))
                    rotate(spin, pivot = Offset(cx, H * .42f)) {
                        for (i in 0 until 12) {
                            rotate(i * 30f) {
                                drawLine(
                                    Color(0xFFFFD166),
                                    Offset(cx, H * .42f - rs * 1.35f),
                                    Offset(cx, H * .42f - rs * 1.85f),
                                    1.8f * d.s)
                            }
                        }
                    }
                } else {
                    // ---- LUNE : croissant + etoiles scintillantes ----
                    val rm = W * .17f
                    val mc = Offset(cx, H * .42f)
                    drawCircle(Color(0xFFFFD166), rm, mc, style = Stroke(2.2f * d.s))
                    drawCircle(Color(0xFF0A0D12), rm * .92f,
                        Offset(mc.x + rm * .55f, mc.y - rm * .38f))
                    val starCol = Color(0xFFE9EDF0).copy(alpha = .35f + .6f * twinkle)
                    listOf(Offset(W * .16f, H * .18f), Offset(W * .82f, H * .26f),
                        Offset(W * .68f, H * .10f)).forEachIndexed { i, sp ->
                        val rr = (if (i == 1) 2.6f else 1.8f) * d.s * (.7f + .5f * twinkle)
                        drawCircle(starCol, rr, sp)
                    }
                }
            }
            com.yanis.arc.data.WeatherKind.CLOUD -> drawCloud(Color(0xFFAEB9C2))
            com.yanis.arc.data.WeatherKind.RAIN -> {
                drawCloud(Color(0xFF9AA4AD))
                // gouttes en boucle
                for (i in 0 until 4) {
                    val ph = (fall + i * .25f) % 1f
                    val gx = cx + (i - 1.5f) * W * .16f
                    val gy = groundY + ph * H * .34f
                    drawLine(Color(0xFF4DE3C2).copy(alpha = .85f * (1f - ph * .5f)),
                        Offset(gx, gy), Offset(gx - W * .03f, gy + H * .10f), 1.7f * d.s)
                }
            }
            com.yanis.arc.data.WeatherKind.SNOW -> {
                drawCloud(Color(0xFFBCC6CF))
                for (i in 0 until 3) {
                    val ph = (fall + i * .33f) % 1f
                    val gx = cx + (i - 1f) * W * .20f
                    val gy = groundY + ph * H * .32f
                    val rr = 2.4f * d.s
                    drawCircle(Color(0xFFE9EDF0).copy(alpha = .9f * (1f - ph * .5f)), rr,
                        Offset(gx, gy))
                }
            }
            com.yanis.arc.data.WeatherKind.STORM -> {
                drawCloud(Color(0xFF6B7480))
                // eclair qui clignote
                val bolt = Path().apply {
                    moveTo(cx + W * .02f, groundY + H * .02f)
                    lineTo(cx - W * .08f, groundY + H * .16f)
                    lineTo(cx + W * .00f, groundY + H * .16f)
                    lineTo(cx - W * .06f, groundY + H * .32f)
                    lineTo(cx + W * .10f, groundY + H * .12f)
                    lineTo(cx + W * .02f, groundY + H * .12f)
                    lineTo(cx + W * .09f, groundY + H * .02f)
                    close()
                }
                drawPath(bolt, Color(0xFFFFD166).copy(alpha = boltA),
                    style = Stroke(1.8f * d.s))
            }
        }
    }
}

/** Puce de la barre d'etat / du quai : cadre HUD + glyphe optionnel + label. */
@Composable
private fun BandChip(
    d: Dsl, label: String, accent: Boolean = false, alert: Boolean = false,
    glyph: EdithGlyph? = null, onClick: (() -> Unit)? = null, onLong: (() -> Unit)? = null
) {
    val bc = when {
        alert -> RED.copy(alpha = .85f)
        accent -> CYAN.copy(alpha = .8f)
        else -> GRAY.copy(alpha = .8f)
    }
    val fg = when {
        alert -> RED
        accent -> CYAN
        else -> INK
    }
    Row(
        Modifier
            .border(d.du(1f), bc)
            .background(PANEL.copy(alpha = .92f))
            .then(
                if (onLong != null) Modifier.pointerInput(Unit) {
                    detectTapGestures(onTap = { onClick?.invoke() }, onLongPress = { onLong() })
                } else Modifier.clickable(enabled = onClick != null) { onClick?.invoke() }
            )
            .padding(horizontal = d.du(13f), vertical = d.du(7f)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(d.du(6f))
    ) {
        if (glyph != null) {
            EdithIcon(glyph = glyph, modifier = Modifier.size(d.du(22f)), accent = fg, frame = false)
        }
        BasicText(label, style = mono(fg, 11f, d), maxLines = 1)
    }
}

/** Bande HAUTE : YANIS en ligne + horloge + date + capteurs reels. */
@Composable
private fun HeaderBand(
    d: Dsl,
    clock: Triple<String, String, String>,
    sys: SystemSnapshot,
    weather: WeatherNow,
    m: Modifier
) {
    Box(m) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = d.du(22f), vertical = d.du(14f)),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                BasicText("YANIS — EN LIGNE", style = mono(CYAN, 12.5f, d))
                Spacer(Modifier.height(d.du(5f)))
                BasicText(clock.first, style = mono(INK, 44f, d))
                Spacer(Modifier.height(d.du(5f)))
                Box(Modifier.width(d.du(210f)).height(d.du(1.6f)).background(GRAY.copy(alpha = .5f)))
                Spacer(Modifier.height(d.du(6f)))
                BasicText(clock.third, style = mono(DIM, 11.5f, d, bold = false), maxLines = 1)
                Spacer(Modifier.height(d.du(9f)))
                // motif de liaison (hachures decoratives, comme l'aperçu D)
                Canvas(Modifier.width(d.du(200f)).height(d.du(12f))) {
                    var xx = 0f
                    while (xx < size.width) {
                        drawLine(CYAN.copy(alpha = .3f),
                            Offset(xx, size.height), Offset(xx + 6f * d.s, 0f), 1.4f * d.s)
                        xx += 9f * d.s
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(d.du(9f))
            ) {
                BandChip(d, "BAT ${sys.batteryPct} %${if (sys.charging) " · CHARGE" else ""}", accent = true)
                BandChip(d, "${sys.network} ${"▮".repeat(sys.signalBars.coerceAtLeast(1))}")
                BandChip(d, "${weather.tempC} °C · ${weather.city.uppercase()}")
            }
        }
    }
}

/** Bande BASSE : colonnes SEMAINE / FLUX SYSTEME + console YANIS centrée sans chevauchement + quai tactile. */
@Composable
private fun DockBand(
    d: Dsl,
    sys: SystemSnapshot,
    notifCount: Int,
    music: MusicNow,
    m: Modifier,
    bandU: Float,
    anyOpen: Boolean,
    onApps: () -> Unit,
    onComms: () -> Unit,
    onMusic: () -> Unit,
    onMusicLong: (() -> Unit)? = null,
    onCloseAll: () -> Unit,
    onLock: () -> Unit,
    assistant: YanisAssistant? = null
) {
    val cal = java.util.Calendar.getInstance()
    val days = listOf("LUN", "MAR", "MER", "JEU", "VEN", "SAM", "DIM")
    val today = (cal.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7
    Box(m) {
        // v33 — colonnes SEMAINE/FLUX : seulement si la bande est haute (portrait)
        if (bandU > 200f) {
            // ---- colonne SEMAINE (gauche) ----
            Column(
                Modifier.align(Alignment.TopStart).padding(start = d.du(50f), top = d.du(16f)),
                verticalArrangement = Arrangement.spacedBy(d.du(4.5f))
            ) {
                BasicText("SEMAINE", style = mono(GRAY, 9f, d, bold = false))
                days.forEachIndexed { i, dd ->
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(d.du(5f))) {
                        Box(Modifier.size(d.du(13f), d.du(1.8f))
                            .background(if (i == today) CYAN.copy(alpha = .85f) else GRAY.copy(alpha = .45f)))
                        BasicText(dd, style = mono(if (i == today) CYAN else DIM, 10f, d,
                            bold = i == today), maxLines = 1)
                    }
                }
            }
            // ---- colonne FLUX SYSTEME (droite, valeurs reelles) ----
            Column(
                Modifier.align(Alignment.TopEnd).padding(end = d.du(50f), top = d.du(16f)),
                verticalArrangement = Arrangement.spacedBy(d.du(4.5f))
            ) {
                BasicText("FLUX SYSTEME", style = mono(GRAY, 9f, d, bold = false))
                listOf(
                    Triple("BAT", sys.batteryPct / 100f, RED),
                    Triple("MEM", sys.ramFrac, CYAN),
                    Triple("STO", sys.storageFrac, CYAN),
                    Triple("NET", sys.signalBars / 4f, CYAN)
                ).forEach { (lbl, v, col) ->
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(d.du(5f))) {
                        BasicText(lbl, style = mono(DIM, 10f, d), maxLines = 1)
                        Box(Modifier.width(d.du(34f)).height(d.du(3f)).background(GRAY.copy(alpha = .4f))) {
                            Box(
                                Modifier.width(d.du(34f * v.coerceIn(0f, 1f)))
                                    .height(d.du(3f))
                                    .background(col.copy(alpha = .85f))
                            )
                        }
                        BasicText("${(v.coerceIn(0f, 1f) * 100).roundToInt()}",
                            style = mono(INK, 9.5f, d, bold = false), maxLines = 1)
                    }
                }
            }
        }
        // ---- titre système + quai tactile ----
        val sysName: @Composable () -> Unit = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(d.du(10f))
            ) {
                Box(Modifier.size(d.du(56f), d.du(1.4f)).background(GRAY.copy(alpha = .55f)))
                Box(Modifier.size(d.du(4f)).background(RED))
                BasicText(
                    "Y.A.N.I.S",
                    style = mono(INK, 16f, d).copy(letterSpacing = d.fs(6f)),
                    maxLines = 1
                )
                Box(Modifier.size(d.du(4f)).background(RED))
                Box(Modifier.size(d.du(56f), d.du(1.4f)).background(GRAY.copy(alpha = .55f)))
            }
        }
        val quai: @Composable () -> Unit = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(d.du(12f)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BandChip(d, "APPLIS", accent = true, glyph = EdithGlyph.APPS_GRID, onClick = onApps)
                BandChip(d, "COMMS ($notifCount)", alert = notifCount > 0, glyph = EdithGlyph.MESSAGE, onClick = onComms)
                BandChip(d,
                    if (music.active) "MUSIQUE · ${music.title.take(12).uppercase()}" else "MUSIQUE",
                    accent = music.active, glyph = EdithGlyph.MUSIC, onClick = onMusic,
                    onLong = onMusicLong)
                if (anyOpen) {
                    BandChip(d, "TOUT FERMER", alert = true, onClick = onCloseAll)
                }
                BandChip(d, "VERROUILLER", glyph = EdithGlyph.LOCK, onClick = onLock)
            }
        }

        // v62 — Console YANIS descendue dans l'espace central libre de la bande basse
        // (entre SEMAINE à gauche, FLUX SYSTEME à droite, la photo au-dessus et
        // Y.A.N.I.S + quai en dessous), avec weight(1f) garantissant zéro chevauchement.
        Column(
            Modifier
                .fillMaxSize()
                .padding(
                    top = d.du(10f),
                    bottom = if (bandU > 200f) d.du(26f) else d.du(10f)
                ),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = if (bandU > 200f) d.du(140f) else d.du(18f)),
                contentAlignment = Alignment.Center
            ) {
                if (assistant != null) {
                    if (bandU > 200f) {
                        YanisTopConsole(
                            assistant = assistant,
                            orbSize = d.du((bandU - 140f).coerceIn(58f, 84f)),
                            stackedStatus = true
                        )
                    } else {
                        YanisTopConsole(
                            assistant = assistant,
                            orbSize = d.du((bandU - 78f).coerceIn(42f, 58f)),
                            stackedStatus = false
                        )
                    }
                }
            }
            if (bandU > 185f || assistant == null) {
                sysName()
                Spacer(Modifier.height(d.du(8f)))
            }
            quai()
        }
    }
}

/** Panneau a coins chanfreins (style HUD photo) pour le cadran meteo. */
private class TechShape : androidx.compose.ui.graphics.Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        density: androidx.compose.ui.unit.Density
    ): androidx.compose.ui.graphics.Outline {
        val c = size.minDimension * .10f
        val path = Path().apply {
            moveTo(c, 0f)
            lineTo(size.width - c, 0f)
            lineTo(size.width, c)
            lineTo(size.width, size.height - c)
            lineTo(size.width - c, size.height)
            lineTo(c, size.height)
            lineTo(0f, size.height - c)
            lineTo(0f, c)
            close()
        }
        return androidx.compose.ui.graphics.Outline.Generic(path)
    }
}

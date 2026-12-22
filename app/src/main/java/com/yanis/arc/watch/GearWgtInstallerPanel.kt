package com.yanis.arc.watch

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yanis.arc.ui.theme.LocalYanis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private val wgtTitleStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontWeight = FontWeight.Bold,
    fontSize = 9.sp,
    letterSpacing = 1.8.sp
)

private val wgtNoteStyle = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontSize = 11.sp,
    lineHeight = 15.sp
)

/**
 * v79 — Panneau Montre Gear S3 centré sur le vrai Hologramme YANIS 3D animé :
 *  1) Suppression du cadran « Photo+ » et des boutons « Copier » inutiles sur montre.
 *  2) Projection directe 1-clic de l'Hologramme YANIS 3D (`edith_model` plein écran rond 360×360,
 *     balancement 3D, anneaux Or/Cyan, réticule réacteur thoracique, scanline, heure et commandes
 *     lunette/voix) dans Samsung Internet sur la Gear S3.
 *  3) Guide intégré d'accès instantané en 0,5 s (Double appui bouton bas de la Gear S3 → Internet,
 *     ou Widget Signets à 1 cran de lunette du cadran).
 *  4) Section repliable pour installer d'autres applis Tizen 4.0 en Bluetooth avec barre de progression.
 */
@Composable
fun GearWgtInstallerPanel(
    ctx: Context,
    onServerAutoStarted: () -> Unit = {}
) {
    val y = LocalYanis.current
    val scope = rememberCoroutineScope()

    var watchIp by remember { mutableStateOf(GearWatchPrefs.watchIp(ctx)) }
    var busy by remember { mutableStateOf(false) }
    var stepLog by remember { mutableStateOf<String?>(null) }
    var rawWatchLog by remember { mutableStateOf<String?>(null) }
    var isErrorLog by remember { mutableStateOf(false) }

    var activeBtApk by remember { mutableStateOf<GearBluetoothCompanionApk.SavedCompanionApk?>(null) }
    var btProgressFraction by remember { mutableStateOf(0f) }
    var btProgressLabel by remember { mutableStateOf<String?>(null) }
    var btTrackingActive by remember { mutableStateOf(false) }
    var btWatchJob by remember { mutableStateOf<Job?>(null) }

    var showBtCatalog by remember { mutableStateOf(false) }
    val artifactCache = remember { mutableMapOf<String, GearArchiveCatalog.DownloadedArtifact>() }
    var archiveQuery by remember { mutableStateOf("") }
    var archiveResults by remember { mutableStateOf<List<GearArchiveCatalog.CatalogItem>>(emptyList()) }

    fun ensureLocalServerRunning() {
        if (!GearWatchPrefs.isLocalServerEnabled(ctx)) {
            GearWatchPrefs.setLocalServerEnabled(ctx, true)
            GearLocalServer.sync(ctx)
            onServerAutoStarted()
        } else if (!GearLocalServer.isRunning) {
            GearLocalServer.sync(ctx)
        }
    }

    LaunchedEffect(Unit) {
        ensureLocalServerRunning()
    }

    DisposableEffect(Unit) {
        onDispose {
            btWatchJob?.cancel()
        }
    }

    fun pushStep(msg: String) {
        scope.launch(Dispatchers.Main) {
            stepLog = msg
        }
    }

    fun formatSize(bytes: Long): String =
        if (bytes >= 1024L * 1024L) {
            String.format(Locale.FRANCE, "%.1f Mo", bytes / (1024.0 * 1024.0))
        } else {
            "${(bytes / 1024L).coerceAtLeast(1L)} Ko"
        }

    fun currentFoldIp(): String? =
        GearWatchPrefs.bestFoldIpForWatch(watchIp.trim())
            ?: GearWatchPrefs.localIpv4Addresses().firstOrNull()

    fun startBluetoothProgressMonitor(saved: GearBluetoothCompanionApk.SavedCompanionApk) {
        btWatchJob?.cancel()
        btTrackingActive = true
        btProgressFraction = 0.02f
        val totalBytes = saved.pkgSizeBytes.toLong().coerceAtLeast(1L)
        val estSec = saved.estimatedBluetoothSeconds.coerceAtLeast(15)
        btProgressLabel = "En attente de ton clic « Installer » sur « ${saved.downloadFileName} » dans Mes fichiers…"

        btWatchJob = scope.launch {
            val startElapsed = SystemClock.elapsedRealtime()
            var sawAnyWatchBytes = false
            var zeroByteChecks = 0

            while (isActive) {
                val elapsedSec = ((SystemClock.elapsedRealtime() - startElapsed) / 1000L).toInt()
                val ip = watchIp.trim()

                val snap = if (ip.isNotBlank()) {
                    GearSdbClient.probeBluetoothDelivery(
                        ctx = ctx,
                        watchIp = ip,
                        expectedPackageId = saved.tizenMeta.packageId
                    )
                } else {
                    GearSdbClient.BluetoothDeliverySnapshot(false, null, null, 0L)
                }

                if (snap.installedVersion != null) {
                    btProgressFraction = 1f
                    btTrackingActive = false
                    btProgressLabel = "✓ 100 % — « ${saved.tizenMeta.displayName} » (v${snap.installedVersion}) est INSTALLÉ sur ta Gear S3 !"
                    isErrorLog = false
                    stepLog = btProgressLabel
                    break
                }

                if (snap.watchReachable) {
                    if (snap.receivingBytes > 0L) {
                        sawAnyWatchBytes = true
                        val frac = (snap.receivingBytes.toFloat() / totalBytes.toFloat()).coerceIn(0.03f, 0.96f)
                        val pct = (frac * 100f).toInt()
                        btProgressFraction = frac
                        btProgressLabel = "📲 Transfert Bluetooth réel sur la Gear S3 : ${formatSize(snap.receivingBytes)} / ${formatSize(totalBytes)} ($pct %)"
                    } else if (sawAnyWatchBytes) {
                        btProgressFraction = 0.98f
                        btProgressLabel = "⚙ Fichier reçu à 100 % sur la montre — installation Tizen en cours…"
                    } else {
                        zeroByteChecks++
                        if (zeroByteChecks >= 14) {
                            btProgressFraction = 0f
                            btProgressLabel = "⚠ 0 octet reçu après ${elapsedSec}s : vérifie que « ${saved.downloadFileName} » est installé dans Mes fichiers et que Galaxy Wearable est ouvert."
                        } else {
                            btProgressFraction = 0.04f
                            btProgressLabel = "Sonde montre active (${elapsedSec}s) : installe « ${saved.downloadFileName} » dans Mes fichiers (${formatSize(totalBytes)})…"
                        }
                    }
                } else {
                    val frac = (elapsedSec.toFloat() / estSec.toFloat()).coerceIn(0.03f, 0.95f)
                    val pct = (frac * 100f).toInt()
                    val rem = (estSec - elapsedSec).coerceAtLeast(0)
                    btProgressFraction = frac
                    btProgressLabel = if (rem > 0) {
                        "📲 Estimation transfert Bluetooth (${formatSize(totalBytes)}) : ~$pct % · reste ~${rem}s"
                    } else {
                        "⏱ Délai Bluetooth écoulé pour ${formatSize(totalBytes)} — vérifie tes applis dans Galaxy Wearable."
                    }
                    if (elapsedSec >= estSec + 25) {
                        btTrackingActive = false
                        break
                    }
                }

                delay(2_500L)
            }
        }
    }

    fun runScanWatchIp() {
        if (busy) return
        busy = true
        isErrorLog = false
        rawWatchLog = null
        scope.launch {
            try {
                val found = GearSdbClient.scanForWatchIp(ctx, onStep = ::pushStep).getOrThrow()
                watchIp = found
                isErrorLog = false
                stepLog = "✓ Gear S3 détectée à l'adresse $found !"
            } catch (e: Exception) {
                isErrorLog = true
                stepLog = e.message ?: "Aucune montre trouvée sur le réseau."
            } finally {
                busy = false
            }
        }
    }

    fun runProjectHologram() {
        if (busy) return
        ensureLocalServerRunning()
        busy = true
        isErrorLog = false
        rawWatchLog = null
        scope.launch {
            try {
                var ip = watchIp.trim()
                if (ip.isBlank()) {
                    ip = GearSdbClient.scanForWatchIp(ctx, onStep = ::pushStep).getOrThrow()
                    watchIp = ip
                }
                val foldIp = GearWatchPrefs.bestFoldIpForWatch(ip)
                    ?: GearWatchPrefs.localIpv4Addresses().firstOrNull()
                    ?: throw IllegalStateException("Active le Wi-Fi ou le partage de connexion sur le Z Fold 5.")
                val port = GearWatchPrefs.serverPort(ctx)
                val shortDisp = "$foldIp:$port"
                val url = "http://$foldIp:$port/?token=${GearWatchPrefs.watchToken(ctx)}"

                var resAttempt = GearSdbClient.openWebUiOnWatch(
                    ctx = ctx,
                    watchIp = ip,
                    targetUrl = url,
                    shortDisplayUrl = shortDisp,
                    onStep = ::pushStep
                )

                // Si l'IP de la montre a changé, re-scanne automatiquement !
                if (resAttempt.isFailure) {
                    val freshIp = GearSdbClient.scanForWatchIp(ctx, onStep = ::pushStep).getOrNull()
                    if (!freshIp.isNullOrBlank() && freshIp != ip) {
                        watchIp = freshIp
                        resAttempt = GearSdbClient.openWebUiOnWatch(
                            ctx = ctx,
                            watchIp = freshIp,
                            targetUrl = url,
                            shortDisplayUrl = shortDisp,
                            onStep = ::pushStep
                        )
                    }
                }

                val res = resAttempt.getOrThrow()
                val latestSavedIp = GearWatchPrefs.watchIp(ctx)
                if (latestSavedIp.isNotBlank() && latestSavedIp != watchIp) {
                    watchIp = latestSavedIp
                }

                isErrorLog = !res.verifiedOpened
                stepLog = res.summary
                rawWatchLog = res.rawLog.ifBlank { null }
            } catch (e: Exception) {
                isErrorLog = true
                val fIp = currentFoldIp()
                val p = GearWatchPrefs.serverPort(ctx)
                stepLog = buildString {
                    append(e.message ?: "Impossible de réveiller Samsung Internet à distance.")
                    if (fIp != null) {
                        append("\n→ Si Samsung Internet est déjà ouvert sur ta montre, recharge simplement ta page ($fIp:$p) : c'est déjà ton Hologramme 3D !")
                    }
                }
            } finally {
                busy = false
            }
        }
    }

    fun openHologramOnFoldBrowser() {
        ensureLocalServerRunning()
        val fIp = currentFoldIp()
        if (fIp == null) {
            isErrorLog = true
            stepLog = "Active d'abord le Wi-Fi ou le Partage de connexion sur le Z Fold 5."
            return
        }
        val port = GearWatchPrefs.serverPort(ctx)
        val url = "http://$fIp:$port/"
        val openedSBrowser = runCatching {
            val sIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                setPackage("com.sec.android.app.sbrowser")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(sIntent)
            true
        }.getOrDefault(false)

        if (!openedSBrowser) {
            runCatching {
                val generic = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(generic)
            }
        }
        isErrorLog = false
        stepLog = if (openedSBrowser) {
            "✓ Hologramme 360° ouvert dans Samsung Internet sur ton Z Fold 5 ! Touche l'étoile ☆ (Favoris) pour le synchroniser automatiquement dans les Signets de ta Gear S3."
        } else {
            "✓ Aperçu de ton Hologramme 360° ouvert ($fIp:$port)."
        }
    }

    fun buildAndOpenBluetoothApk(fileName: String, bytes: ByteArray) {
        if (busy) return
        busy = true
        isErrorLog = false
        rawWatchLog = null
        scope.launch {
            try {
                val saved = GearBluetoothCompanionApk.createAndSaveToDownloads(
                    ctx = ctx,
                    fileNameHint = fileName,
                    pkgBytes = bytes,
                    onStep = ::pushStep
                ).getOrThrow()

                activeBtApk = saved
                isErrorLog = false
                val szStr = formatSize(saved.pkgSizeBytes.toLong())
                stepLog = "✓ « ${saved.downloadFileName} » ($szStr) prêt dans Téléchargements !\nInstalle-le dans « Mes fichiers », puis suis la progression Bluetooth ci-dessus."
                startBluetoothProgressMonitor(saved)
            } catch (e: Exception) {
                isErrorLog = true
                stepLog = e.message ?: "Impossible de créer le paquet Bluetooth."
            } finally {
                busy = false
            }
        }
    }

    suspend fun getOrDownloadCompatibleArtifact(item: GearArchiveCatalog.CatalogItem): GearArchiveCatalog.DownloadedArtifact {
        artifactCache[item.packageId]?.let { return it }
        val dl = GearArchiveCatalog.downloadPackage(item, onStep = ::pushStep).getOrThrow()
        artifactCache[item.packageId] = dl
        return dl
    }

    fun runCatalogItemBluetooth(item: GearArchiveCatalog.CatalogItem) {
        if (busy) return
        busy = true
        isErrorLog = false
        rawWatchLog = null
        scope.launch {
            try {
                val dl = getOrDownloadCompatibleArtifact(item)
                busy = false
                buildAndOpenBluetoothApk(fileName = dl.fileName, bytes = dl.bytes)
            } catch (e: Exception) {
                busy = false
                isErrorLog = true
                stepLog = e.message ?: "Échec du téléchargement depuis Tizen Archive."
            }
        }
    }

    fun runArchiveSearch(kind: String?) {
        if (busy) return
        busy = true
        isErrorLog = false
        rawWatchLog = null
        scope.launch {
            try {
                pushStep("Recherche dans le catalogue Samsung Store (filtré Tizen ≤ 4.0)…")
                val list = GearArchiveCatalog.search(query = archiveQuery, kind = kind).getOrThrow()
                archiveResults = list.take(12)
                isErrorLog = false
                stepLog = if (list.isEmpty()) {
                    "Aucun résultat pour « $archiveQuery »."
                } else {
                    "✓ ${list.size} paquet(s) trouvés."
                }
            } catch (e: Exception) {
                isErrorLog = true
                stepLog = e.message ?: "Impossible de joindre Tizen Archive."
            } finally {
                busy = false
            }
        }
    }

    fun resolvePickedName(uri: Uri): String {
        runCatching {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val n = c.getString(0)?.trim().orEmpty()
                    if (n.isNotEmpty()) return n
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "watch_pkg.tpk" } ?: "watch_pkg.tpk"
    }

    val externalPkgPickerBt = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null || busy) return@rememberLauncherForActivityResult
        val pickedName = resolvePickedName(uri)
        busy = true
        isErrorLog = false
        scope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) {
                    ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("Impossible de lire le fichier sélectionné.")
                }
                busy = false
                buildAndOpenBluetoothApk(fileName = pickedName, bytes = bytes)
            } catch (e: Exception) {
                busy = false
                isErrorLog = true
                stepLog = e.message ?: "Échec lecture du fichier."
            }
        }
    }

    val foldIpDisplay = currentFoldIp()
    val portDisplay = GearWatchPrefs.serverPort(ctx)

    Spacer(Modifier.height(10.dp))
    Column(
        Modifier
            .fillMaxWidth()
            .border(BorderStroke(1.dp, Color(0xFFF5B841).copy(alpha = 0.70f)), RoundedCornerShape(8.dp))
            .background(y.bg1)
            .padding(11.dp)
    ) {
        Text(
            "HOLOGRAMME YANIS 3D SUR TA GEAR S3",
            style = wgtTitleStyle,
            color = Color(0xFFF5B841)
        )
        Spacer(Modifier.height(5.dp))
        Text(
            "Affiche ton vrai Hologramme YANIS animé plein écran 360×360 (ton armure + réacteur + anneaux Or/Cyan + faisceau scan + heure + commandes lunette & micro). La page déjà ouverte sur ta montre se transforme automatiquement en Hologramme dès le rafraîchissement !",
            style = wgtNoteStyle,
            color = y.ink
        )

        if (foldIpDisplay != null) {
            Spacer(Modifier.height(7.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .border(BorderStroke(1.dp, y.holo.copy(alpha = 0.45f)), RoundedCornerShape(6.dp))
                    .background(y.bg0)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Adresse directe (zéro code PIN) :", style = wgtNoteStyle, color = y.inkDim)
                Text(
                    text = "$foldIpDisplay:$portDisplay",
                    style = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    ),
                    color = Color(0xFF39E58C)
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        WgtPillButton(
            label = "✨ PROJETER L'HOLOGRAMME SUR MA MONTRE (1 CLIC)",
            accent = Color(0xFFF5B841),
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        ) {
            runProjectHologram()
        }

        Spacer(Modifier.height(6.dp))
        WgtPillButton(
            label = "⭐ APERÇU & FAVORI AUTO DANS SAMSUNG INTERNET DU FOLD",
            accent = Color(0xFF35D6FF),
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        ) {
            openHologramOnFoldBrowser()
        }

        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = watchIp,
                onValueChange = { v ->
                    watchIp = v
                    GearWatchPrefs.setWatchIp(ctx, v)
                },
                label = { Text("IP Wi-Fi Gear S3 (auto)", fontSize = 10.sp) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Done
                ),
                modifier = Modifier.weight(1f),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = y.ink,
                    unfocusedTextColor = y.ink,
                    focusedBorderColor = y.holo,
                    unfocusedBorderColor = y.line,
                    focusedLabelColor = y.holo,
                    unfocusedLabelColor = y.inkDim
                )
            )
            WgtPillButton(
                label = "🔍 SCAN",
                accent = Color(0xFF35D6FF),
                enabled = !busy
            ) {
                runScanWatchIp()
            }
        }

        // Encadré astuce : comment y aller en 0,5 seconde sur la Gear S3 sans chercher dans 10 pages d'applis
        Spacer(Modifier.height(8.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .border(BorderStroke(1.dp, Color(0xFFF5B841).copy(alpha = 0.40f)), RoundedCornerShape(6.dp))
                .background(y.bg0)
                .padding(9.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                "⚡ GARDER L'HOLOGRAMME À L'ÉCRAN SUR TA GEAR S3",
                style = wgtTitleStyle,
                color = Color(0xFFF5B841)
            )
            Text(
                "1) Pour empêcher l'ancien cadran de revenir dès que l'écran s'éteint : sur ta montre ouvre Paramètres → Affichage → Afficher la dernière application → choisis « Dans l'heure » (au lieu de 20 secondes).",
                style = wgtNoteStyle,
                color = y.ink
            )
            Text(
                "2) Pour l'ouvrir à tout moment en 0,5 s : Paramètres → Avancé → Double appui sur touche Accueil → « Internet ».",
                style = wgtNoteStyle,
                color = y.inkDim
            )
        }

        // Jauge de progression Bluetooth en direct
        activeBtApk?.let { saved ->
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .border(BorderStroke(1.dp, Color(0xFF35D6FF)), RoundedCornerShape(6.dp))
                    .background(y.bg0)
                    .padding(10.dp)
            ) {
                Text(
                    "PROGRESSION BLUETOOTH EN DIRECT · ${saved.tizenMeta.displayName.uppercase()}",
                    style = wgtTitleStyle,
                    color = Color(0xFF35D6FF)
                )
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { btProgressFraction.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp),
                    color = Color(0xFF39E58C),
                    trackColor = y.line
                )
                btProgressLabel?.let { lbl ->
                    Spacer(Modifier.height(6.dp))
                    Text(lbl, style = wgtNoteStyle, color = y.ink)
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    WgtPillButton(
                        label = "📂 MES FICHIERS",
                        accent = Color(0xFF39E58C),
                        enabled = !busy,
                        modifier = Modifier.weight(1f)
                    ) {
                        GearBluetoothCompanionApk.openDownloadsInMyFiles(ctx)
                    }
                    WgtPillButton(
                        label = "⌚ WEARABLE",
                        accent = Color(0xFFF5B841),
                        enabled = !busy,
                        modifier = Modifier.weight(1f)
                    ) {
                        GearBluetoothCompanionApk.openGalaxyWearable(ctx)
                    }
                    WgtPillButton(
                        label = if (btTrackingActive) "🔄 RELANCER" else "▶ SUIVRE",
                        accent = Color(0xFF35D6FF),
                        enabled = !busy,
                        modifier = Modifier.weight(1f)
                    ) {
                        startBluetoothProgressMonitor(saved)
                    }
                }
            }
        }

        stepLog?.let { msg ->
            Spacer(Modifier.height(8.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .border(
                        BorderStroke(
                            1.dp,
                            if (isErrorLog) Color(0xFFFF5E6C) else Color(0xFF39E58C)
                        ),
                        RoundedCornerShape(6.dp)
                    )
                    .background(y.bg0)
                    .padding(9.dp)
            ) {
                Text(
                    text = msg,
                    style = wgtNoteStyle,
                    color = if (isErrorLog) Color(0xFFFF8A93) else y.ink
                )
                rawWatchLog?.let { raw ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = raw.take(600),
                        style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 9.5.sp),
                        color = y.inkDim
                    )
                }
            }
        }

        // Section repliable : autres applis Bluetooth Tizen 4.0
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .border(BorderStroke(1.dp, y.line), RoundedCornerShape(6.dp))
                .background(y.bg0)
                .clickable { showBtCatalog = !showBtCatalog }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "AUTRES APPLIS MONTRE EN BLUETOOTH (.TPK / .WGT)",
                style = wgtTitleStyle,
                color = y.holo
            )
            Text(
                if (showBtCatalog) "▲" else "▼",
                style = wgtNoteStyle,
                color = y.inkDim
            )
        }

        if (showBtCatalog) {
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = archiveQuery,
                onValueChange = { archiveQuery = it },
                label = { Text("Chercher (Calculator, Timer, Weather…)", fontSize = 10.5.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = y.ink,
                    unfocusedTextColor = y.ink,
                    focusedBorderColor = y.holo,
                    unfocusedBorderColor = y.line,
                    focusedLabelColor = y.holo,
                    unfocusedLabelColor = y.inkDim
                )
            )
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                WgtPillButton(
                    label = "CADRANS",
                    accent = Color(0xFFF5B841),
                    enabled = !busy,
                    modifier = Modifier.weight(1f)
                ) {
                    runArchiveSearch(kind = "watchface")
                }
                WgtPillButton(
                    label = "APPLIS",
                    accent = Color(0xFF35D6FF),
                    enabled = !busy,
                    modifier = Modifier.weight(1f)
                ) {
                    runArchiveSearch(kind = "app")
                }
                WgtPillButton(
                    label = "FICHIER",
                    accent = Color(0xFF39E58C),
                    enabled = !busy,
                    modifier = Modifier.weight(1f)
                ) {
                    externalPkgPickerBt.launch(arrayOf("*/*"))
                }
            }

            if (archiveResults.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .border(BorderStroke(1.dp, y.line), RoundedCornerShape(4.dp))
                        .background(y.bg0)
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (item in archiveResults) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = item.name,
                                    style = wgtNoteStyle,
                                    color = y.ink,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${item.packageId}${item.latestVersion?.let { " · v$it" }.orEmpty()}",
                                    style = wgtNoteStyle,
                                    color = y.inkDim
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            WgtPillButton(
                                label = "📲 BT",
                                accent = Color(0xFF39E58C),
                                enabled = !busy
                            ) {
                                runCatalogItemBluetooth(item)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WgtPillButton(
    label: String,
    accent: Color,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val borderCol = if (enabled) accent else accent.copy(alpha = 0.35f)
    val textCol = if (enabled) accent else accent.copy(alpha = 0.45f)
    Box(
        modifier = modifier
            .border(BorderStroke(1.dp, borderCol), RoundedCornerShape(6.dp))
            .background(accent.copy(alpha = if (enabled) 0.12f else 0.04f), RoundedCornerShape(6.dp))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 10.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 10.5.sp,
                letterSpacing = 0.7.sp
            ),
            color = textCol
        )
    }
}

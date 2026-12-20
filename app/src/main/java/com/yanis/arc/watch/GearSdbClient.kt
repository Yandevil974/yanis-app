package com.yanis.arc.watch

import android.content.Context
import android.util.Base64
import com.yanis.arc.ai.SecureStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.math.BigInteger
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipInputStream
import javax.crypto.Cipher

/**
 * Client réseau SDB (Samsung Debug Bridge, TCP port 26101) pur Kotlin (v64).
 *
 * Permet au Z Fold 5 de dialoguer directement en Wi-Fi / partage de connexion avec la Gear S3 :
 * - Handshake `CNXN` + authentification RSA-2048 (`AUTH_SIGNATURE` / `AUTH_PUBLICKEY` 524 octets) ;
 * - Lecture des capacités (`capability:`) et du DUID réel de la montre (`0 getduidgadget` / `0 getduid`) ;
 * - Transfert binaire `sync:` (`SEND` / `DATA` / `DONE`) du `device-profile.xml` et des paquets `.wgt` signés ;
 * - Installation réelle via `pkgcmd -i -t wgt -p <chemin> -q` avec retour exact de la montre.
 */
object GearSdbClient {

    const val SDB_PORT = 26101

    private const val CMD_CNXN = 0x4E584E43 // 'CNXN'
    private const val CMD_AUTH = 0x48545541 // 'AUTH'
    private const val CMD_OPEN = 0x4E45504F // 'OPEN'
    private const val CMD_OKAY = 0x59414B4F // 'OKAY'
    private const val CMD_WRTE = 0x45545257 // 'WRTE'
    private const val CMD_CLSE = 0x45534C43 // 'CLSE'

    private const val SDB_VERSION = 0x01000000
    private const val DEFAULT_MAX_PAYLOAD = 4096

    private const val AUTH_TOKEN = 1
    private const val AUTH_SIGNATURE = 2
    private const val AUTH_RSAPUBLICKEY = 3

    private const val SECURE_SDB_PRIV = "gear_sdb_host_priv_b64"
    private const val SECURE_SDB_PUB = "gear_sdb_host_pub_b64"

    // Préfixe ASN.1 DigestInfo SHA-1 standard pour signature ADB/SDB brute sur jeton de 20 octets
    private val SHA1_DIGEST_INFO = byteArrayOf(
        0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2B, 0x0E, 0x03, 0x02,
        0x1A, 0x05, 0x00, 0x04, 0x14
    )

    data class WatchSdbInfo(
        val duid: String,
        val deviceName: String,
        val platformVersion: String,
        val sdkToolPath: String
    )

    data class InstallOutcome(
        val success: Boolean,
        val rawLog: String,
        val summary: String
    )

    private data class SdbFrame(
        val command: Int,
        val arg0: Int,
        val arg1: Int,
        val payload: ByteArray
    )

    // ------------------------------------------------------------------
    // API haut niveau appelée par l'écran Réglages Montre
    // ------------------------------------------------------------------

    suspend fun readDuidAndInfo(
        ctx: Context,
        watchIp: String,
        port: Int = SDB_PORT,
        onStep: (String) -> Unit = {}
    ): Result<WatchSdbInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val host = sanitizeHost(watchIp)
            withConnectedSession(ctx, host, port, onStep) { session ->
                onStep("Lecture des capacités Tizen de la montre…")
                val caps = session.readCapabilities()
                val model = caps["product_model"]
                    ?: caps["device_name"]
                    ?: caps["utsname_nodename"]
                    ?: "Gear S3"
                val ver = caps["platform_version"] ?: "4.0"
                val sdkPath = caps["sdk_toolpath"]?.takeIf { it.isNotBlank() }
                    ?: "/home/owner/share/tmp/sdk_tools"

                onStep("Lecture du DUID matériel de la montre…")
                val secureProto = caps["secure_protocol"]?.trim()?.lowercase() in setOf("enabled", "true", "yes", "1")
                // Sur Gear S3 / Galaxy Watch (Tizen 4.0, secure_protocol=disabled), la commande
                // officielle Samsung (samsung-duid.js) est `/opt/etc/duid-gadget 2.0 2> /dev/null`.
                val duidCandidates = if (!secureProto) {
                    listOf(
                        "/opt/etc/duid-gadget 2.0 2> /dev/null",
                        "/opt/etc/duid-gadget 1.0 2> /dev/null",
                        "/opt/etc/duid-gadget 2> /dev/null",
                        "vconftool get -t string db/setting/duid 2> /dev/null",
                        "0 getduid",
                        "0 getduidgadget"
                    )
                } else {
                    listOf(
                        "0 getduid",
                        "0 getduidgadget",
                        "/opt/etc/duid-gadget 2.0 2> /dev/null"
                    )
                }
                var foundDuid = caps["duid"].orEmpty().trim()
                val probeTraces = ArrayList<String>()
                for (cmd in duidCandidates) {
                    if (isPlausibleDuid(foundDuid)) break
                    val out = runCatching { session.runShell(cmd) }.getOrDefault("")
                    val clean = extractDuidLine(out)
                    if (isPlausibleDuid(clean)) {
                        foundDuid = clean
                        break
                    } else if (out.isNotBlank()) {
                        probeTraces.add("${cmd.substringBefore(" 2>")}: ${out.trim().take(60)}")
                    }
                }

                if (!isPlausibleDuid(foundDuid)) {
                    val detail = if (probeTraces.isEmpty()) "aucune sortie" else probeTraces.joinToString(" | ")
                    error(
                        "Connecté à la montre ($model, Tizen $ver), mais impossible de lire le DUID ($detail)."
                    )
                }

                GearWatchPrefs.setWatchIp(ctx, host)
                GearWatchPrefs.setWatchDuid(ctx, foundDuid)
                WatchSdbInfo(
                    duid = foundDuid,
                    deviceName = model,
                    platformVersion = ver,
                    sdkToolPath = sdkPath
                )
            }
        }
    }

    suspend fun installSignedWgt(
        ctx: Context,
        watchIp: String,
        wgtFileName: String,
        signedWgtBytes: ByteArray,
        deviceProfileXml: String,
        chainDiagnostic: String = "",
        includeWatchStoreProbe: Boolean = true,
        port: Int = SDB_PORT,
        onStep: (String) -> Unit = {}
    ): Result<InstallOutcome> = withContext(Dispatchers.IO) {
        runCatching {
            val host = sanitizeHost(watchIp)

            // 1. Lecture du dossier temporaire SDK de la montre dans une session dédiée
            val sdkPath = withConnectedSession(ctx, host, port, onStep) { session ->
                val caps = session.readCapabilities()
                val dir = (caps["sdk_toolpath"]?.takeIf { it.isNotBlank() }
                    ?: "/home/owner/share/tmp/sdk_tools").trimEnd('/')
                runCatching {
                    if (deviceProfileXml.isBlank()) {
                        session.runShell("mkdir -p $dir && rm -f $dir/device-profile.xml")
                    } else {
                        session.runShell("mkdir -p $dir")
                    }
                }
                dir
            }

            // 2. Si device-profile.xml est disponible (réponse XML API v1), dépôt préalable sur la montre
            if (deviceProfileXml.isNotBlank()) {
                onStep("Synchronisation du profil d'autorisation Samsung (device-profile.xml)…")
                val xmlBytes = deviceProfileXml.toByteArray(Charsets.UTF_8)
                runCatching {
                    withConnectedSession(ctx, host, port, {}) { s ->
                        s.pushFile(xmlBytes, "$sdkPath/device-profile.xml")
                        runCatching { s.runShell("chmod 644 $sdkPath/device-profile.xml") }
                    }
                }
            }

            // 3. Transfert binaire du paquet .wgt signé (trames <= 4000 octets, MAX_PAYLOAD sdbd = 4096)
            val safeName = wgtFileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val candidateDirs = listOf(sdkPath, "/home/owner/share/tmp/sdk_tools", "/opt/usr/apps/tmp", "/tmp").distinct()
            var remoteWgt = "$sdkPath/$safeName"
            var pushedOk = false
            var lastPushErr: Throwable? = null

            onStep("Transfert de $safeName (${signedWgtBytes.size / 1024} Ko) vers la Gear S3…")
            for (dir in candidateDirs) {
                val target = "${dir.trimEnd('/')}/$safeName"
                val attempt = runCatching {
                    withConnectedSession(ctx, host, port, {}) { session ->
                        session.pushFile(signedWgtBytes, target)
                    }
                }
                if (attempt.isSuccess) {
                    remoteWgt = target
                    pushedOk = true
                    break
                } else {
                    lastPushErr = attempt.exceptionOrNull()
                }
            }
            if (!pushedOk) {
                throw (lastPushErr ?: IllegalStateException("Impossible de transférer $safeName sur la montre."))
            }

            // 4. Installation réelle via pkgcmd dans une session propre
            onStep("Installation Tizen sur la Gear S3 (pkgcmd)…")
            val log = withConnectedSession(ctx, host, port, {}) { session ->
                runCatching { session.runShell("chmod 644 $remoteWgt") }
                var out = session.runShell("pkgcmd -i -t wgt -p $remoteWgt -q")
                if (out.contains("not found", ignoreCase = true)) {
                    out = session.runShell("/usr/bin/pkgcmd -i -t wgt -p $remoteWgt -q")
                }
                val certRejected = out.contains("-12") ||
                    out.contains("-14") ||
                    out.contains("certificate", ignoreCase = true) ||
                    out.contains("SIGNATURE", ignoreCase = true)
                if (certRejected) {
                    val watchCerts = if (includeWatchStoreProbe) {
                        runCatching {
                            session.runShell(
                                "(grep -aohE '(Samsung Tizen|Tizen Studio|Tizen Public|Tizen Developers|VD DEVELOPER)[A-Za-z0-9 _-]{0,36}' " +
                                    "/opt/share/cert-svc/* /opt/share/cert-svc/*/* /opt/dbspace/*cert* /usr/share/ca-certificates/* /usr/share/ca-certificates/*/* /etc/ssl/certs/* 2>/dev/null " +
                                    "|| find /opt/share /usr/share /etc -maxdepth 4 \\( -iname '*code-sign*' -o -iname '*cert-svc*' -o -iname '*wgt*' -o -iname '*distributor*' \\) 2>/dev/null) " +
                                    "| sort -u | head -n 18"
                            )
                        }.getOrDefault("").trim()
                    } else {
                        ""
                    }
                    out = buildString {
                        append(out.trim())
                        if (chainDiagnostic.isNotBlank()) append("\n[Chaîne locale] ").append(chainDiagnostic)
                        if (watchCerts.isNotBlank()) {
                            append("\n[Racines montre] ").append(
                                watchCerts.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ; ")
                            )
                        }
                    }
                }
                runCatching { session.runShell("rm -f $remoteWgt") }
                out
            }

            val lower = log.lowercase()
            val ok = (lower.contains("val[ok]") || lower.contains("processing result : ok")) &&
                !lower.contains("val[fail]")
            val summary = if (ok) {
                "✓ Installation réussie sur la Gear S3 ($safeName)."
            } else {
                explainPkgcmdFailure(log)
            }
            InstallOutcome(success = ok, rawLog = log.trim(), summary = summary)
        }
    }

    data class ExternalPkgInfo(
        val pkgType: String, // "tpk" ou "wgt"
        val hasDistributorSig: Boolean,
        val signerSummary: String,
        val notBeforeFr: String?,
        val notAfterFr: String?,
        val isExpiredNow: Boolean,
        val suggestedWatchDateFr: String?
    )

    fun inspectExternalTizenPackage(fileName: String, bytes: ByteArray): ExternalPkgInfo {
        var hasManifestTpk = fileName.lowercase().endsWith(".tpk")
        var hasConfigWgt = fileName.lowercase().endsWith(".wgt")
        var sig1Xml: String? = null
        var authorSigXml: String? = null

        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entryCount = 0
            while (true) {
                val e = zis.nextEntry ?: break
                entryCount++
                val n = e.name.replace('\\', '/').trimStart('/')
                when {
                    n.equals("tizen-manifest.xml", ignoreCase = true) -> hasManifestTpk = true
                    n.equals("config.xml", ignoreCase = true) -> hasConfigWgt = true
                    n.equals("signature1.xml", ignoreCase = true) -> {
                        val bos = ByteArrayOutputStream()
                        val buf = ByteArray(4096)
                        while (true) {
                            val r = zis.read(buf)
                            if (r <= 0) break
                            bos.write(buf, 0, r)
                        }
                        sig1Xml = bos.toString("UTF-8")
                    }
                    n.equals("author-signature.xml", ignoreCase = true) -> {
                        val bos = ByteArrayOutputStream()
                        val buf = ByteArray(4096)
                        while (true) {
                            val r = zis.read(buf)
                            if (r <= 0) break
                            bos.write(buf, 0, r)
                        }
                        authorSigXml = bos.toString("UTF-8")
                    }
                }
                zis.closeEntry()
            }
            require(entryCount > 0) {
                "Ce fichier n'est pas une archive Tizen .tpk ou .wgt valide."
            }
        }

        val pkgType = when {
            hasManifestTpk -> "tpk"
            hasConfigWgt -> "wgt"
            else -> error("Archive non reconnue : ni tizen-manifest.xml (.tpk) ni config.xml (.wgt) trouvés.")
        }

        val fmt = SimpleDateFormat("dd/MM/yyyy", Locale.FRANCE).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val certs = buildList {
            sig1Xml?.let { addAll(GearSamsungCa.parseX509FromPemOrXml(it)) }
            if (isEmpty()) {
                authorSigXml?.let { addAll(GearSamsungCa.parseX509FromPemOrXml(it)) }
            }
        }

        if (certs.isEmpty()) {
            return ExternalPkgInfo(
                pkgType = pkgType,
                hasDistributorSig = sig1Xml != null,
                signerSummary = "Aucune signature X.509 détectée dans le paquet",
                notBeforeFr = null,
                notAfterFr = null,
                isExpiredNow = false,
                suggestedWatchDateFr = null
            )
        }

        val leaf = certs.first()
        val earliestEnd = certs.minOf { it.notAfter.time }
        val latestStart = certs.maxOf { it.notBefore.time }
        val nowMs = System.currentTimeMillis()
        val expired = nowMs > earliestEnd
        val safeTargetMs = if (earliestEnd > latestStart + 86_400_000L * 2) {
            (earliestEnd - 30L * 86_400_000L).coerceAtLeast(latestStart + 86_400_000L)
        } else {
            (latestStart + earliestEnd) / 2L
        }

        return ExternalPkgInfo(
            pkgType = pkgType,
            hasDistributorSig = sig1Xml != null,
            signerSummary = leaf.subjectX500Principal.name.take(90),
            notBeforeFr = fmt.format(Date(latestStart)),
            notAfterFr = fmt.format(Date(earliestEnd)),
            isExpiredNow = expired,
            suggestedWatchDateFr = if (expired) fmt.format(Date(safeTargetMs)) else null
        )
    }

    suspend fun installExternalPackage(
        ctx: Context,
        watchIp: String,
        fileName: String,
        pkgBytes: ByteArray,
        port: Int = SDB_PORT,
        onStep: (String) -> Unit = {}
    ): Result<InstallOutcome> = withContext(Dispatchers.IO) {
        runCatching {
            val host = sanitizeHost(watchIp)
            onStep("Analyse de la signature Tizen de $fileName…")
            val info = inspectExternalTizenPackage(fileName, pkgBytes)
            val meta = runCatching { GearBluetoothCompanionApk.inspectTizenPackageBytes(pkgBytes, fileName) }.getOrNull()
            val ext = info.pkgType
            val sha16 = MessageDigest.getInstance("SHA-256")
                .digest(pkgBytes)
                .take(8)
                .joinToString("") { "%02x".format(it) }
            val safeName = "$sha16.$ext"

            val (sdkPath, platformVer, existingVer) = withConnectedSession(ctx, host, port, onStep) { session ->
                val caps = session.readCapabilities()
                val dir = (caps["sdk_toolpath"]?.takeIf { it.isNotBlank() }
                    ?: "/home/owner/share/tmp/sdk_tools").trimEnd('/')
                val ver = caps["platform_version"].orEmpty().trim()
                val installedVer = if (meta != null && meta.packageId.isNotBlank()) {
                    val pkgListOut = runCatching { session.runShell("pkgcmd -l 2>&1") }.getOrDefault("")
                    parsePkgcmdInstalledVersion(pkgListOut, meta.packageId)
                } else null
                runCatching { session.runShell("mkdir -p $dir") }
                Triple(dir, ver, installedVer)
            }

            if (existingVer != null && meta != null) {
                return@runCatching InstallOutcome(
                    success = true,
                    rawLog = "pkgcmd -l : ${meta.packageId} déjà présent sur la Gear S3 (v$existingVer).",
                    summary = "✓ « ${meta.displayName} » (v$existingVer) est DÉJÀ installé sur ta Gear S3 !"
                )
            }

            val majorTizen = platformVer.substringBefore('.').toIntOrNull() ?: 4

            val candidateDirs = listOf(sdkPath, "/home/owner/share/tmp/sdk_tools", "/opt/usr/media/Downloads", "/tmp").distinct()
            var remotePkg = "$sdkPath/$safeName"
            var pushedOk = false
            var lastErr: Throwable? = null

            onStep("Transfert de $fileName (${pkgBytes.size / 1024} Ko) vers la Gear S3…")
            for (dir in candidateDirs) {
                val target = "${dir.trimEnd('/')}/$safeName"
                val attempt = runCatching {
                    withConnectedSession(ctx, host, port, {}) { s ->
                        s.pushFile(pkgBytes, target)
                    }
                }
                if (attempt.isSuccess) {
                    remotePkg = target
                    pushedOk = true
                    break
                } else {
                    lastErr = attempt.exceptionOrNull()
                }
            }
            if (!pushedOk) {
                throw (lastErr ?: IllegalStateException("Impossible de transférer $fileName sur la Gear S3."))
            }

            onStep("Installation Tizen ($ext, Tizen ${platformVer.ifBlank { "4.0" }}) sur la Gear S3…")
            val log = withConnectedSession(ctx, host, port, {}) { session ->
                runCatching { session.runShell("chmod 644 $remotePkg") }
                val remoteSize = runCatching {
                    session.runShell("wc -c < $remotePkg 2>/dev/null").trim().toLongOrNull()
                }.getOrNull()
                if (remoteSize != null && remoteSize != pkgBytes.size.toLong()) {
                    runCatching { session.runShell("rm -f $remotePkg") }
                    error("Taille transférée incomplète sur la montre ($remoteSize octets au lieu de ${pkgBytes.size}).")
                }

                // Sur Tizen 4.0 (Gear S3), `-w` dans pkgmgr_installer.c correspond à PKGMGR_REQ_MOUNT_INSTALL
                // (montage SquashFS -> erreur immédiate `Image error [-24]` sur une archive ZIP .tpk/.wgt).
                // `-w` comme mode Store n'existe que sur Tizen >= 5.5 (Galaxy Watch).
                var out: String
                if (majorTizen >= 5) {
                    out = session.runShell("pkgcmd -i -t $ext -p $remotePkg -w 2>&1")
                    if (out.contains("not found", ignoreCase = true)) {
                        out = session.runShell("/usr/bin/pkgcmd -i -t $ext -p $remotePkg -w 2>&1")
                    }
                    val storeOk = (out.contains("val[ok]", ignoreCase = true) ||
                        out.contains("processing result : ok", ignoreCase = true)) &&
                        !out.contains("val[fail]", ignoreCase = true)
                    if (!storeOk) {
                        val fallback = session.runShell("pkgcmd -i -t $ext -p $remotePkg -q 2>&1")
                        if (fallback.isNotBlank()) {
                            out = fallback
                        }
                    }
                } else {
                    out = session.runShell("pkgcmd -i -t $ext -p $remotePkg -q 2>&1")
                    if (out.contains("not found", ignoreCase = true)) {
                        out = session.runShell("/usr/bin/pkgcmd -i -t $ext -p $remotePkg -q 2>&1")
                    }
                }
                runCatching { session.runShell("rm -f $remotePkg") }
                out
            }

            val lower = log.lowercase()
            val ok = (lower.contains("val[ok]") || lower.contains("processing result : ok")) &&
                !lower.contains("val[fail]")

            val summary = if (ok) {
                buildString {
                    append("✓ Paquet $fileName installé sur ta Gear S3 !\n")
                    if (info.isExpiredNow) {
                        append("• Si tu avais reculé temporairement la date de la montre, remets maintenant Date et heure automatiques (2026).\n")
                    }
                    append("• Si ce paquet est Samsung Internet / un navigateur Tizen, appuie maintenant sur « OUVRIR APPLI WEB 360° » ou « OUVRIR CADRAN WEB 360° » ci-dessous !")
                }
            } else if (info.suggestedWatchDateFr != null &&
                (log.contains("-14") || log.contains("-12") || lower.contains("expired") || log.contains(":<-2>") || log.contains(":<-4>"))
            ) {
                "Ce paquet officiel Samsung Store était valide du ${info.notBeforeFr} au ${info.notAfterFr}.\n" +
                    "→ Sur ta Gear S3 : Paramètres → Général → Date et heure → désactive « Automatique », règle temporairement la date sur ${info.suggestedWatchDateFr}, réappuie ici (le fichier est déjà en mémoire, l'installation est immédiate), puis réactive « Automatique » (2026) !"
            } else {
                explainPkgcmdFailure(log)
            }

            val fullRaw = buildString {
                append("[Fichier: $fileName ($safeName) | Type: $ext | Tizen: ${platformVer.ifBlank { "?" }} | Signataire: ${info.signerSummary}")
                if (info.notBeforeFr != null && info.notAfterFr != null) {
                    append(" | Validité: ${info.notBeforeFr} → ${info.notAfterFr}")
                }
                append("]\n")
                append(log.trim())
            }
            InstallOutcome(success = ok, rawLog = fullRaw, summary = summary)
        }
    }

    suspend fun pushWatchFaceImage(
        ctx: Context,
        watchIp: String,
        pngBytes: ByteArray,
        port: Int = SDB_PORT,
        onStep: (String) -> Unit = {}
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val host = sanitizeHost(watchIp)
            val target = "/opt/usr/media/Images/Cadran_YANIS_GearS3.png"
            withConnectedSession(ctx, host, port, onStep) { s ->
                runCatching { s.runShell("mkdir -p /opt/usr/media/Images") }
                s.pushFile(pngBytes, target)
                runCatching { s.runShell("chmod 644 $target") }
            }
            target
        }
    }

    data class BluetoothDeliverySnapshot(
        val watchReachable: Boolean,
        val installedVersion: String?,
        val receivingFileName: String?,
        val receivingBytes: Long
    )

    private const val WATCH_DELIVERY_DIR = "/opt/usr/home/owner/apps_rw/com.samsung.w-manager-service/data"

    private val PKGCMD_LIST_REGEX =
        Regex("pkg_type \\[(\\w+)]\\s+pkgid \\[([^\\]]+)]\\s+name \\[(.*)]\\s+version \\[([^\\]]*)]")

    private fun parsePkgcmdInstalledVersion(pkgListOut: String, packageId: String): String? {
        for (ln in pkgListOut.lineSequence()) {
            val m = PKGCMD_LIST_REGEX.find(ln) ?: continue
            if (m.groupValues[2].equals(packageId, ignoreCase = true)) {
                return m.groupValues[4].ifBlank { "installé" }
            }
        }
        return null
    }

    /**
     * Sonde en direct sur la Gear S3 (via SDB `sync:` `LIST` sur `w-manager-service/data` + `pkgcmd -l`)
     * les octets réellement reçus en Bluetooth par Galaxy Wearable (`watcher.tpk` / `watcher.wgt`)
     * et l'apparition finale du paquet installé dans `pkgcmd -l`.
     */
    suspend fun probeBluetoothDelivery(
        ctx: Context,
        watchIp: String,
        expectedPackageId: String,
        port: Int = SDB_PORT
    ): BluetoothDeliverySnapshot = withContext(Dispatchers.IO) {
        val cleanHost = watchIp.trim().removePrefix("http://").removePrefix("https://").substringBefore(':')
        if (cleanHost.isBlank()) {
            return@withContext BluetoothDeliverySnapshot(false, null, null, 0L)
        }
        runCatching {
            val kp = loadOrCreateSdbHostKey(ctx)
            val socket = Socket()
            try {
                socket.connect(InetSocketAddress(cleanHost, port), 2_200)
                socket.tcpNoDelay = true
                socket.soTimeout = 4_500
                val session = SdbSession(socket, kp, {})
                session.handshake()

                val pkgListOut = runCatching { session.runShell("pkgcmd -l 2>&1") }.getOrDefault("")
                val instVer = if (expectedPackageId.isNotBlank()) {
                    parsePkgcmdInstalledVersion(pkgListOut, expectedPackageId)
                } else null

                val dirMap = runCatching { session.listRemoteDir(WATCH_DELIVERY_DIR) }.getOrDefault(emptyMap())
                val deliveryEntry = dirMap.entries.firstOrNull { (name, _) ->
                    name.equals("watcher.tpk", ignoreCase = true) ||
                        name.equals("watcher.wgt", ignoreCase = true) ||
                        name.startsWith("tizenapp_", ignoreCase = true)
                }

                BluetoothDeliverySnapshot(
                    watchReachable = true,
                    installedVersion = instVer,
                    receivingFileName = deliveryEntry?.key,
                    receivingBytes = deliveryEntry?.value ?: 0L
                )
            } finally {
                runCatching { socket.close() }
            }
        }.getOrElse {
            BluetoothDeliverySnapshot(false, null, null, 0L)
        }
    }

    data class WebLaunchOutcome(
        val verifiedOpened: Boolean,
        val launchedAppId: String?,
        val summary: String,
        val rawLog: String
    )

    suspend fun openWebUiOnWatch(
        ctx: Context,
        watchIp: String,
        targetUrl: String,
        shortDisplayUrl: String,
        port: Int = SDB_PORT,
        onStep: (String) -> Unit = {}
    ): Result<WebLaunchOutcome> = withContext(Dispatchers.IO) {
        runCatching {
            val host = sanitizeHost(watchIp)
            val safeUrl = targetUrl.replace("'", "")

            onStep("Ouverture dans Samsung Internet sur la Gear S3…")
            val (candidates, diagList) = withConnectedSession(ctx, host, port, onStep) { session ->
                val pkgListOut = runCatching {
                    session.runShell("pkgcmd -l 2>&1")
                }.getOrDefault("")

                val appListOut = runCatching {
                    session.runShell("app_launcher -l 2>/dev/null || /usr/bin/app_launcher -l 2>/dev/null")
                }.getOrDefault("")

                val browserManifestApps = runCatching {
                    session.runShell(
                        "for f in /opt/usr/apps/*wbrowser*/tizen-manifest.xml /opt/usr/globalapps/*wbrowser*/tizen-manifest.xml /usr/apps/*wbrowser*/tizen-manifest.xml /opt/usr/home/owner/apps_rw/*wbrowser*/tizen-manifest.xml /opt/usr/apps/*/tizen-manifest.xml /usr/share/packages/*.xml /opt/share/packages/*.xml; do " +
                            "[ -f \"\$f\" ] || continue; " +
                            "if echo \"\$f\" | grep -qi 'wbrowser\\|browser' || grep -qiE 'uri[^>]*>http|uri=\"http\"' \"\$f\" 2>/dev/null; then " +
                            "grep -oE '(ui-application|application)[^>]*id=\"[^\"]+\"' \"\$f\" 2>/dev/null | head -n 4; " +
                            "fi; done"
                    )
                }.getOrDefault("")

                val installedPkgIds = LinkedHashSet<String>()
                for (ln in pkgListOut.lineSequence()) {
                    val m = PKGCMD_LIST_REGEX.find(ln) ?: continue
                    installedPkgIds.add(m.groupValues[2])
                }

                val launcherIds = LinkedHashSet<String>()
                for (m in Regex("'([A-Za-z0-9._-]+)'").findAll(appListOut)) {
                    launcherIds.add(m.groupValues[1])
                }
                for (ln in appListOut.lineSequence()) {
                    val tok = ln.trim().split(Regex("\\s+")).firstOrNull().orEmpty().trim('\'', '"')
                    if (tok.contains('.') && tok.all { it.isLetterOrDigit() || it in "._-" }) {
                        launcherIds.add(tok)
                    }
                }

                val manifestIds = LinkedHashSet<String>()
                for (m in Regex("id=\"([A-Za-z0-9._-]+)\"").findAll(browserManifestApps)) {
                    manifestIds.add(m.groupValues[1])
                }

                val webLike = LinkedHashSet<String>()
                // Priorité absolue : Samsung Internet (com.samsung.wbrowser) déjà présent sur la montre
                for (id in (manifestIds + launcherIds + installedPkgIds)) {
                    val low = id.lowercase()
                    if (low.contains("wbrowser") || low.contains("w-browser") || low == "org.tizen.browser" || low.contains("samsung.internet")) {
                        webLike.add(id)
                    }
                }
                if (installedPkgIds.any { it.equals("com.samsung.wbrowser", ignoreCase = true) }) {
                    webLike.add("com.samsung.wbrowser")
                }
                for (id in (launcherIds + manifestIds)) {
                    val low = id.lowercase()
                    if (low.contains("browser") && !low.contains("shealth") && !low.contains("license")) {
                        webLike.add(id)
                    }
                }

                val sample = (installedPkgIds + launcherIds).filter {
                    val l = it.lowercase()
                    l.contains("web") || l.contains("browser") || l.contains("internet")
                }.take(12).joinToString(", ")
                webLike.toList() to sample
            }

            if (candidates.isEmpty()) {
                return@runCatching WebLaunchOutcome(
                    verifiedOpened = false,
                    launchedAppId = null,
                    summary = "Samsung Internet n'a pas été trouvé par SDB sur la montre. Ouvre directement « Samsung Internet » sur ta Gear S3 et ajoute le signet affiché ci-dessus : $shortDisplayUrl",
                    rawLog = "Paquets Web repérés : ${diagList.ifBlank { "(aucun)" }}"
                )
            }

            val attemptLogs = ArrayList<String>()
            var anyAck = false
            var lastTriedId: String? = null

            for (appId in candidates.take(5)) {
                lastTriedId = appId
                val baseline = GearLocalServer.lastWebUiHitMs
                onStep("Projection de l'Hologramme YANIS sur la montre via « $appId »…")
                val cmdOut = withConnectedSession(ctx, host, port, {}) { session ->
                    // Réveille l'écran de la montre si possible avant d'ouvrir le navigateur
                    runCatching {
                        session.runShell("dbus-send --system --print-reply --dest=org.tizen.system.deviced /org/tizen/system/deviced/display org.tizen.system.deviced.display.lockstate string:unlock 2>/dev/null || true")
                    }
                    val r1 = session.runShell(
                        "/usr/bin/launch_app $appId __APP_SVC_OP_TYPE__ http://tizen.org/appcontrol/operation/view __APP_SVC_URI__ '$safeUrl' 2>&1"
                    )
                    if (r1.contains("failed", ignoreCase = true) || r1.contains("rejected", ignoreCase = true) || r1.contains("not found", ignoreCase = true)) {
                        val r2 = session.runShell(
                            "app_launcher -s $appId __APP_SVC_OP_TYPE__ http://tizen.org/appcontrol/operation/view __APP_SVC_URI__ '$safeUrl' 2>&1 || /usr/bin/launch_app $appId __APP_SVC_URI__ '$safeUrl' 2>&1"
                        )
                        "$r1 | $r2"
                    } else {
                        r1
                    }
                }.trim()
                attemptLogs.add("[$appId] $cmdOut")
                if (cmdOut.contains("successfully launched", ignoreCase = true)) {
                    anyAck = true
                }

                // Attend jusqu'à 2,5 s que la montre charge effectivement l'Hologramme sur GearLocalServer
                repeat(5) {
                    if (GearLocalServer.lastWebUiHitMs > baseline) {
                        return@runCatching WebLaunchOutcome(
                            verifiedOpened = true,
                            launchedAppId = appId,
                            summary = "✓ Hologramme YANIS projeté et affiché en direct sur ta Gear S3 !\nAstuce : touche l'étoile ⭐ dans Samsung Internet sur ta montre pour l'épingler en Signet (1 touche la prochaine fois, zéro saisie).",
                            rawLog = attemptLogs.joinToString("\n")
                        )
                    }
                    Thread.sleep(500L)
                }

                // Second essai avec clé extra url si Samsung Internet s'est réveillé à froid sans charger l'URI
                if (anyAck && GearLocalServer.lastWebUiHitMs <= baseline) {
                    val rExtra = runCatching {
                        withConnectedSession(ctx, host, port, {}) { session ->
                            session.runShell(
                                "/usr/bin/launch_app $appId __APP_SVC_OP_TYPE__ http://tizen.org/appcontrol/operation/view __APP_SVC_URI__ '$safeUrl' __APP_SVC_DATA__ url '$safeUrl' 2>&1"
                            )
                        }.trim()
                    }.getOrDefault("")
                    if (rExtra.isNotEmpty()) attemptLogs.add("[$appId-retry] $rExtra")
                    repeat(5) {
                        if (GearLocalServer.lastWebUiHitMs > baseline) {
                            return@runCatching WebLaunchOutcome(
                                verifiedOpened = true,
                                launchedAppId = appId,
                                summary = "✓ Hologramme YANIS projeté et affiché en direct sur ta Gear S3 !\nAstuce : touche l'étoile ⭐ dans Samsung Internet sur ta montre pour l'épingler en Signet.",
                                rawLog = attemptLogs.joinToString("\n")
                            )
                        }
                        Thread.sleep(500L)
                    }
                }
            }

            val summary = if (anyAck && lastTriedId != null) {
                "Samsung Internet s'est ouvert directement sur l'écran de ta Gear S3 (sans chercher dans les pages d'applis) ! Si la page d'accueil s'affiche, touche « Ajouter une page Web / URL » sur la montre et tape uniquement ces chiffres : $shortDisplayUrl"
            } else {
                "Ouvre Samsung Internet ou utilise le bouton « ⭐ SYNCHRONISER EN FAVORI » ci-dessous. Adresse courte (chiffres uniquement, zéro mot à coller) : $shortDisplayUrl"
            }
            WebLaunchOutcome(
                verifiedOpened = false,
                launchedAppId = lastTriedId,
                summary = summary,
                rawLog = attemptLogs.joinToString("\n")
            )
        }
    }

    private fun explainPkgcmdFailure(log: String): String {
        val compact = log.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("[Chaîne") && !it.startsWith("[Racines") }
            .joinToString(" | ")
            .take(220)
        val lower = log.lowercase()
        return when {
            log.contains(":<-32>") || lower.contains("non trusted certificate is used") ->
                "Verrou firmware Samsung confirmé (-12 / <-32>) : Samsung a fermé le serveur de certificats montres (OU=Mobile) le 30/09/2025, et le firmware officiel non-rooté de la Gear S3 bloque les certificats génériques Tizen SDK. " +
                    "Sans root Odin PC (qui casse Knox), aucun nouveau fichier .wgt ne peut être installé. Utilise le bouton « OUVRIR YANIS WEB 360×360 » ci-dessous ou le Pont Bluetooth Galaxy Wearable !"
            lower.contains("expired") || log.contains(":<-2>") || log.contains(":<-4>") || log.contains("-14") ->
                "Certificat expiré sur l'horloge de la montre (-14). Détail : $compact"
            log.contains(":<-3>") || lower.contains("invalid certificate chain") ->
                "Certificat TV Samsung (VD) refusé par la Gear S3 (-12 / <-3>) : le serveur Samsung en ligne n'émet plus de certificats montres depuis fin 2025. Détail : $compact"
            log.contains("-27") || lower.contains("side loading error") ->
                "Verrou Tizen 4.0 confirmé (-27 Side loading error) : sur Gear S3 (Tizen 4.0.0.7), le firmware bloque l'installation par Wi-Fi SDB des paquets signés Galaxy Store (`pkgcmd -w` n'existe que sur Tizen 5.5 Galaxy Watch). " +
                    "Sur Gear S3, seul le canal Bluetooth Galaxy Wearable (`📲 BT`) est autorisé à installer un paquet Store — et pour Samsung Internet, il est déjà installé sur ta montre (`val[update]`) !"
            log.contains("-24") || lower.contains("image error") ->
                "Erreur d'image Tizen (-24) : paquet non compatible avec Tizen 4.0. Détail : $compact"
            log.contains("[-4]") || log.contains("val[-4]") || lower.contains("operation not allowed") ->
                "Refus Tizen (-4 Operation not allowed) : soit ce paquet exige une version Tizen > 4.0.0.7, soit la montre réserve son installation au Bluetooth Galaxy Wearable (utilise alors le bouton « 📲 BLUETOOTH »). Détail : $compact"
            log.contains("-12") || lower.contains("signature_invalid") ->
                "Chaîne de certificats refusée par la montre (-12). Détail : $compact"
            compact.isBlank() ->
                "pkgcmd n'a renvoyé aucune confirmation d'installation."
            else ->
                "Échec d'installation renvoyé par la montre : $compact"
        }
    }

    private fun sanitizeHost(raw: String): String {
        val clean = raw.trim().removePrefix("http://").removePrefix("https://").substringBefore(':')
        require(clean.isNotBlank()) { "Entre d'abord l'adresse IP Wi-Fi de ta Gear S3 (ex : 192.168.1.45)." }
        return clean
    }

    private fun extractDuidLine(raw: String): String {
        for (line in raw.lineSequence()) {
            val t = line.trim()
            if (isPlausibleDuid(t)) return t
        }
        return raw.trim()
    }

    private fun isPlausibleDuid(s: String): Boolean {
        val t = s.trim()
        if (t.length !in 8..100) return false
        if (t.contains(' ') || t.contains("not found", ignoreCase = true) ||
            t.contains("error", ignoreCase = true) || t.contains("permission", ignoreCase = true)
        ) {
            return false
        }
        return t.startsWith("1.0#") || t.startsWith("2.0#") || t.startsWith("#") ||
            t.all { it.isLetterOrDigit() || it in "#._-:=+/" }
    }

    /**
     * Scanne en parallèle (~1,5 s) tous les sous-réseaux locaux `/24` actifs du Z Fold 5
     * (Wi-Fi maison ET partage de connexion `10.77.254.x` / `192.168.x.x`) sur le port SDB 26101
     * pour retrouver automatiquement la nouvelle IP DHCP de la Gear S3.
     */
    suspend fun scanForWatchIp(
        ctx: Context,
        port: Int = SDB_PORT,
        onStep: (String) -> Unit = {}
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val found = scanForWatchIpSync(ctx, port, onStep)
                ?: error(
                    "Aucune montre détectée sur le réseau Wi-Fi / partage de connexion (port $port).\n" +
                        "→ Astuce importante Gear S3 : tant que le Bluetooth est actif, la montre coupe son Wi-Fi ! " +
                        "Sur ta Gear S3 : Paramètres → Connexions → Wi-Fi → « Toujours activé » (garde l'écran de la montre allumé), " +
                        "et Paramètres → À propos de la montre → Débogage ON."
                )
            found
        }
    }

    private fun scanForWatchIpSync(
        ctx: Context,
        port: Int,
        onStep: (String) -> Unit
    ): String? {
        val candidates = LinkedHashSet<String>()
        val subnetLabels = ArrayList<String>()
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces()
            while (ifaces != null && ifaces.hasMoreElements()) {
                val nif = ifaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val nLow = nif.name.lowercase()
                if (nLow.startsWith("rmnet") || nLow.startsWith("ccmni") || nLow.startsWith("tun") || nLow.startsWith("dummy")) {
                    continue
                }
                for (ia in nif.interfaceAddresses) {
                    val addr = ia.address as? Inet4Address ?: continue
                    val raw = addr.address
                    val b0 = raw[0].toInt() and 0xff
                    val b1 = raw[1].toInt() and 0xff
                    val b2 = raw[2].toInt() and 0xff
                    val selfHost = raw[3].toInt() and 0xff
                    val isPrivate = (b0 == 10) ||
                        (b0 == 192 && b1 == 168) ||
                        (b0 == 172 && b1 in 16..31)
                    if (!isPrivate) continue
                    subnetLabels.add("$b0.$b1.$b2.x")
                    for (h in 1..254) {
                        if (h != selfHost) {
                            candidates.add("$b0.$b1.$b2.$h")
                        }
                    }
                }
            }
        }
        if (candidates.isEmpty()) return null

        val list = candidates.toList()
        onStep("Recherche automatique de la Gear S3 sur ${subnetLabels.distinct().joinToString(", ")}…")

        for (timeoutMs in intArrayOf(450, 1100)) {
            val found = probeCandidatesParallel(list, port, timeoutMs)
            if (found != null) {
                GearWatchPrefs.setWatchIp(ctx, found)
                onStep("✓ Gear S3 détectée automatiquement à l'adresse $found !")
                return found
            }
        }
        return null
    }

    private fun probeCandidatesParallel(ips: List<String>, port: Int, timeoutMs: Int): String? {
        val pool = Executors.newFixedThreadPool(minOf(64, ips.size.coerceAtLeast(1)))
        try {
            val ecs = ExecutorCompletionService<String?>(pool)
            for (ip in ips) {
                ecs.submit {
                    if (probeSingleSdbHost(ip, port, timeoutMs)) ip else null
                }
            }
            repeat(ips.size) {
                val res = runCatching { ecs.take().get() }.getOrNull()
                if (res != null) return res
            }
            return null
        } finally {
            pool.shutdownNow()
        }
    }

    private fun probeSingleSdbHost(ip: String, port: Int, timeoutMs: Int): Boolean {
        val sock = Socket()
        return try {
            sock.tcpNoDelay = true
            sock.connect(InetSocketAddress(InetAddress.getByName(ip), port), timeoutMs)
            sock.soTimeout = maxOf(timeoutMs, 900)
            val payload = "host::\u0000".toByteArray(Charsets.US_ASCII)
            val sum = payload.fold(0) { acc, b -> acc + (b.toInt() and 0xff) }
            val hdr = ByteBuffer.allocate(24 + payload.size).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(CMD_CNXN)
                .putInt(SDB_VERSION)
                .putInt(DEFAULT_MAX_PAYLOAD)
                .putInt(payload.size)
                .putInt(sum)
                .putInt(CMD_CNXN xor -1)
                .put(payload)
                .array()
            sock.getOutputStream().write(hdr)
            sock.getOutputStream().flush()
            val resp = ByteArray(24)
            var off = 0
            while (off < 24) {
                val r = sock.getInputStream().read(resp, off, 24 - off)
                if (r < 0) {
                    // sdbd occupé coupe tout de suite après accept TCP : c'est quand même la montre !
                    return off == 0
                }
                off += r
            }
            val cmd = ByteBuffer.wrap(resp).order(ByteOrder.LITTLE_ENDIAN).int
            cmd == CMD_AUTH || cmd == CMD_CNXN
        } catch (_: Exception) {
            false
        } finally {
            runCatching { sock.close() }
        }
    }

    // ------------------------------------------------------------------
    // Session TCP SDB bas niveau (avec scan auto si l'IP DHCP de la montre a changé)
    // ------------------------------------------------------------------

    private fun <T> withConnectedSession(
        ctx: Context,
        host: String,
        port: Int,
        onStep: (String) -> Unit,
        block: (SdbSession) -> T
    ): T {
        val kp = loadOrCreateSdbHostKey(ctx)
        var targetHost = host
        var triedAutoScan = false
        var lastError: Throwable? = null

        var attempt = 1
        while (attempt <= 3) {
            val socket = Socket()
            var connectedAndAuthed = false
            try {
                onStep(
                    if (attempt == 1) "Connexion SDB à $targetHost:$port…"
                    else "Nouvelle tentative SDB ($attempt/3) vers $targetHost:$port…"
                )
                socket.connect(InetSocketAddress(targetHost, port), if (attempt == 1 && !triedAutoScan) 3_500 else 6_500)
                socket.tcpNoDelay = true
                socket.soTimeout = 65_000 // laisse 60 s pour accepter la clé RSA sur le poignet
                val session = SdbSession(socket, kp, onStep)
                session.handshake()
                connectedAndAuthed = true
                return block(session)
            } catch (e: Exception) {
                if (connectedAndAuthed) {
                    throw e
                }
                lastError = e
                runCatching { socket.close() }
                if (e is EOFException || e.message?.contains("reset", ignoreCase = true) == true) {
                    if (attempt < 3) {
                        Thread.sleep(450L * attempt)
                        attempt++
                        continue
                    }
                } else if (!triedAutoScan) {
                    triedAutoScan = true
                    val discovered = scanForWatchIpSync(ctx, port, onStep)
                    if (discovered != null && !discovered.equals(targetHost, ignoreCase = true)) {
                        targetHost = discovered
                        attempt = 1
                        continue
                    }
                }
                break
            } finally {
                runCatching { socket.close() }
            }
        }
        val msg = lastError?.message ?: "Connexion impossible"
        throw IllegalStateException(
            "Connexion SDB impossible vers $targetHost:$port ($msg).\n" +
                "→ Astuce importante Gear S3 : quand le Bluetooth est connecté au téléphone, la montre coupe son Wi-Fi par défaut ! " +
                "Sur la Gear S3 : Paramètres → Connexions → Wi-Fi → « Toujours activé » (garde l'écran de la montre allumé) et Débogage ON."
        )
    }

    private class SdbSession(
        private val socket: Socket,
        private val hostKey: KeyPair,
        private val onStep: (String) -> Unit
    ) {
        private val input: InputStream = socket.getInputStream()
        private val output: OutputStream = socket.getOutputStream()
        private var maxPayload: Int = DEFAULT_MAX_PAYLOAD
        private var nextLocalId: Int = 1

        fun handshake() {
            val banner = "host::sdb-net-client".toByteArray(Charsets.US_ASCII)
            writeFrame(SdbFrame(CMD_CNXN, SDB_VERSION, DEFAULT_MAX_PAYLOAD, banner))

            var tokenAttempt = 0
            while (true) {
                val frame = readFrame()
                when (frame.command) {
                    CMD_CNXN -> {
                        if (frame.arg1 > 0) {
                            // Tizen sdbd (sdb.h) fixe MAX_PAYLOAD = 4096 et coupe immédiatement
                            // toute trame WRTE > 4096 octets (transport.c: check_header).
                            maxPayload = minOf(DEFAULT_MAX_PAYLOAD, frame.arg1).coerceAtLeast(512)
                        }
                        return
                    }
                    CMD_AUTH -> {
                        if (frame.arg0 == AUTH_TOKEN && tokenAttempt == 0) {
                            tokenAttempt = 1
                            val sig = signTokenRawOrHashed(frame.payload, rawDigestInfo = true)
                            writeFrame(SdbFrame(CMD_AUTH, AUTH_SIGNATURE, 0, sig))
                        } else if (frame.arg0 == AUTH_TOKEN && tokenAttempt == 1) {
                            tokenAttempt = 2
                            val sig = signTokenRawOrHashed(frame.payload, rawDigestInfo = false)
                            writeFrame(SdbFrame(CMD_AUTH, AUTH_SIGNATURE, 0, sig))
                        } else {
                            onStep("Regarde ta Gear S3 et touche « ✓ » pour autoriser le Z Fold 5…")
                            val pubPayload = buildSdbPublicKeyPayload(hostKey.public as RSAPublicKey)
                            writeFrame(SdbFrame(CMD_AUTH, AUTH_RSAPUBLICKEY, 0, pubPayload))
                        }
                    }
                    else -> error("Réponse SDB inattendue pendant le handshake : 0x${frame.command.toString(16)}")
                }
            }
        }

        fun readCapabilities(): Map<String, String> {
            val raw = readChannelAll("capability:\u0000").toString(Charsets.UTF_8)
            val body = if (raw.length >= 4 && raw.substring(0, 4).all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) {
                raw.substring(4)
            } else raw
            val out = LinkedHashMap<String, String>()
            for (ln in body.lineSequence()) {
                val idx = ln.indexOf(':')
                if (idx > 0) {
                    val k = ln.substring(0, idx).trim()
                    val v = ln.substring(idx + 1).trim()
                    if (k.isNotEmpty()) out[k] = v
                }
            }
            return out
        }

        fun runShell(command: String): String {
            return readChannelAll("shell:$command\u0000").toString(Charsets.UTF_8)
        }

        /**
         * Liste un dossier distant via le service binaire SDB `sync:` (`LIST` -> `DENT`/`DONE`),
         * qui accède à `/opt/usr/home/owner/apps_rw/com.samsung.w-manager-service/data` même quand
         * le shell `ls` est restreint par SMACK.
         */
        fun listRemoteDir(remoteDir: String): Map<String, Long> {
            val localId = nextLocalId++
            writeFrame(SdbFrame(CMD_OPEN, localId, 0, "sync:\u0000".toByteArray(Charsets.UTF_8)))
            val openResp = readUntilChannel(localId)
            if (openResp.command != CMD_OKAY) return emptyMap()
            val remoteId = openResp.arg0

            val pathBytes = remoteDir.toByteArray(Charsets.UTF_8)
            val req = ByteBuffer.allocate(8 + pathBytes.size).order(ByteOrder.LITTLE_ENDIAN)
                .put("LIST".toByteArray(Charsets.US_ASCII))
                .putInt(pathBytes.size)
                .put(pathBytes)
                .array()
            writeFrame(SdbFrame(CMD_WRTE, localId, remoteId, req))
            val ack = readUntilChannel(localId)
            if (ack.command != CMD_OKAY) return emptyMap()

            val streamBuf = ByteArrayOutputStream()
            var closedByRemote = false
            val entries = LinkedHashMap<String, Long>()
            var parsePos = 0
            var sawDone = false

            while (!sawDone && !closedByRemote) {
                val f = readUntilChannel(localId)
                when (f.command) {
                    CMD_WRTE -> {
                        if (f.payload.isNotEmpty()) streamBuf.write(f.payload)
                        writeFrame(SdbFrame(CMD_OKAY, localId, remoteId, ByteArray(0)))
                        val raw = streamBuf.toByteArray()
                        while (raw.size - parsePos >= 20) {
                            val tag = String(raw, parsePos, 4, Charsets.US_ASCII)
                            val bb = ByteBuffer.wrap(raw, parsePos + 4, 16).order(ByteOrder.LITTLE_ENDIAN)
                            bb.int // mode
                            val sizeUnsigned = bb.int.toLong() and 0xFFFF_FFFFL
                            bb.int // mtime
                            val nameLen = bb.int
                            if (tag == "DONE") {
                                parsePos += 20
                                sawDone = true
                                break
                            }
                            if (tag != "DENT" || nameLen !in 1..1024) {
                                sawDone = true
                                break
                            }
                            if (raw.size - parsePos < 20 + nameLen) {
                                break
                            }
                            val name = String(raw, parsePos + 20, nameLen, Charsets.UTF_8)
                            parsePos += 20 + nameLen
                            if (name != "." && name != "..") {
                                entries[name] = sizeUnsigned
                            }
                        }
                    }
                    CMD_CLSE -> {
                        closedByRemote = true
                        writeFrame(SdbFrame(CMD_CLSE, localId, remoteId, ByteArray(0)))
                    }
                }
            }

            if (!closedByRemote) {
                val quitBuf = ByteArrayOutputStream().also { writeSyncHeader(it, "QUIT", 0) }.toByteArray()
                runCatching {
                    writeFrame(SdbFrame(CMD_WRTE, localId, remoteId, quitBuf))
                    readUntilChannel(localId)
                    writeFrame(SdbFrame(CMD_CLSE, localId, remoteId, ByteArray(0)))
                }
            }
            return entries
        }

        fun pushFile(data: ByteArray, remotePath: String) {
            val localId = nextLocalId++
            writeFrame(SdbFrame(CMD_OPEN, localId, 0, "sync:\u0000".toByteArray(Charsets.UTF_8)))
            val openResp = readUntilChannel(localId)
            if (openResp.command != CMD_OKAY) {
                error("Canal sync SDB refusé pour $remotePath")
            }
            val remoteId = openResp.arg0

            fun sendSyncPacket(fourCc: String, lengthOrTime: Int, payload: ByteArray, off: Int = 0, len: Int = payload.size) {
                val pkt = ByteBuffer.allocate(8 + len).order(ByteOrder.LITTLE_ENDIAN)
                    .put(fourCc.toByteArray(Charsets.US_ASCII))
                    .putInt(lengthOrTime)
                    .put(payload, off, len)
                    .array()
                writeFrame(SdbFrame(CMD_WRTE, localId, remoteId, pkt))
                val ack = readUntilChannel(localId)
                if (ack.command != CMD_OKAY) {
                    error("Canal sync fermé prématurément pendant le transfert de $remotePath")
                }
            }

            // Protocole exact de SdbSession.push (Tizen-Archive / TizenTeam sdb) :
            // 1 paquet WRTE discret par commande SEND, DATA (<= maxPayload - 8) et DONE.
            val sendSpecBytes = "$remotePath,33188".toByteArray(Charsets.UTF_8)
            require(8 + sendSpecBytes.size <= maxPayload) { "Chemin distant trop long : $remotePath" }
            sendSyncPacket("SEND", sendSpecBytes.size, sendSpecBytes)

            val dataCap = minOf(32_768, (maxPayload - 8).coerceAtLeast(512))
            var offset = 0
            while (offset < data.size) {
                val n = minOf(dataCap, data.size - offset)
                sendSyncPacket("DATA", n, data, offset, n)
                offset += n
            }

            val mtimeSec = (System.currentTimeMillis() / 1000L).toInt()
            sendSyncPacket("DONE", mtimeSec, ByteArray(0))

            // Lecture complète de la réponse OKAY (8 octets) ou FAIL (8 octets + message)
            val replyBuf = ByteArrayOutputStream()
            var channelClosedByRemote = false
            while (true) {
                val cur = replyBuf.toByteArray()
                if (cur.size >= 8) {
                    val tag = String(cur, 0, 4, Charsets.US_ASCII)
                    val msgLen = ByteBuffer.wrap(cur, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.coerceIn(0, 1024)
                    if (tag != "FAIL" || cur.size >= 8 + msgLen) {
                        break
                    }
                }
                val f = readUntilChannel(localId)
                when (f.command) {
                    CMD_WRTE -> {
                        replyBuf.write(f.payload)
                        writeFrame(SdbFrame(CMD_OKAY, localId, remoteId, ByteArray(0)))
                    }
                    CMD_CLSE -> {
                        channelClosedByRemote = true
                        writeFrame(SdbFrame(CMD_CLSE, localId, remoteId, ByteArray(0)))
                        break
                    }
                }
            }

            if (!channelClosedByRemote) {
                // Demande propre de fin au démon file_sync_service (ID_QUIT) puis fermeture canal
                val quitBuf = ByteArrayOutputStream().also { writeSyncHeader(it, "QUIT", 0) }.toByteArray()
                runCatching {
                    writeFrame(SdbFrame(CMD_WRTE, localId, remoteId, quitBuf))
                    val ackQuit = runCatching { readUntilChannel(localId) }.getOrNull()
                    if (ackQuit?.command == CMD_CLSE) {
                        writeFrame(SdbFrame(CMD_CLSE, localId, remoteId, ByteArray(0)))
                    } else {
                        writeFrame(SdbFrame(CMD_CLSE, localId, remoteId, ByteArray(0)))
                    }
                }
            }

            val reply = replyBuf.toByteArray()
            if (reply.size >= 8) {
                val tag = String(reply, 0, 4, Charsets.US_ASCII)
                val msgLen = ByteBuffer.wrap(reply, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.coerceIn(0, 1024)
                if (tag == "FAIL") {
                    val avail = (reply.size - 8).coerceAtLeast(0)
                    val takeLen = minOf(msgLen, avail)
                    val reason = if (takeLen > 0) {
                        String(reply, 8, takeLen, Charsets.UTF_8)
                    } else "erreur inconnue"
                    error("Transfert refusé par la montre ($remotePath) : $reason")
                }
            }
        }

        private fun writeSyncHeader(out: ByteArrayOutputStream, fourCc: String, lengthOrTime: Int) {
            out.write(fourCc.toByteArray(Charsets.US_ASCII))
            val b = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(lengthOrTime).array()
            out.write(b)
        }

        private fun readChannelAll(serviceSpec: String): ByteArray {
            val localId = nextLocalId++
            writeFrame(SdbFrame(CMD_OPEN, localId, 0, serviceSpec.toByteArray(Charsets.UTF_8)))
            var remoteId = 0
            val out = ByteArrayOutputStream()

            while (true) {
                val f = readUntilChannel(localId)
                when (f.command) {
                    CMD_OKAY -> {
                        if (remoteId == 0) remoteId = f.arg0
                    }
                    CMD_WRTE -> {
                        if (remoteId == 0) remoteId = f.arg0
                        if (f.payload.isNotEmpty()) out.write(f.payload)
                        writeFrame(SdbFrame(CMD_OKAY, localId, remoteId, ByteArray(0)))
                    }
                    CMD_CLSE -> {
                        writeFrame(SdbFrame(CMD_CLSE, localId, remoteId, ByteArray(0)))
                        break
                    }
                }
            }
            return out.toByteArray()
        }

        private fun readUntilChannel(localId: Int): SdbFrame {
            while (true) {
                val f = readFrame()
                if (f.arg1 == localId || f.command == CMD_CLSE && f.arg1 == 0) {
                    return f
                }
                if (f.command == CMD_WRTE) {
                    writeFrame(SdbFrame(CMD_OKAY, f.arg1, f.arg0, ByteArray(0)))
                } else if (f.command == CMD_CLSE) {
                    writeFrame(SdbFrame(CMD_CLSE, f.arg1, f.arg0, ByteArray(0)))
                }
            }
        }

        private fun signTokenRawOrHashed(token: ByteArray, rawDigestInfo: Boolean): ByteArray {
            if (rawDigestInfo && token.size == 20) {
                return runCatching {
                    val digestBlock = ByteArray(SHA1_DIGEST_INFO.size + 20)
                    System.arraycopy(SHA1_DIGEST_INFO, 0, digestBlock, 0, SHA1_DIGEST_INFO.size)
                    System.arraycopy(token, 0, digestBlock, SHA1_DIGEST_INFO.size, 20)
                    Cipher.getInstance("RSA/ECB/PKCS1Padding").apply {
                        init(Cipher.ENCRYPT_MODE, hostKey.private)
                    }.doFinal(digestBlock)
                }.getOrElse {
                    Signature.getInstance("SHA1withRSA").apply {
                        initSign(hostKey.private)
                        update(token)
                    }.sign()
                }
            }
            return Signature.getInstance("SHA1withRSA").apply {
                initSign(hostKey.private)
                update(token)
            }.sign()
        }

        private fun writeFrame(frame: SdbFrame) {
            val len = frame.payload.size
            var sum = 0
            for (b in frame.payload) {
                sum += (b.toInt() and 0xFF)
            }
            val magic = frame.command xor -1
            val buf = ByteBuffer.allocate(24 + len).order(ByteOrder.LITTLE_ENDIAN)
            buf.putInt(frame.command)
            buf.putInt(frame.arg0)
            buf.putInt(frame.arg1)
            buf.putInt(len)
            buf.putInt(sum)
            buf.putInt(magic)
            if (len > 0) buf.put(frame.payload)
            output.write(buf.array())
            output.flush()
        }

        private fun readFrame(): SdbFrame {
            val header = readExact(24)
            val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
            val cmd = bb.int
            val arg0 = bb.int
            val arg1 = bb.int
            val len = bb.int
            val checksum = bb.int
            val magic = bb.int
            if (magic != (cmd xor -1)) {
                error("En-tête SDB invalide (cmd=0x${cmd.toString(16)})")
            }
            if (len < 0 || len > 4 * 1024 * 1024) {
                error("Taille de trame SDB invalide : $len")
            }
            val payload = if (len > 0) readExact(len) else ByteArray(0)
            var sum = 0
            for (b in payload) sum += (b.toInt() and 0xFF)
            if (sum != checksum) {
                error("Somme de contrôle SDB invalide")
            }
            return SdbFrame(cmd, arg0, arg1, payload)
        }

        private fun readExact(count: Int): ByteArray {
            val out = ByteArray(count)
            var off = 0
            while (off < count) {
                val n = input.read(out, off, count - off)
                if (n < 0) throw EOFException("Connexion SDB fermée par la montre")
                off += n
            }
            return out
        }
    }

    // ------------------------------------------------------------------
    // Clé hôte RSA-2048 SDB + structure binaire Android/SDB 524 octets
    // ------------------------------------------------------------------

    private fun loadOrCreateSdbHostKey(ctx: Context): KeyPair {
        val privB64 = SecureStore.load(ctx, SECURE_SDB_PRIV)
        val pubB64 = SecureStore.load(ctx, SECURE_SDB_PUB)
        if (!privB64.isNullOrBlank() && !pubB64.isNullOrBlank()) {
            runCatching {
                val kf = KeyFactory.getInstance("RSA")
                val priv = kf.generatePrivate(PKCS8EncodedKeySpec(Base64.decode(privB64, Base64.DEFAULT)))
                val pub = kf.generatePublic(X509EncodedKeySpec(Base64.decode(pubB64, Base64.DEFAULT)))
                return KeyPair(pub, priv)
            }
        }
        val kp = KeyPairGenerator.getInstance("RSA").apply {
            initialize(2048, SecureRandom())
        }.generateKeyPair()
        SecureStore.save(ctx, SECURE_SDB_PRIV, Base64.encodeToString(kp.private.encoded, Base64.NO_WRAP))
        SecureStore.save(ctx, SECURE_SDB_PUB, Base64.encodeToString(kp.public.encoded, Base64.NO_WRAP))
        return kp
    }

    private fun buildSdbPublicKeyPayload(pub: RSAPublicKey): ByteArray {
        val n = pub.modulus
        val r32 = BigInteger.ONE.shiftLeft(32)
        val n0 = n.mod(r32)
        val n0inv = r32.subtract(n0.modInverse(r32)).mod(r32).toLong().toInt()

        val r = BigInteger.ONE.shiftLeft(2048)
        val rr = r.multiply(r).mod(n)

        val modLe = toFixed256LittleEndian(n)
        val rrLe = toFixed256LittleEndian(rr)
        val exp = pub.publicExponent.toInt()

        val struct524 = ByteBuffer.allocate(524).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(64) // 2048 bits / 32 bits = 64 mots
            putInt(n0inv)
            put(modLe)
            put(rrLe)
            putInt(exp)
        }.array()

        val b64 = Base64.encodeToString(struct524, Base64.NO_WRAP)
        return "$b64 yanis@zfold5\u0000".toByteArray(Charsets.US_ASCII)
    }

    private fun toFixed256LittleEndian(bi: BigInteger): ByteArray {
        val be = bi.toByteArray() // big-endian signé (peut avoir 1 octet 0x00 de signe en tête)
        val out = ByteArray(256)
        var srcIdx = be.size - 1
        var dstIdx = 0
        while (srcIdx >= 0 && dstIdx < 256) {
            out[dstIdx++] = be[srcIdx--]
        }
        return out
    }
}

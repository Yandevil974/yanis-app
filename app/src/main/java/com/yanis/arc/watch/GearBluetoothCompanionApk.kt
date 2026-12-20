package com.yanis.arc.watch

import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.os.Environment
import android.provider.MediaStore
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.X509Certificate
import java.util.Calendar
import java.util.zip.CRC32
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import javax.security.auth.x500.X500Principal
import javax.xml.parsers.SAXParserFactory

/**
 * v76 — Assembleur d'APK compagnon Bluetooth Galaxy Wearable basé sur un vrai modèle compilé
 * par Google `aapt2` + `d8` (`assets/gear_companion_template.apk` : `AndroidManifest.xml`,
 * `resources.arsc`, `classes.dex` et icône PNG), aligné 4 octets (`0xd935` identique dans
 * Local File Header et Central Directory) et signé APK Signature Scheme v2 via AndroidKeyStore.
 *
 * Corrige les deux causes d'« Échec d'installation » sur Galaxy Z Fold 5 (One UI 6.1, Android 14) :
 * 1) L'APK généré est désormais un vrai APK complet compilé par `aapt2` + `d8` (avec `resources.arsc`,
 *    icône et `classes.dex`), et non plus une coquille sans ressources ni code rejetée par One UI / Play Protect ;
 * 2) L'ouverture passe par « Mes fichiers » Samsung (`com.sec.android.app.myfiles`) au lieu du
 *    sélecteur AOSP `ACTION_VIEW_DOWNLOADS` (dont les URI `msf:` échouent dans PackageInstaller).
 */
object GearBluetoothCompanionApk {

    private const val TEMPLATE_ASSET_NAME = "gear_companion_template.apk"
    private const val ANDROID_URI = "http://schemas.android.com/apk/res/android"
    private const val WATCH_MANAGER_PERMISSION = "com.samsung.wmanager.APP"
    private const val COMPANION_PKG_PREFIX = "com.yanis.arc.wcarrier.p"

    private const val TPL_PKG = "com.yanis.arc.wcarrier.tpl000000"
    private const val TPL_VER_NAME = "YANIS_TPL_VER_NAME"
    private const val TPL_APP_LABEL = "YANIS_TPL_APP_LABEL"
    private const val TPL_TIZEN_ID = "YANIS_TPL_TIZEN_ID"
    private const val TPL_TIZEN_VER = "YANIS_TPL_TIZEN_VER"
    private const val TPL_EXT_KIND = "YANIS_TPL_EXT_KIND"

    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEYSTORE_ALIAS = "yanis_gear_bt_companion_v1"

    private const val ATTR_LABEL = 0x01010001
    private const val ATTR_NAME = 0x01010003
    private const val ATTR_HAS_CODE = 0x0101000c
    private const val ATTR_VALUE = 0x01010024
    private const val ATTR_MIN_SDK = 0x0101020c
    private const val ATTR_VERSION_CODE = 0x0101021b
    private const val ATTR_VERSION_NAME = 0x0101021c
    private const val ATTR_TARGET_SDK = 0x01010270
    private const val ATTR_ALLOW_BACKUP = 0x01010280

    private const val CHUNK_SIZE = 1024 * 1024
    private const val COPY_BUF = 64 * 1024
    private const val SIG_RSA_PKCS1_V1_5_SHA256 = 0x0103
    private const val APK_SIG_BLOCK_V2_ID = 0x7109871a
    private const val VERITY_PADDING_BLOCK_ID = 0x42726577
    private const val EPOCH_2026_SEC = 1_767_225_600L

    data class TizenMeta(
        val ext: String, // "tpk" ou "wgt"
        val packageId: String,
        val version: String,
        val displayName: String,
        val requiredApiVersion: String?
    )

    data class SavedCompanionApk(
        val downloadFileName: String,
        val androidPackageName: String,
        val tizenMeta: TizenMeta,
        val openedSamsungMyFiles: Boolean,
        val pkgSizeBytes: Int,
        val estimatedBluetoothSeconds: Int
    )

    fun openGalaxyWearable(ctx: Context): Boolean {
        val launch = runCatching {
            ctx.packageManager.getLaunchIntentForPackage("com.samsung.android.app.watchmanager")
        }.getOrNull() ?: return false
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            ctx.startActivity(launch)
            true
        }.getOrDefault(false)
    }

    /**
     * Ouvre prioritairement l'application officielle Samsung « Mes fichiers » (`com.sec.android.app.myfiles`)
     * où l'utilisateur a déjà autorisé l'installation d'APK (et qui évite le bug `msf:` de DocumentsUI).
     */
    fun openDownloadsInMyFiles(ctx: Context): Boolean {
        // 1. Samsung Mes fichiers (Z Fold 5 One UI)
        val samsungLaunch = runCatching {
            ctx.packageManager.getLaunchIntentForPackage("com.sec.android.app.myfiles")
        }.getOrNull()
        if (samsungLaunch != null) {
            samsungLaunch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { ctx.startActivity(samsungLaunch) }.isSuccess) {
                return true
            }
        }
        // 2. Repli générique si Mes fichiers est absent
        return runCatching {
            val intent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(intent)
            false
        }.getOrDefault(false)
    }

    fun inspectTizenPackageBytes(pkgBytes: ByteArray, fallbackName: String): TizenMeta {
        var nativeXml: ByteArray? = null
        var webXml: ByteArray? = null
        ZipInputStream(ByteArrayInputStream(pkgBytes)).use { zis ->
            while (true) {
                val e = zis.nextEntry ?: break
                val n = e.name.replace('\\', '/').trimStart('/')
                if (n.equals("tizen-manifest.xml", ignoreCase = true)) {
                    nativeXml = zis.readBytes()
                    break
                } else if (n.equals("config.xml", ignoreCase = true)) {
                    webXml = zis.readBytes()
                    break
                }
                zis.closeEntry()
            }
        }
        nativeXml?.let { return parseNativeManifest(it, fallbackName) }
        webXml?.let { return parseWebManifest(it, fallbackName) }
        error("Archive Tizen invalide : ni tizen-manifest.xml ni config.xml trouvé.")
    }

    /**
     * Vérifie que `api-version` / `required_version` du paquet Tizen ne dépasse pas le firmware
     * de la Gear S3 (`Tizen 4.0.0.7`). Un paquet compilé pour `5.0` / `5.5` (ex. Internet 5.0.9)
     * échoue systématiquement sur Gear S3 avec `Operation not allowed [-4]`.
     */
    fun isCompatibleWithGearS3(apiVersion: String?): Boolean {
        val raw = apiVersion?.trim().orEmpty()
        if (raw.isEmpty()) return true
        val parts = raw.split('.').map { seg ->
            seg.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
        }
        val maxGearS3 = intArrayOf(4, 0, 0, 7)
        for (i in 0 until maxOf(parts.size, maxGearS3.size)) {
            val p = parts.getOrElse(i) { 0 }
            val m = maxGearS3.getOrElse(i) { 0 }
            if (p < m) return true
            if (p > m) return false
        }
        return true
    }

    suspend fun createAndSaveToDownloads(
        ctx: Context,
        fileNameHint: String,
        pkgBytes: ByteArray,
        onStep: (String) -> Unit = {}
    ): Result<SavedCompanionApk> = withContext(Dispatchers.IO) {
        val workDir = File(ctx.cacheDir, "gear_bt_build").apply { mkdirs() }
        val ts = System.currentTimeMillis()
        val srcFile = File(workDir, "src_$ts.pkg")
        val unsignedFile = File(workDir, "unsigned_$ts.apk")
        val signedFile = File(workDir, "signed_$ts.apk")

        runCatching {
            try {
                srcFile.writeBytes(pkgBytes)
                onStep("Lecture du manifeste Tizen ($fileNameHint)…")
                val meta = readTizenMeta(srcFile, fileNameHint)
                if (!isCompatibleWithGearS3(meta.requiredApiVersion)) {
                    error(
                        "Ce paquet (${meta.displayName} v${meta.version}) exige Tizen ${meta.requiredApiVersion}, " +
                            "alors que la Gear S3 tourne sous Tizen 4.0.0.7 (erreur -4 garantie). " +
                            "Choisis une version compatible Tizen ≤ 4.0."
                    )
                }

                val androidPkg = companionPackageName(meta.packageId)
                val versionCode = (((System.currentTimeMillis() / 1000L) - EPOCH_2026_SEC)
                    .coerceAtLeast(1L)
                    .coerceAtMost(Int.MAX_VALUE.toLong())).toInt()
                val label = sanitizeLabel("${meta.displayName} (Gear S3)")
                val verName = meta.version.take(64).ifBlank { "1.0" }

                val replacements = mapOf(
                    TPL_PKG to androidPkg,
                    TPL_VER_NAME to verName,
                    TPL_APP_LABEL to label,
                    TPL_TIZEN_ID to meta.packageId.take(128),
                    TPL_TIZEN_VER to verName,
                    TPL_EXT_KIND to meta.ext
                )

                onStep("Assemblage de l'APK compagnon Galaxy Wearable (${meta.displayName})…")
                val templateEntries = loadPatchedTemplateEntries(ctx, replacements, versionCode)

                val zipMeta = writeStoredAlignedZip(
                    outFile = unsignedFile,
                    templateEntries = templateEntries,
                    assetName = "assets/watcher.${meta.ext}",
                    assetSourceFile = srcFile
                )

                onStep("Signature APK v2 sur le Z Fold 5…")
                val (privKey, cert) = getOrCreateSigningKey()
                signApkV2Streaming(
                    unsignedFile = unsignedFile,
                    cdOffset = zipMeta.cdOffset,
                    eocdOffset = zipMeta.eocdOffset,
                    privateKey = privKey,
                    certificate = cert,
                    signedOutFile = signedFile
                )

                val cleanBase = meta.displayName
                    .replace(Regex("[^A-Za-z0-9._-]+"), "_")
                    .trim('_')
                    .take(32)
                    .ifBlank { "Paquet" }
                val cleanVer = verName
                    .replace(Regex("[^A-Za-z0-9._-]+"), "_")
                    .trim('_')
                    .take(16)
                val dlName = if (cleanVer.isNotEmpty()) {
                    "GearS3_${cleanBase}_$cleanVer.apk"
                } else {
                    "GearS3_${cleanBase}.apk"
                }

                onStep("Enregistrement de $dlName dans Téléchargements…")
                saveFileToMediaStoreDownloads(ctx, signedFile, dlName)
                val openedSamsung = openDownloadsInMyFiles(ctx)
                val estBtSec = 20 + (pkgBytes.size / 110_000)

                SavedCompanionApk(
                    downloadFileName = dlName,
                    androidPackageName = androidPkg,
                    tizenMeta = meta,
                    openedSamsungMyFiles = openedSamsung,
                    pkgSizeBytes = pkgBytes.size,
                    estimatedBluetoothSeconds = estBtSec
                )
            } finally {
                runCatching { srcFile.delete() }
                runCatching { unsignedFile.delete() }
                runCatching { signedFile.delete() }
            }
        }
    }

    private fun loadPatchedTemplateEntries(
        ctx: Context,
        replacements: Map<String, String>,
        newVersionCode: Int
    ): List<Pair<String, ByteArray>> {
        val rawTemplateBytes = runCatching {
            ctx.assets.open(TEMPLATE_ASSET_NAME).use { it.readBytes() }
        }.getOrNull()

        if (rawTemplateBytes != null && rawTemplateBytes.isNotEmpty()) {
            val out = ArrayList<Pair<String, ByteArray>>()
            var sawManifest = false
            ZipInputStream(ByteArrayInputStream(rawTemplateBytes)).use { zis ->
                while (true) {
                    val e = zis.nextEntry ?: break
                    if (!e.isDirectory && !e.name.startsWith("META-INF/")) {
                        var data = zis.readBytes()
                        if (e.name == "AndroidManifest.xml") {
                            data = rewriteCompiledManifest(data, replacements, newVersionCode)
                            sawManifest = true
                        }
                        out.add(e.name to data)
                    }
                    zis.closeEntry()
                }
            }
            if (sawManifest) return out
        }

        // Repli autonome si exécuté hors APK compilé CI
        val fallback = rewriteCompiledManifest(buildFallbackTemplateAxml(), replacements, newVersionCode)
        return listOf("AndroidManifest.xml" to fallback)
    }

    private fun saveFileToMediaStoreDownloads(ctx: Context, src: File, displayName: String) {
        val resolver = ctx.contentResolver
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI

        runCatching {
            resolver.delete(
                collection,
                "${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
                arrayOf(displayName)
            )
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/vnd.android.package-archive")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values)
            ?: error("Impossible de créer $displayName dans Téléchargements.")

        try {
            val out = resolver.openOutputStream(uri)
                ?: error("Impossible d'écrire $displayName dans Téléchargements.")
            out.use { dst ->
                FileInputStream(src).use { input ->
                    input.copyTo(dst, COPY_BUF)
                }
                dst.flush()
            }
            val done = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(uri, done, null, null)
            runCatching {
                val publicFile = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    displayName
                )
                MediaScannerConnection.scanFile(
                    ctx,
                    arrayOf(publicFile.absolutePath),
                    arrayOf("application/vnd.android.package-archive"),
                    null
                )
            }
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
    }

    @Synchronized
    private fun getOrCreateSigningKey(): Pair<PrivateKey, X509Certificate> {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        if (!ks.containsAlias(KEYSTORE_ALIAS)) {
            val notBefore = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
            val notAfter = Calendar.getInstance().apply { add(Calendar.YEAR, 30) }
            val spec = KeyGenParameterSpec.Builder(KEYSTORE_ALIAS, KeyProperties.PURPOSE_SIGN)
                .setKeySize(2048)
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                .setCertificateSubject(X500Principal("CN=YANIS Gear Companion"))
                .setCertificateNotBefore(notBefore.time)
                .setCertificateNotAfter(notAfter.time)
                .build()
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, KEYSTORE_PROVIDER)
                .apply { initialize(spec) }
                .generateKeyPair()
        }
        val priv = ks.getKey(KEYSTORE_ALIAS, null) as PrivateKey
        val cert = ks.getCertificateChain(KEYSTORE_ALIAS).first() as X509Certificate
        return priv to cert
    }

    private fun companionPackageName(tizenPkgId: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(tizenPkgId.toByteArray(Charsets.UTF_8))
        return COMPANION_PKG_PREFIX + digest.take(10).joinToString("") { "%02x".format(it) }
    }

    private fun sanitizeLabel(raw: String): String =
        raw.filter { !it.isISOControl() }.trim().take(80).ifBlank { "App Gear S3" }

    // ===================== LECTURE MANIFESTE TIZEN (.TPK / .WGT) =====================

    private fun readTizenMeta(file: File, fallbackName: String): TizenMeta {
        ZipFile(file).use { zip ->
            zip.getEntry("tizen-manifest.xml")?.let { entry ->
                val xml = zip.getInputStream(entry).use { it.readBytes() }
                return parseNativeManifest(xml, fallbackName)
            }
            zip.getEntry("config.xml")?.let { entry ->
                val xml = zip.getInputStream(entry).use { it.readBytes() }
                return parseWebManifest(xml, fallbackName)
            }
        }
        error("Archive Tizen invalide : ni tizen-manifest.xml ni config.xml trouvé.")
    }

    private fun parseNativeManifest(xml: ByteArray, fallbackName: String): TizenMeta {
        rejectDtd(xml)
        var pkgId = ""
        var ver = "1.0"
        var apiVer: String? = null
        var label: String? = null
        val handler = object : DefaultHandler() {
            var depth = 0
            var inLabel = false
            val buf = StringBuilder()
            override fun startElement(uri: String, local: String, qName: String, a: Attributes) {
                depth++
                val tag = local.ifEmpty { qName.substringAfter(':') }
                if (depth == 1 && tag == "manifest") {
                    pkgId = a.getValue("package").orEmpty().trim()
                    ver = a.getValue("version")?.trim()?.ifEmpty { "1.0" } ?: "1.0"
                    apiVer = a.getValue("api-version")?.trim()?.ifEmpty { null }
                } else if (depth == 3 && tag == "label" && label == null && a.getValue("xml:lang") == null) {
                    inLabel = true
                    buf.setLength(0)
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (inLabel) buf.append(ch, start, length)
            }

            override fun endElement(uri: String, local: String, qName: String) {
                val tag = local.ifEmpty { qName.substringAfter(':') }
                if (inLabel && tag == "label") {
                    label = buf.toString().trim().ifEmpty { null }
                    inLabel = false
                }
                depth--
            }
        }
        SAXParserFactory.newInstance().apply { isNamespaceAware = true }
            .newSAXParser().parse(InputSource(xml.inputStream()), handler)
        require(pkgId.isNotEmpty()) { "tizen-manifest.xml sans identifiant package." }
        return TizenMeta(
            ext = "tpk",
            packageId = pkgId,
            version = ver,
            displayName = label ?: fallbackName.substringBeforeLast('.').ifBlank { pkgId },
            requiredApiVersion = apiVer
        )
    }

    private fun parseWebManifest(xml: ByteArray, fallbackName: String): TizenMeta {
        rejectDtd(xml)
        var pkgId = ""
        var ver = "1.0"
        var reqVer: String? = null
        var name: String? = null
        val handler = object : DefaultHandler() {
            var depth = 0
            var inName = false
            val buf = StringBuilder()
            override fun startElement(uri: String, local: String, qName: String, a: Attributes) {
                depth++
                val tag = local.ifEmpty { qName.substringAfter(':') }
                when {
                    depth == 1 && tag == "widget" -> {
                        ver = a.getValue("version")?.trim()?.ifEmpty { "1.0" } ?: "1.0"
                    }
                    depth == 2 && tag == "application" -> {
                        val p = a.getValue("package")?.trim().orEmpty()
                        if (p.isNotEmpty()) pkgId = p
                        val rv = a.getValue("required_version")?.trim()?.ifEmpty { null }
                        if (rv != null) reqVer = rv
                    }
                    depth == 2 && tag == "name" && name == null && a.getValue("xml:lang") == null -> {
                        inName = true
                        buf.setLength(0)
                    }
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (inName) buf.append(ch, start, length)
            }

            override fun endElement(uri: String, local: String, qName: String) {
                val tag = local.ifEmpty { qName.substringAfter(':') }
                if (inName && tag == "name") {
                    name = buf.toString().trim().ifEmpty { null }
                    inName = false
                }
                depth--
            }
        }
        SAXParserFactory.newInstance().apply { isNamespaceAware = true }
            .newSAXParser().parse(InputSource(xml.inputStream()), handler)
        require(pkgId.isNotEmpty()) { "config.xml sans identifiant tizen:application package." }
        return TizenMeta(
            ext = "wgt",
            packageId = pkgId,
            version = ver,
            displayName = name ?: fallbackName.substringBeforeLast('.').ifBlank { pkgId },
            requiredApiVersion = reqVer
        )
    }

    private fun rejectDtd(xml: ByteArray) {
        val head = String(xml, 0, minOf(xml.size, 4096), Charsets.ISO_8859_1)
        require(!head.contains("<!DOCTYPE", ignoreCase = true) && !head.contains("<!ENTITY", ignoreCase = true)) {
            "Manifeste XML avec DTD refusé."
        }
    }

    // ===================== RÉÉCRITURE AXML COMPILÉ PAR AAPT2 =====================

    private fun rewriteCompiledManifest(
        xml: ByteArray,
        replacements: Map<String, String>,
        newVersionCode: Int
    ): ByteArray {
        require(xml.size >= 8) { "AXML trop court." }
        val inBuf = ByteBuffer.wrap(xml).order(ByteOrder.LITTLE_ENDIAN)
        require(inBuf.getInt(0) == 0x00080003 && inBuf.getInt(4) == xml.size) { "En-tête AXML invalide." }

        var at = 8
        var poolOff = -1
        var poolSize = 0
        while (at < xml.size) {
            require(xml.size - at >= 8) { "Chunk AXML tronqué." }
            val ctype = inBuf.getShort(at).toInt() and 0xffff
            val hdrLen = inBuf.getShort(at + 2).toInt() and 0xffff
            val clen = inBuf.getInt(at + 4)
            require(hdrLen >= 8 && clen >= hdrLen && clen <= xml.size - at) { "Taille de chunk AXML invalide." }
            if (ctype == 0x0001) {
                require(poolOff < 0) { "Plusieurs StringPools dans AXML." }
                poolOff = at
                poolSize = clen
            }
            at += clen
        }
        require(poolOff >= 0 && (inBuf.getShort(poolOff + 2).toInt() and 0xffff) == 28 && poolSize >= 28) {
            "StringPool AXML introuvable."
        }

        val strCount = inBuf.getInt(poolOff + 8)
        val styleCount = inBuf.getInt(poolOff + 12)
        val flags = inBuf.getInt(poolOff + 16)
        val strStart = inBuf.getInt(poolOff + 20)
        val styleStart = inBuf.getInt(poolOff + 24)
        require(strCount in 1..4096 && styleCount == 0 && styleStart == 0 && strStart == 28 + 4 * strCount) {
            "Format de StringPool AXML non supporté."
        }

        val utf8 = (flags and 0x100) != 0
        val newStrings = ByteArrayOutputStream()
        val newOffsets = IntArray(strCount)
        val found = HashSet<String>()

        for (i in 0 until strCount) {
            val rel = inBuf.getInt(poolOff + 28 + i * 4)
            require(rel in 0 until (poolSize - strStart)) { "Offset de chaîne AXML hors limites." }
            val slice = ByteBuffer.wrap(xml, poolOff + strStart + rel, poolSize - strStart - rel)
                .slice()
                .order(ByteOrder.LITTLE_ENDIAN)
            var txt = readPoolString(slice, utf8)
            val rep = replacements[txt]
            if (rep != null) {
                found.add(txt)
                txt = rep
            }
            require(txt.indexOf('\u0000') < 0 && txt.length <= 0x7fff) { "Chaîne AXML invalide." }
            newOffsets[i] = newStrings.size()
            newStrings.write(txt.length and 0xff)
            newStrings.write((txt.length ushr 8) and 0xff)
            newStrings.write(txt.toByteArray(Charsets.UTF_16LE))
            newStrings.write(0)
            newStrings.write(0)
        }
        check(found == replacements.keys) {
            "Marqueurs manquants dans le modèle compagnon : ${replacements.keys - found}"
        }
        while ((newStrings.size() and 3) != 0) newStrings.write(0)

        val strBytes = newStrings.toByteArray()
        val updatedPoolSize = strStart + strBytes.size
        val total = xml.size - poolSize + updatedPoolSize
        val out = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        out.put(xml, 0, poolOff)
        out.putShort(1.toShort())
            .putShort(28.toShort())
            .putInt(updatedPoolSize)
            .putInt(strCount)
            .putInt(0)
            .putInt(flags and 0x101.inv())
            .putInt(strStart)
            .putInt(0)
        for (o in newOffsets) out.putInt(o)
        out.put(strBytes)
        out.put(xml, poolOff + poolSize, xml.size - poolOff - poolSize)
        out.putInt(4, total)

        val patched = out.array()
        val pBuf = ByteBuffer.wrap(patched).order(ByteOrder.LITTLE_ENDIAN)
        var resIds = IntArray(0)
        var pos = 8
        var patchedVc = false
        while (pos < patched.size) {
            val ctype = pBuf.getShort(pos).toInt() and 0xffff
            val clen = pBuf.getInt(pos + 4)
            if (ctype == 0x0180) {
                val n = (clen - 8) / 4
                resIds = IntArray(n) { idx -> pBuf.getInt(pos + 8 + idx * 4) }
            } else if (ctype == 0x0102 && !patchedVc) {
                val attrCount = pBuf.getShort(pos + 28).toInt() and 0xffff
                for (idx in 0 until attrCount) {
                    val apos = pos + 36 + idx * 20
                    val nameIdx = pBuf.getInt(apos + 4)
                    val dtype = patched[apos + 15].toInt() and 0xff
                    if (nameIdx in resIds.indices && resIds[nameIdx] == ATTR_VERSION_CODE && dtype == 0x10) {
                        pBuf.putInt(apos + 16, newVersionCode)
                        patchedVc = true
                        break
                    }
                }
            }
            pos += clen
        }
        check(patchedVc) { "Attribut android:versionCode introuvable dans AndroidManifest.xml." }
        return patched
    }

    private fun readPoolString(buf: ByteBuffer, utf8: Boolean): String {
        val chars = readPoolLength(buf, utf8)
        val byteLen = if (utf8) readPoolLength(buf, true) else chars * 2
        val data = ByteArray(byteLen)
        buf.get(data)
        if (utf8) {
            require(buf.get().toInt() == 0) { "Chaîne UTF-8 non terminée." }
            return String(data, Charsets.UTF_8)
        } else {
            require(buf.short.toInt() == 0) { "Chaîne UTF-16 non terminée." }
            return String(data, Charsets.UTF_16LE)
        }
    }

    private fun readPoolLength(buf: ByteBuffer, utf8: Boolean): Int {
        return if (utf8) {
            val first = buf.get().toInt() and 0xff
            if ((first and 0x80) == 0) first else ((first and 0x7f) shl 8) or (buf.get().toInt() and 0xff)
        } else {
            val first = buf.short.toInt() and 0xffff
            if ((first and 0x8000) == 0) first else ((first and 0x7fff) shl 16) or (buf.short.toInt() and 0xffff)
        }
    }

    // ===================== ZIP STORED ALIGNÉ 4 OCTETS (LFH == CDE) =====================

    private data class ZipOffsets(val cdOffset: Long, val eocdOffset: Long)

    private fun writeStoredAlignedZip(
        outFile: File,
        templateEntries: List<Pair<String, ByteArray>>,
        assetName: String,
        assetSourceFile: File
    ): ZipOffsets {
        val dosTime = 0
        val dosDate = (46 shl 9) or (1 shl 5) or 1 // 2026-01-01
        val cd = ByteArrayOutputStream()
        var written = 0L

        val assetCrc = CRC32()
        var assetLen = 0L
        FileInputStream(assetSourceFile).use { input ->
            val buf = ByteArray(COPY_BUF)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                assetCrc.update(buf, 0, n)
                assetLen += n
            }
        }
        require(assetLen in 1L..0x7fff_ffffL) { "Taille de paquet Tizen hors limites ($assetLen)." }

        val totalEntries = templateEntries.size + 1

        FileOutputStream(outFile).buffered().use { out ->
            fun writeEntryHeaderAndCde(name: String, size: Int, crc: Long) {
                val nb = name.toByteArray(Charsets.UTF_8)
                val pad = (-(written + 30L + nb.size + 4L).toInt()) and 3
                val extra = ByteBuffer.allocate(4 + pad).order(ByteOrder.LITTLE_ENDIAN)
                    .putShort(0xd935.toShort())
                    .putShort(pad.toShort())
                    .array()
                val lfhOffset = written.toInt()
                val lfh = ByteBuffer.allocate(30 + nb.size + extra.size).order(ByteOrder.LITTLE_ENDIAN)
                    .putInt(0x04034b50)
                    .putShort(20)
                    .putShort(0)
                    .putShort(0) // STORED
                    .putShort(dosTime.toShort())
                    .putShort(dosDate.toShort())
                    .putInt(crc.toInt())
                    .putInt(size)
                    .putInt(size)
                    .putShort(nb.size.toShort())
                    .putShort(extra.size.toShort())
                    .put(nb)
                    .put(extra)
                    .array()
                out.write(lfh)
                written += lfh.size

                val cde = ByteBuffer.allocate(46 + nb.size + extra.size).order(ByteOrder.LITTLE_ENDIAN)
                    .putInt(0x02014b50)
                    .putShort(20)
                    .putShort(20)
                    .putShort(0)
                    .putShort(0)
                    .putShort(dosTime.toShort())
                    .putShort(dosDate.toShort())
                    .putInt(crc.toInt())
                    .putInt(size)
                    .putInt(size)
                    .putShort(nb.size.toShort())
                    .putShort(extra.size.toShort())
                    .putShort(0)
                    .putShort(0)
                    .putShort(0)
                    .putInt(0)
                    .putInt(lfhOffset)
                    .put(nb)
                    .put(extra)
                    .array()
                cd.write(cde)
            }

            // 1. Toutes les entrées du modèle aapt2 + d8 (AndroidManifest.xml, resources.arsc, classes.dex, icône)
            for ((entryName, entryBytes) in templateEntries) {
                val crc = CRC32().apply { update(entryBytes) }.value
                writeEntryHeaderAndCde(entryName, entryBytes.size, crc)
                out.write(entryBytes)
                written += entryBytes.size
            }

            // 2. assets/watcher.<tpk|wgt>
            writeEntryHeaderAndCde(assetName, assetLen.toInt(), assetCrc.value)
            FileInputStream(assetSourceFile).use { input ->
                val buf = ByteArray(COPY_BUF)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    written += n
                }
            }

            val cdOffset = written
            val cdBytes = cd.toByteArray()
            out.write(cdBytes)
            written += cdBytes.size

            val eocdOffset = written
            val eocd = ByteBuffer.allocate(22).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(0x06054b50)
                .putShort(0)
                .putShort(0)
                .putShort(totalEntries.toShort())
                .putShort(totalEntries.toShort())
                .putInt(cdBytes.size)
                .putInt(cdOffset.toInt())
                .putShort(0)
                .array()
            out.write(eocd)
            out.flush()
            return ZipOffsets(cdOffset = cdOffset, eocdOffset = eocdOffset)
        }
    }

    // ===================== APK SIGNATURE SCHEME V2 (PUR JCA, SANS APKSIG) =====================

    private fun signApkV2Streaming(
        unsignedFile: File,
        cdOffset: Long,
        eocdOffset: Long,
        privateKey: PrivateKey,
        certificate: X509Certificate,
        signedOutFile: File
    ) {
        val totalLen = unsignedFile.length()
        require(totalLen == eocdOffset + 22L) { "EOCD inattendu ($totalLen != ${eocdOffset + 22L})" }

        val contentDigest = RandomAccessFile(unsignedFile, "r").use { raf ->
            val bounds = arrayOf(
                0L to cdOffset,
                cdOffset to eocdOffset,
                eocdOffset to totalLen
            )
            val chunkDigests = ArrayList<ByteArray>()
            val chunkMd = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(COPY_BUF)

            for ((start, end) in bounds) {
                var pos = start
                while (pos < end) {
                    val chunkLen = minOf(CHUNK_SIZE.toLong(), end - pos).toInt()
                    chunkMd.reset()
                    chunkMd.update(0xa5.toByte())
                    chunkMd.update(leInt(chunkLen))
                    raf.seek(pos)
                    var rem = chunkLen
                    while (rem > 0) {
                        val r = raf.read(buf, 0, minOf(buf.size, rem))
                        if (r <= 0) error("Fin de fichier inattendue pendant le calcul SHA-256.")
                        chunkMd.update(buf, 0, r)
                        rem -= r
                    }
                    chunkDigests.add(chunkMd.digest())
                    pos += chunkLen
                }
            }

            val topMd = MessageDigest.getInstance("SHA-256")
            topMd.update(0x5a.toByte())
            topMd.update(leInt(chunkDigests.size))
            for (d in chunkDigests) topMd.update(d)
            topMd.digest()
        }

        val certDer = certificate.encoded
        val spkiDer = certificate.publicKey.encoded

        val digestsSeq = lpBytes(lpBytes(concat(leInt(SIG_RSA_PKCS1_V1_5_SHA256), lpBytes(contentDigest))))
        val certsSeq = lpBytes(lpBytes(certDer))
        val additionalAttrs = lpBytes(ByteArray(0))
        val signedData = concat(digestsSeq, certsSeq, additionalAttrs)

        val signerEngine = Signature.getInstance("SHA256withRSA")
        signerEngine.initSign(privateKey)
        signerEngine.update(signedData)
        val sigBytes = signerEngine.sign()

        val verifyEngine = Signature.getInstance("SHA256withRSA")
        verifyEngine.initVerify(certificate)
        verifyEngine.update(signedData)
        check(verifyEngine.verify(sigBytes)) { "Échec d'auto-vérification RSA-SHA256 de la clé compagnon." }

        val sigsSeq = lpBytes(lpBytes(concat(leInt(SIG_RSA_PKCS1_V1_5_SHA256), lpBytes(sigBytes))))
        val signerStruct = concat(lpBytes(signedData), sigsSeq, lpBytes(spkiDer))
        val v2Value = lpBytes(lpBytes(signerStruct))

        val v2Pair = ByteBuffer.allocate(8 + 4 + v2Value.size).order(ByteOrder.LITTLE_ENDIAN)
            .putLong(4L + v2Value.size)
            .putInt(APK_SIG_BLOCK_V2_ID)
            .put(v2Value)
            .array()

        val baseLen = 8 + v2Pair.size + 8 + 16
        val rem4096 = baseLen % 4096
        val padPair = if (rem4096 == 0) {
            ByteArray(0)
        } else {
            var need = 4096 - rem4096
            if (need < 12) need += 4096
            val zeros = need - 12
            ByteBuffer.allocate(12 + zeros).order(ByteOrder.LITTLE_ENDIAN)
                .putLong(4L + zeros)
                .putInt(VERITY_PADDING_BLOCK_ID)
                .array()
        }

        val blockSizeExclTop = (v2Pair.size + padPair.size + 8 + 16).toLong()
        val sigBlock = ByteBuffer.allocate(8 + v2Pair.size + padPair.size + 8 + 16)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putLong(blockSizeExclTop)
            .put(v2Pair)
            .put(padPair)
            .putLong(blockSizeExclTop)
            .put("APK Sig Block 42".toByteArray(Charsets.US_ASCII))
            .array()

        RandomAccessFile(unsignedFile, "r").use { raf ->
            FileOutputStream(signedOutFile).buffered().use { out ->
                val buf = ByteArray(COPY_BUF)
                raf.seek(0L)
                var left = cdOffset
                while (left > 0L) {
                    val n = raf.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                    if (n <= 0) error("Lecture incomplète avant Central Directory.")
                    out.write(buf, 0, n)
                    left -= n
                }
                out.write(sigBlock)
                raf.seek(cdOffset)
                left = eocdOffset - cdOffset
                while (left > 0L) {
                    val n = raf.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                    if (n <= 0) error("Lecture incomplète du Central Directory.")
                    out.write(buf, 0, n)
                    left -= n
                }
                val eocd = ByteArray(22)
                raf.seek(eocdOffset)
                raf.readFully(eocd)
                ByteBuffer.wrap(eocd).order(ByteOrder.LITTLE_ENDIAN)
                    .putInt(16, (cdOffset + sigBlock.size).toInt())
                out.write(eocd)
                out.flush()
            }
        }
    }

    private fun leInt(v: Int): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array()

    private fun lpBytes(b: ByteArray): ByteArray =
        ByteBuffer.allocate(4 + b.size).order(ByteOrder.LITTLE_ENDIAN).putInt(b.size).put(b).array()

    private fun concat(vararg parts: ByteArray): ByteArray {
        val total = parts.sumOf { it.size }
        val out = ByteBuffer.allocate(total)
        for (p in parts) out.put(p)
        return out.array()
    }

    // ===================== REPLI AXML AUTONOME (HORS BUILD CI) =====================

    private sealed interface AxmlVal {
        data class Str(val v: String) : AxmlVal
        data class IntDec(val v: Int) : AxmlVal
        data class Bool(val v: Boolean) : AxmlVal
    }

    private data class AxmlAttr(
        val name: String,
        val value: AxmlVal,
        val nsUri: String? = null,
        val resId: Int? = null
    )

    private class AxmlElem(
        val name: String,
        val attrs: List<AxmlAttr> = emptyList(),
        val children: List<AxmlElem> = emptyList()
    )

    private fun buildFallbackTemplateAxml(): ByteArray {
        val root = AxmlElem(
            name = "manifest",
            attrs = listOf(
                AxmlAttr("versionCode", AxmlVal.IntDec(1), ANDROID_URI, ATTR_VERSION_CODE),
                AxmlAttr("versionName", AxmlVal.Str(TPL_VER_NAME), ANDROID_URI, ATTR_VERSION_NAME),
                AxmlAttr("package", AxmlVal.Str(TPL_PKG))
            ),
            children = listOf(
                AxmlElem(
                    "uses-sdk",
                    listOf(
                        AxmlAttr("minSdkVersion", AxmlVal.IntDec(26), ANDROID_URI, ATTR_MIN_SDK),
                        AxmlAttr("targetSdkVersion", AxmlVal.IntDec(34), ANDROID_URI, ATTR_TARGET_SDK)
                    )
                ),
                AxmlElem(
                    "uses-permission",
                    listOf(AxmlAttr("name", AxmlVal.Str(WATCH_MANAGER_PERMISSION), ANDROID_URI, ATTR_NAME))
                ),
                AxmlElem(
                    "application",
                    listOf(
                        AxmlAttr("label", AxmlVal.Str(TPL_APP_LABEL), ANDROID_URI, ATTR_LABEL),
                        AxmlAttr("hasCode", AxmlVal.Bool(false), ANDROID_URI, ATTR_HAS_CODE),
                        AxmlAttr("allowBackup", AxmlVal.Bool(false), ANDROID_URI, ATTR_ALLOW_BACKUP)
                    ),
                    children = listOf(
                        AxmlElem(
                            "meta-data",
                            listOf(
                                AxmlAttr("name", AxmlVal.Str("com.yanis.arc.TIZEN_PACKAGE_ID"), ANDROID_URI, ATTR_NAME),
                                AxmlAttr("value", AxmlVal.Str(TPL_TIZEN_ID), ANDROID_URI, ATTR_VALUE)
                            )
                        ),
                        AxmlElem(
                            "meta-data",
                            listOf(
                                AxmlAttr("name", AxmlVal.Str("com.yanis.arc.TIZEN_VERSION"), ANDROID_URI, ATTR_NAME),
                                AxmlAttr("value", AxmlVal.Str(TPL_TIZEN_VER), ANDROID_URI, ATTR_VALUE)
                            )
                        ),
                        AxmlElem(
                            "meta-data",
                            listOf(
                                AxmlAttr("name", AxmlVal.Str("com.yanis.arc.TIZEN_KIND"), ANDROID_URI, ATTR_NAME),
                                AxmlAttr("value", AxmlVal.Str(TPL_EXT_KIND), ANDROID_URI, ATTR_VALUE)
                            )
                        )
                    )
                )
            )
        )

        val withId = sortedMapOf<Int, String>()
        val others = LinkedHashSet<String>()

        fun visit(el: AxmlElem) {
            others += el.name
            for (a in el.attrs) {
                if (a.resId != null) withId[a.resId] = a.name else others += a.name
                a.nsUri?.let { others += it }
                (a.value as? AxmlVal.Str)?.let { others += it.v }
            }
            el.children.forEach(::visit)
        }
        visit(root)
        others += "android"
        others += ANDROID_URI

        val named = withId.values.toList()
        val strings = named + others.filterNot { it in named }
        val resIds = withId.keys.toList()
        val sidx = strings.withIndex().associate { it.value to it.index }

        val body = AxmlBuf()
        var line = 1
        body.nsChunk(0x0100, line++, sidx.getValue("android"), sidx.getValue(ANDROID_URI))

        fun writeElem(el: AxmlElem) {
            val sorted = el.attrs.partition { it.resId != null }.let { (w, wo) ->
                w.sortedBy { it.resId } + wo
            }
            body.u16(0x0102).u16(16).u32(16 + 20 + 20 * sorted.size)
            body.u32(line++).u32(-1).u32(-1).u32(sidx.getValue(el.name))
            body.u16(20).u16(20).u16(sorted.size).u16(0).u16(0).u16(0)
            for (a in sorted) {
                body.u32(a.nsUri?.let { sidx.getValue(it) } ?: -1)
                body.u32(sidx.getValue(a.name))
                when (val v = a.value) {
                    is AxmlVal.Str -> {
                        val ix = sidx.getValue(v.v)
                        body.u32(ix).u16(8).u8(0).u8(0x03).u32(ix)
                    }
                    is AxmlVal.IntDec -> body.u32(-1).u16(8).u8(0).u8(0x10).u32(v.v)
                    is AxmlVal.Bool -> body.u32(-1).u16(8).u8(0).u8(0x12).u32(if (v.v) -1 else 0)
                }
            }
            el.children.forEach(::writeElem)
            body.u16(0x0103).u16(16).u32(24)
            body.u32(line++).u32(-1).u32(-1).u32(sidx.getValue(el.name))
        }
        writeElem(root)
        body.nsChunk(0x0101, line, sidx.getValue("android"), sidx.getValue(ANDROID_URI))

        val encStrs = strings.map { s ->
            AxmlBuf().apply {
                u16(s.length)
                s.forEach { u16(it.code) }
                u16(0)
            }.bytes()
        }
        val offsets = IntArray(encStrs.size)
        var cur = 0
        encStrs.forEachIndexed { i, b ->
            offsets[i] = cur
            cur += b.size
        }
        val sstart = 28 + 4 * strings.size
        val aligned = (cur + 3) and 3.inv()
        val pool = AxmlBuf().apply {
            u16(0x0001).u16(28).u32(sstart + aligned)
            u32(strings.size).u32(0).u32(0).u32(sstart).u32(0)
            offsets.forEach { u32(it) }
            encStrs.forEach { raw(it) }
            repeat(aligned - cur) { u8(0) }
        }.bytes()

        val rmap = AxmlBuf().apply {
            u16(0x0180).u16(8).u32(8 + 4 * resIds.size)
            resIds.forEach { u32(it) }
        }.bytes()

        val bodyBytes = body.bytes()
        val total = 8 + pool.size + rmap.size + bodyBytes.size
        return AxmlBuf().apply {
            u16(0x0003).u16(8).u32(total)
            raw(pool)
            raw(rmap)
            raw(bodyBytes)
        }.bytes()
    }

    private class AxmlBuf {
        private val out = ByteArrayOutputStream()
        fun u8(v: Int): AxmlBuf = apply { out.write(v and 0xff) }
        fun u16(v: Int): AxmlBuf = apply {
            out.write(v and 0xff)
            out.write((v ushr 8) and 0xff)
        }
        fun u32(v: Int): AxmlBuf = apply {
            out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array())
        }
        fun raw(b: ByteArray): AxmlBuf = apply { out.write(b) }
        fun nsChunk(type: Int, line: Int, prefix: Int, uri: Int): AxmlBuf =
            u16(type).u16(16).u32(24).u32(line).u32(-1).u32(prefix).u32(uri)
        fun bytes(): ByteArray = out.toByteArray()
    }
}

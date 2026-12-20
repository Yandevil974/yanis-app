package com.yanis.arc.watch

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * v76 — Client Kotlin pour le catalogue communautaire d'archives signées Samsung Galaxy Store
 * (`https://tizen-archive.com`), avec filtrage automatique `Tizen ≤ 4.0.0.7` pour Gear S3 !
 *
 * Pourquoi `Internet 5.0.9` renvoyait `Operation not allowed [-4]` à 21 % sur Gear S3 :
 * - Dans Tizen `pkgcmd`, le code `-4` (`Operation not allowed`) signifie que `api-version` du paquet
 *   (ex. `5.0` pour Galaxy Watch Active2 / Watch 3) dépasse le firmware de la Gear S3 (`4.0.0.7`).
 * - Ce client parcourt désormais la liste complète `versions` de `/api/packages/<id>` ainsi que tous
 *   les navigateurs du catalogue, inspecte `tizen-manifest.xml` (`api-version`) / `config.xml`
 *   (`required_version`) et sélectionne automatiquement une version **compatible Gear S3 (`≤ 4.0.0.7`)**.
 */
object GearArchiveCatalog {

    private const val BASE_URL = "https://tizen-archive.com"
    private const val USER_AGENT = "YANIS-GearS3/1.1"
    private const val MAX_JSON_BYTES = 4 * 1024 * 1024
    private const val MAX_PKG_BYTES = 120 * 1024 * 1024

    private val SAFE_ID = Regex("^[A-Za-z0-9._+-]{1,128}$")
    private val HEX_64 = Regex("^[0-9a-fA-F]{64}$")

    data class CatalogItem(
        val packageId: String,
        val name: String,
        val kind: String, // "watchface" ou "app"
        val latestVersion: String?,
        val verdict: String
    )

    data class DownloadedArtifact(
        val packageId: String,
        val name: String,
        val version: String,
        val fileName: String,
        val bytes: ByteArray,
        val sha256: String,
        val requiredApiVersion: String? = null
    )

    suspend fun search(
        query: String,
        kind: String? = null, // "watchface", "app" ou null
        page: Int = 1
    ): Result<List<CatalogItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val params = buildList {
                val q = query.trim().take(80)
                if (q.isNotEmpty()) add("q" to q)
                if (kind == "watchface" || kind == "app") add("kind" to kind)
                add("installable" to "true")
                add("page" to page.coerceAtLeast(1).toString())
            }
            val json = getJson("/api/catalog", params)
            val arr = json.optJSONArray("items") ?: JSONArray()
            val out = ArrayList<CatalogItem>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("packageId", "").trim()
                if (!isValidId(id)) continue
                val name = obj.optString("name", id).trim().ifBlank { id }
                val k = obj.optString("kind", kind ?: "app").trim()
                val ver = obj.optString("latestVersion", "").trim().takeIf { isValidId(it) }
                val verdict = obj.optString("verdict", "installable").trim()
                out.add(
                    CatalogItem(
                        packageId = id,
                        name = name,
                        kind = k,
                        latestVersion = ver,
                        verdict = verdict
                    )
                )
            }
            out
        }
    }

    /**
     * Trouve et télécharge dans Tizen Archive un navigateur Web signé Samsung Store
     * **compatible avec Tizen 4.0.0.7 (Gear S3)** (`api-version` / `required_version` ≤ 4.0.0.7).
     * Écarte automatiquement les builds Tizen 5.0+ (comme `Internet 5.0.9`) qui provoquent `-4`.
     */
    suspend fun downloadCompatibleStoreBrowser(
        onStep: (String) -> Unit = {}
    ): Result<DownloadedArtifact> = withContext(Dispatchers.IO) {
        runCatching {
            onStep("Recherche d'un navigateur compatible Gear S3 (Tizen ≤ 4.0)…")
            val candidates = LinkedHashMap<String, CatalogItem>()

            // 1. Identifiants directs connus (com.samsung.wbrowser sans tiret confirmé sur Gear S3 !)
            for (id in listOf("com.samsung.wbrowser", "com.samsung.w-browser", "org.tizen.browser")) {
                val pkg = runCatching { getJson("/api/packages/$id") }.getOrNull() ?: continue
                val ver = pkg.optString("latestVersion", "").trim().takeIf { isValidId(it) }
                candidates[id] = CatalogItem(
                    packageId = id,
                    name = pkg.optString("name", "Samsung Internet").ifBlank { "Samsung Internet" },
                    kind = "app",
                    latestVersion = ver,
                    verdict = "installable"
                )
            }

            // 2. Recherche élargie de tous les navigateurs Web disponibles dans le catalogue
            for (kw in listOf("Browser", "Internet", "Web")) {
                val hits = search(query = kw, kind = "app").getOrDefault(emptyList())
                for (item in hits) {
                    val lowName = item.name.lowercase()
                    val lowId = item.packageId.lowercase()
                    val looksLikeBrowser = lowId.contains("wbrowser") ||
                        lowId.contains("w-browser") ||
                        lowId.contains("browser") ||
                        lowName.contains("samsung internet") ||
                        lowName.contains("browser") ||
                        lowName == "internet" ||
                        lowName.contains("web browser")
                    if (looksLikeBrowser && item.packageId !in candidates) {
                        candidates[item.packageId] = item
                    }
                }
            }

            if (candidates.isEmpty()) {
                error("Aucun navigateur montre n'a répondu dans le catalogue Tizen Archive.")
            }

            val skippedHigherTizen = ArrayList<String>()
            var downloadsTried = 0

            for (item in candidates.values) {
                val versions = listInstallableVersionsForGearS3(item.packageId, item.latestVersion)
                for (ver in versions) {
                    if (downloadsTried >= 8) break
                    downloadsTried++
                    val dl = runCatching {
                        downloadSpecificVersion(item.packageId, item.name, ver, onStep)
                    }.getOrNull() ?: continue

                    if (GearBluetoothCompanionApk.isCompatibleWithGearS3(dl.requiredApiVersion)) {
                        val apiLabel = dl.requiredApiVersion ?: "≤ 4.0"
                        onStep("✓ ${dl.name} v${dl.version} vérifié compatible Tizen $apiLabel !")
                        return@runCatching dl
                    } else {
                        skippedHigherTizen.add("${dl.name} v${dl.version} (exige Tizen ${dl.requiredApiVersion})")
                        onStep("Version ${dl.version} ignorée (exige Tizen ${dl.requiredApiVersion} > 4.0), test version suivante…")
                    }
                }
            }

            if (skippedHigherTizen.isNotEmpty()) {
                error(
                    "Les navigateurs trouvés dans Tizen Archive exigent tous Tizen 5.0+ (${skippedHigherTizen.joinToString(", ")}) " +
                        "alors que ta Gear S3 est sous Tizen 4.0.0.7 (c'est la cause de l'erreur -4). " +
                        "Si tu as un fichier .tpk/.wgt de navigateur Tizen ≤ 4.0, utilise le bouton « FICHIER .TPK/.WGT »."
                )
            }
            error("Aucun navigateur compatible Tizen ≤ 4.0 n'a pu être téléchargé depuis Tizen Archive.")
        }
    }

    /**
     * Télécharge un cadran ou une application du catalogue en vérifiant `api-version ≤ 4.0.0.7`.
     * Si `latestVersion` cible Tizen 5.0+, parcourt automatiquement les versions antérieures archivées !
     */
    suspend fun downloadPackage(
        item: CatalogItem,
        onStep: (String) -> Unit = {}
    ): Result<DownloadedArtifact> = withContext(Dispatchers.IO) {
        runCatching {
            val pkgId = item.packageId
            require(isValidId(pkgId)) { "Identifiant de paquet invalide : $pkgId" }

            val versions = listInstallableVersionsForGearS3(pkgId, item.latestVersion, preferLatestFirst = true)
            require(versions.isNotEmpty()) { "Aucune version publiée trouvée pour ${item.name}." }

            var highestRejectedApi: String? = null
            var rejectedVer: String? = null

            for ((idx, ver) in versions.take(5).withIndex()) {
                val dl = downloadSpecificVersion(pkgId, item.name, ver, onStep)
                if (GearBluetoothCompanionApk.isCompatibleWithGearS3(dl.requiredApiVersion)) {
                    return@runCatching dl
                }
                highestRejectedApi = dl.requiredApiVersion
                rejectedVer = dl.version
                if (idx + 1 < versions.size) {
                    onStep("${item.name} v$ver exige Tizen ${dl.requiredApiVersion} (> 4.0) — recherche d'une version antérieure pour Gear S3…")
                }
            }

            error(
                "« ${item.name} » (v${rejectedVer ?: "?"}) exige Tizen ${highestRejectedApi ?: "5.0+"} " +
                    "(Galaxy Watch Active2 / Watch 3) et aucune version Tizen ≤ 4.0 n'est présente dans l'archive pour la Gear S3."
            )
        }
    }

    /**
     * Lit `/api/packages/<pkgId>` pour récupérer toutes les versions `installable`.
     * Pour les navigateurs système Samsung (où `5.0.x` = Tizen 5.0), teste en priorité les versions `≤ 4.x`.
     */
    private fun listInstallableVersionsForGearS3(
        pkgId: String,
        fallbackLatest: String?,
        preferLatestFirst: Boolean = false
    ): List<String> {
        val details = runCatching { getJson("/api/packages/$pkgId") }.getOrNull()
        val rawVersions = LinkedHashSet<String>()
        if (details != null) {
            val arr = details.optJSONArray("versions")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val vObj = arr.optJSONObject(i) ?: continue
                    val vStr = vObj.optString("version", "").trim()
                    val verd = vObj.optString("verdict", "installable").trim()
                    if (isValidId(vStr) && (verd == "installable" || verd.isEmpty())) {
                        rawVersions.add(vStr)
                    }
                }
            }
            details.optString("latestVersion", "").trim().takeIf { isValidId(it) }?.let { rawVersions.add(it) }
        }
        fallbackLatest?.takeIf { isValidId(it) }?.let { rawVersions.add(it) }

        if (preferLatestFirst) return rawVersions.toList()

        // Pour un navigateur système Samsung (ex: com.samsung.wbrowser), les versions 1.x..4.x ciblent Tizen ≤ 4.0
        // tandis que 5.x cible Tizen 5.0/5.5 : on teste d'abord les majeures ≤ 4 !
        val (likelyGearS3, likelyTizen5) = rawVersions.partition { v ->
            val maj = v.substringBefore('.').toIntOrNull()
            maj == null || maj <= 4
        }
        return likelyGearS3 + likelyTizen5
    }

    private fun downloadSpecificVersion(
        pkgId: String,
        displayName: String,
        version: String,
        onStep: (String) -> Unit
    ): DownloadedArtifact {
        onStep("Récupération de $displayName ($version)…")
        val verJson = getJson("/api/packages/$pkgId/versions/$version")
        val builds = verJson.optJSONArray("builds") ?: JSONArray()

        var chosenUrl: String? = null
        var chosenSha = ""
        var chosenSize = -1
        var chosenFileName: String? = null

        outer@ for (i in 0 until builds.length()) {
            val b = builds.optJSONObject(i) ?: continue
            val bVerdict = b.optString("verdict", "")
            val artifacts = b.optJSONArray("artifacts") ?: continue
            for (j in 0 until artifacts.length()) {
                val a = artifacts.optJSONObject(j) ?: continue
                val dl = a.optString("downloadUrl", "").trim()
                val sha = a.optString("sha256", "").trim()
                val sz = a.optInt("size", -1)
                if (!dl.startsWith("/") || dl.startsWith("//")) continue
                if (!HEX_64.matches(sha) || sz <= 0 || sz > MAX_PKG_BYTES) continue
                if (bVerdict == "installable" || chosenUrl == null) {
                    chosenUrl = dl
                    chosenSha = sha.lowercase()
                    chosenSize = sz
                    chosenFileName = a.optString("fileName", "").trim().takeIf { it.isNotBlank() }
                    if (bVerdict == "installable") break@outer
                }
            }
        }

        val dlPath = chosenUrl ?: error("Aucun fichier installable disponible pour $displayName ($version).")
        val kb = (chosenSize / 1024).coerceAtLeast(1)
        onStep("Téléchargement de $displayName v$version ($kb Ko)…")
        val bytes = httpGetBytes(dlPath, accept = null, maxBytes = chosenSize + 1024)
        if (bytes.size != chosenSize) {
            error("Taille téléchargée inattendue (${bytes.size} octets au lieu de $chosenSize).")
        }
        val actualSha = sha256Hex(bytes)
        if (!actualSha.equals(chosenSha, ignoreCase = true)) {
            error("Empreinte SHA-256 invalide sur le paquet téléchargé.")
        }

        val meta = runCatching {
            GearBluetoothCompanionApk.inspectTizenPackageBytes(bytes, displayName)
        }.getOrNull()

        val fallbackExt = meta?.ext
            ?: runCatching { GearSdbClient.inspectExternalTizenPackage("pkg.wgt", bytes).pkgType }.getOrDefault("wgt")

        val safeFile = chosenFileName
            ?.substringAfterLast('/')
            ?.substringAfterLast('\\')
            ?.takeIf { it.endsWith(".tpk", true) || it.endsWith(".wgt", true) }
            ?: "${pkgId.replace(Regex("[^A-Za-z0-9._-]"), "_")}_$version.$fallbackExt"

        return DownloadedArtifact(
            packageId = pkgId,
            name = meta?.displayName?.takeIf { it.isNotBlank() } ?: displayName,
            version = meta?.version?.takeIf { it.isNotBlank() } ?: version,
            fileName = safeFile,
            bytes = bytes,
            sha256 = actualSha,
            requiredApiVersion = meta?.requiredApiVersion
        )
    }

    private fun isValidId(s: String): Boolean =
        SAFE_ID.matches(s) && s.replace(".", "").isNotEmpty()

    private fun getJson(path: String, params: List<Pair<String, String>> = emptyList()): JSONObject {
        val query = if (params.isEmpty()) {
            ""
        } else {
            "?" + params.joinToString("&") { (k, v) ->
                val ek = URLEncoder.encode(k, "UTF-8").replace("+", "%20")
                val ev = URLEncoder.encode(v, "UTF-8").replace("+", "%20")
                "$ek=$ev"
            }
        }
        val raw = httpGetBytes("$path$query", accept = "application/json", maxBytes = MAX_JSON_BYTES)
        return JSONObject(String(raw, Charsets.UTF_8))
    }

    private fun httpGetBytes(pathAndQuery: String, accept: String?, maxBytes: Int): ByteArray {
        require(pathAndQuery.startsWith("/") && !pathAndQuery.startsWith("//")) {
            "Chemin catalogue invalide."
        }
        val conn = (URL("$BASE_URL$pathAndQuery").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = 20_000
            readTimeout = 35_000
            setRequestProperty("User-Agent", USER_AGENT)
            if (accept != null) setRequestProperty("Accept", accept)
        }
        try {
            val code = conn.responseCode
            if (code == 404) error("Paquet introuvable dans Tizen Archive (404).")
            if (code !in 200..299) error("Tizen Archive a répondu HTTP $code.")
            return conn.inputStream.use { input ->
                val bos = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val r = input.read(buf)
                    if (r <= 0) break
                    total += r
                    if (total > maxBytes) error("Réponse trop volumineuse (> ${maxBytes / 1024} Ko).")
                    bos.write(buf, 0, r)
                }
                bos.toByteArray()
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(String.format("%02x", b))
        }
        return sb.toString()
    }
}

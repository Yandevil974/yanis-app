package com.yanis.arc.watch

import android.content.Context
import android.util.Base64
import com.yanis.arc.ai.SecureStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Date

/**
 * Gestionnaire de certificats officiels Samsung Tizen pour la Gear S3 (v64).
 *
 * - Serveur local temporaire `127.0.0.1:4794/signin/callback` pour recevoir le jeton OAuth Samsung
 *   depuis la WebView intégrée ;
 * - Génération pure Kotlin des CSR PKCS#10 RSA-2048 (`SHA512withRSA`) avec l'extension
 *   `SubjectAlternativeName = URI:URN:tizen:packageid=, URI:URN:tizen:deviceid=<DUID>` ;
 * - Appel aux serveurs de certificats Samsung (`svdca.samsungqbe.com/apis/v3/authors`,
 *   `/apis/v1/distributors` pour `device-profile.xml` et `/apis/v3/distributors`) ;
 * - Conservation de la clé Auteur dans `SecureStore` pour permettre les mises à jour
 *   sans désinstaller sur la montre.
 */
object GearSamsungCertManager {

    const val CALLBACK_PORT = 4794
    private const val CALLBACK_URI = "http://localhost:4794/signin/callback"
    private const val CLIENT_ID = "v285zxnl3h"
    private const val STATE_TOKEN = "accountcheckdogeneratedstatetext"

    private const val AUTHOR_URL = "https://svdca.samsungqbe.com/apis/v3/authors"
    private const val DIST_V1_URL = "https://svdca.samsungqbe.com/apis/v1/distributors"
    private const val DIST_V3_URL = "https://svdca.samsungqbe.com/apis/v3/distributors"

    private const val SECURE_AUTHOR_PRIV = "gear_tizen_author_priv_b64"
    private const val SECURE_AUTHOR_PUB = "gear_tizen_author_pub_b64"
    private const val SECURE_DIST_PRIV = "gear_tizen_dist_priv_b64"

    data class SamsungAuthToken(
        val accessToken: String,
        val userId: String,
        val email: String
    )

    data class GearSigningProfile(
        val duid: String,
        val authorKey: PrivateKey,
        val authorLeaf: X509Certificate,
        val authorCa: X509Certificate,
        val distKey: PrivateKey,
        val distLeaf: X509Certificate,
        val distCa: X509Certificate,
        val deviceProfileXml: String
    ) {
        val authorChainVerified: Boolean
            get() = GearSamsungCa.isIssuedBy(authorLeaf, authorCa)
        val distChainVerified: Boolean
            get() = GearSamsungCa.isIssuedBy(distLeaf, distCa)
        val distCaGearCompatible: Boolean
            get() = GearSamsungCa.isGearCompatibleDistCa(distCa)

        fun describeChain(): String {
            val aCaCn = shortCn(authorCa.subjectX500Principal.name)
            val aRootCn = shortCn(authorCa.issuerX500Principal.name)
            val dCaCn = shortCn(distCa.subjectX500Principal.name)
            val dRootCn = shortCn(distCa.issuerX500Principal.name)
            return "Auteur: $aCaCn → $aRootCn (vérifié=$authorChainVerified) | " +
                "Distributeur: $dCaCn → $dRootCn (vérifié=$distChainVerified, montreMobile=$distCaGearCompatible)"
        }

        private fun shortCn(dn: String): String =
            Regex("CN=([^,]+)").find(dn)?.groupValues?.getOrNull(1)?.trim() ?: dn.take(48)
    }

    fun buildSignInUrl(useAltGate: Boolean = false, port: Int = CALLBACK_PORT): String {
        val cbUri = "http://localhost:$port/signin/callback"
        val enc = URLEncoder.encode(cbUri, "UTF-8")
        return if (!useAltGate) {
            // Portail officiel Samsung Tizen Certificate Manager (samsung-auth.js) :
            // accessToken=Y renvoie directement access_token + userId + inputEmailID
            "https://account.samsung.com/mobile/account/check.do?serviceID=$CLIENT_ID" +
                "&actionID=StartOAuth2&accessToken=Y&redirect_uri=$enc"
        } else {
            "https://account.samsung.com/accounts/be1dce529476c1a6d407c4c7578c31bd/signInGate" +
                "?locale=fr_FR&clientId=$CLIENT_ID&redirect_uri=$enc&state=$STATE_TOKEN&tokenType=TOKEN"
        }
    }

    fun isGoogleSignInUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return runCatching {
            val host = URL(url).host.lowercase()
            host == "accounts.google.com" || host.endsWith(".google.com") && url.contains("signin")
        }.getOrDefault(false)
    }

    // ------------------------------------------------------------------
    // Serveur de rappel local 127.0.0.1:4794..4813 (pendant la connexion Samsung)
    // ------------------------------------------------------------------

    class LoopbackAuthServer(
        private val onToken: (SamsungAuthToken) -> Unit,
        private val onError: (String) -> Unit
    ) {
        @Volatile
        private var socket: ServerSocket? = null

        @Volatile
        var boundPort: Int = CALLBACK_PORT
            private set

        fun start(): Boolean {
            stop()
            var lastErr: Exception? = null
            for (p in CALLBACK_PORT until (CALLBACK_PORT + 20)) {
                try {
                    val ss = ServerSocket()
                    ss.reuseAddress = true
                    ss.bind(InetSocketAddress("127.0.0.1", p), 8)
                    socket = ss
                    boundPort = p
                    Thread {
                        while (!ss.isClosed) {
                            val client = try {
                                ss.accept()
                            } catch (_: Exception) {
                                break
                            }
                            handleCallback(client)
                        }
                    }.apply { isDaemon = true }.start()
                    return true
                } catch (e: Exception) {
                    lastErr = e
                }
            }
            onError("Ports locaux 4794-4813 occupés : ${lastErr?.message}")
            return false
        }

        fun stop() {
            runCatching { socket?.close() }
            socket = null
        }

        private fun handleCallback(client: java.net.Socket) {
            client.use { s ->
                runCatching {
                    s.soTimeout = 10_000
                    val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
                    val reqLine = reader.readLine() ?: return
                    val reqParts = reqLine.split(" ")
                    val rawTarget = reqParts.getOrNull(1).orEmpty()

                    var contentLen = 0
                    while (true) {
                        val ln = reader.readLine() ?: break
                        if (ln.isEmpty()) break
                        val idx = ln.indexOf(':')
                        if (idx > 0 && ln.substring(0, idx).trim().equals("content-length", ignoreCase = true)) {
                            contentLen = ln.substring(idx + 1).trim().toIntOrNull() ?: 0
                        }
                    }

                    val body = if (contentLen > 0) {
                        val buf = CharArray(contentLen.coerceAtMost(32_768))
                        var off = 0
                        while (off < buf.size) {
                            val n = reader.read(buf, off, buf.size - off)
                            if (n <= 0) break
                            off += n
                        }
                        String(buf, 0, off)
                    } else {
                        rawTarget.substringAfter('?', "")
                    }

                    val returnIntent = "intent://#Intent;package=com.yanis.arc;action=android.intent.action.MAIN;" +
                        "category=android.intent.category.LAUNCHER;launchFlags=0x20020000;end"
                    val html = "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'/></head>" +
                        "<body style='background:#050b14;color:#35d6ff;font-family:sans-serif;padding:28px;text-align:center;'>" +
                        "<h2>Connexion Samsung recue par YANIS</h2>" +
                        "<p style='color:#d8f6ff;'>Generation automatique du certificat montre en cours...</p>" +
                        "<p style='margin-top:24px;'><a href='$returnIntent' " +
                        "style='display:inline-block;padding:12px 22px;border:2px solid #f5b841;border-radius:10px;" +
                        "color:#f5b841;text-decoration:none;font-weight:bold;'>REVENIR DANS YANIS</a></p>" +
                        "<script>setTimeout(function(){window.location.href='$returnIntent';},400);</script>" +
                        "</body></html>"
                    val htmlBytes = html.toByteArray(Charsets.UTF_8)
                    val resp = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n" +
                        "Content-Length: ${htmlBytes.size}\r\nConnection: close\r\n\r\n"
                    s.getOutputStream().write(resp.toByteArray(Charsets.UTF_8))
                    s.getOutputStream().write(htmlBytes)
                    s.getOutputStream().flush()

                    val parsed = parseAuthPayload(body)
                    if (parsed != null) {
                        stop()
                        onToken(parsed)
                    }
                }
            }
        }

        private fun parseAuthPayload(rawForm: String): SamsungAuthToken? {
            val trimmed = rawForm.trim()
            if (trimmed.isEmpty()) return null
            if (trimmed.startsWith("{")) {
                return parseTokenJson(trimmed)
            }
            val fields = HashMap<String, String>()
            for (pair in trimmed.split("&")) {
                val eq = pair.indexOf('=')
                if (eq > 0) {
                    val k = runCatching { URLDecoder.decode(pair.substring(0, eq), "UTF-8") }.getOrDefault("")
                    val v = runCatching { URLDecoder.decode(pair.substring(eq + 1), "UTF-8") }.getOrDefault("")
                    if (k.isNotEmpty()) fields[k] = v
                }
            }
            val codeRaw = fields["code"].orEmpty().trim()
            val codeCandidate = if (codeRaw.startsWith("%7B", ignoreCase = true)) {
                runCatching { URLDecoder.decode(codeRaw, "UTF-8") }.getOrDefault(codeRaw)
            } else codeRaw
            if (codeCandidate.startsWith("{")) {
                parseTokenJson(codeCandidate)?.let { return it }
            }
            val directToken = fields["access_token"].orEmpty().trim()
            val directUid = fields["userId"].orEmpty().trim()
            if (directToken.isNotEmpty() && directUid.isNotEmpty()) {
                return SamsungAuthToken(directToken, directUid, fields["inputEmailID"].orEmpty().trim())
            }
            return null
        }

        private fun parseTokenJson(jsonStr: String): SamsungAuthToken? = runCatching {
            val j = JSONObject(jsonStr)
            val token = j.optString("access_token", "").trim()
            val uid = j.optString("userId", "").trim()
            val mail = j.optString("inputEmailID", "").trim()
            if (token.isNotEmpty() && uid.isNotEmpty()) SamsungAuthToken(token, uid, mail) else null
        }.getOrNull()
    }

    // ------------------------------------------------------------------
    // Stockage et relecture du profil de signature montre
    // ------------------------------------------------------------------

    private fun certDir(ctx: Context): File =
        File(ctx.applicationContext.filesDir, "gear_certs").apply { mkdirs() }

    fun hasValidProfileForDuid(ctx: Context, duid: String): Boolean =
        duid.isNotBlank() && loadSavedProfile(ctx, duid) != null

    fun savedCertSummary(ctx: Context): String? {
        val dir = certDir(ctx)
        val savedDuid = File(dir, "duid.txt").takeIf { it.exists() }?.readText()?.trim().orEmpty()
        if (savedDuid.isEmpty()) return null
        val prof = loadSavedProfile(ctx, savedDuid) ?: return null
        val expStr = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.FRANCE).format(prof.distLeaf.notAfter)
        return if (!prof.distCaGearCompatible) {
            "Certificat présent ($savedDuid, exp. $expStr) mais émis en mode TV (VD) : regénère-le avec le bouton 2 pour ta Gear S3."
        } else {
            "Certificat Samsung prêt pour DUID $savedDuid (valide jusqu'au $expStr) · ${prof.describeChain()}"
        }
    }

    private fun extractMatchingLeaves(text: String, priv: PrivateKey): List<X509Certificate> {
        if (text.isBlank()) return emptyList()
        val parsed = GearSamsungCa.parseX509FromPemOrXml(text)
        val matched = parsed.filter { GearSamsungCa.matchesPrivateKey(it, priv) }
        return matched.ifEmpty { parsed }
    }

    private fun selectBestDistLeafAndCa(
        candidates: List<X509Certificate>
    ): Pair<X509Certificate, X509Certificate>? {
        if (candidates.isEmpty()) return null
        val pairs = candidates.map { leaf -> leaf to GearSamsungCa.resolveDistCaForLeaf(leaf) }
        // Priorité absolue : certificat signé par une CA Montre/Mobile (!OU=VD) vérifiée
        pairs.firstOrNull { (leaf, ca) ->
            GearSamsungCa.isIssuedBy(leaf, ca) && GearSamsungCa.isGearCompatibleDistCa(ca)
        }?.let { return it }
        // Sinon tout certificat dont la signature CA est vérifiée mathématiquement
        pairs.firstOrNull { (leaf, ca) ->
            GearSamsungCa.isIssuedBy(leaf, ca)
        }?.let { return it }
        return pairs.first()
    }

    fun loadSavedProfile(ctx: Context, expectedDuid: String): GearSigningProfile? {
        return runCatching {
            val dir = certDir(ctx)
            val savedDuid = File(dir, "duid.txt").takeIf { it.exists() }?.readText()?.trim().orEmpty()
            if (savedDuid.isEmpty() || (expectedDuid.isNotBlank() && savedDuid != expectedDuid.trim())) {
                return null
            }

            val authorPrivB64 = SecureStore.load(ctx, SECURE_AUTHOR_PRIV) ?: return null
            val distPrivB64 = SecureStore.load(ctx, SECURE_DIST_PRIV) ?: return null
            val kf = KeyFactory.getInstance("RSA")
            val authorKey = kf.generatePrivate(PKCS8EncodedKeySpec(Base64.decode(authorPrivB64, Base64.DEFAULT)))
            val distKey = kf.generatePrivate(PKCS8EncodedKeySpec(Base64.decode(distPrivB64, Base64.DEFAULT)))

            val authorPem = File(dir, "author.crt").takeIf { it.exists() }?.readText().orEmpty()
            val authorLeaf = extractMatchingLeaves(authorPem, authorKey).firstOrNull() ?: return null

            val distV1Text = File(dir, "distributor_v1.crt").takeIf { it.exists() }?.readText().orEmpty()
            val devProfile = File(dir, "device-profile.xml").takeIf { it.exists() }?.readText().orEmpty()
            val distPem = File(dir, "distributor.crt").takeIf { it.exists() }?.readText().orEmpty()

            val allDistCandidates = buildList {
                addAll(extractMatchingLeaves(distV1Text, distKey))
                addAll(extractMatchingLeaves(devProfile, distKey))
                addAll(extractMatchingLeaves(distPem, distKey))
            }
            val (distLeaf, distCa) = selectBestDistLeafAndCa(allDistCandidates) ?: return null

            // Vérifier la date d'expiration
            val now = Date()
            if (now.after(authorLeaf.notAfter) || now.after(distLeaf.notAfter)) return null

            val authorCa = GearSamsungCa.resolveAuthorCaForLeaf(authorLeaf)

            GearSigningProfile(
                duid = savedDuid,
                authorKey = authorKey,
                authorLeaf = authorLeaf,
                authorCa = authorCa,
                distKey = distKey,
                distLeaf = distLeaf,
                distCa = distCa,
                deviceProfileXml = devProfile
            )
        }.getOrNull()
    }

    // ------------------------------------------------------------------
    // Demande réelle des certificats auprès de Samsung (svdca.samsungqbe.com)
    // ------------------------------------------------------------------

    suspend fun requestCertificates(
        ctx: Context,
        auth: SamsungAuthToken,
        rawDuid: String,
        onStep: (String) -> Unit = {}
    ): Result<GearSigningProfile> = withContext(Dispatchers.IO) {
        runCatching {
            val duid = rawDuid.trim()
            require(duid.length >= 8) { "DUID montre invalide ou vide : « $duid »." }

            onStep("Préparation des clés RSA-2048 sur le téléphone…")
            val authorKp = loadOrCreateAuthorKeyPair(ctx)
            val distKp = KeyPairGenerator.getInstance("RSA").apply {
                initialize(2048, SecureRandom())
            }.generateKeyPair()

            val cnAuthor = auth.email.substringBefore('@').ifBlank { "YANIS" }
            val authorCsrPem = buildAuthorCsrPem(authorKp, cnAuthor)
            val distCsrPem = buildDistributorCsrPem(distKp, duid, auth.email)

            onStep("Demande du certificat Auteur auprès de Samsung…")
            val authorResp = postSamsungCsr(
                endpoint = AUTHOR_URL,
                accessToken = auth.accessToken,
                userId = auth.userId,
                csrFileName = "author.csr",
                csrPem = authorCsrPem,
                extraFields = emptyMap()
            )
            val authorLeaf = extractMatchingLeaves(authorResp, authorKp.private).firstOrNull()
                ?: error("Réponse certificat Auteur Samsung illisible : ${authorResp.take(180)}")
            val authorCa = GearSamsungCa.resolveAuthorCaForLeaf(authorLeaf)

            val extraDist = linkedMapOf<String, String>(
                "privilege_level" to "Public",
                "developer_type" to "Individual"
            ).apply {
                if (!duid.contains("#")) {
                    put("platform", "Gear2")
                }
            }

            onStep("Demande du certificat Distributeur Montre (API v1)…")
            val v1Resp = runCatching {
                postSamsungCsr(
                    endpoint = DIST_V1_URL,
                    accessToken = auth.accessToken,
                    userId = auth.userId,
                    csrFileName = "distributor.csr",
                    csrPem = distCsrPem,
                    extraFields = extraDist
                )
            }.getOrDefault("")

            onStep("Demande du certificat Distributeur Montre (API v3)…")
            val v3Resp = runCatching {
                postSamsungCsr(
                    endpoint = DIST_V3_URL,
                    accessToken = auth.accessToken,
                    userId = auth.userId,
                    csrFileName = "distributor.csr",
                    csrPem = distCsrPem,
                    extraFields = extraDist
                )
            }.getOrElse { err ->
                if (v1Resp.isNotBlank()) "" else throw err
            }

            val distCandidates = buildList {
                addAll(extractMatchingLeaves(v1Resp, distKp.private))
                addAll(extractMatchingLeaves(v3Resp, distKp.private))
            }
            val (distLeaf, distCa) = selectBestDistLeafAndCa(distCandidates)
                ?: error("Réponse certificat Distributeur Samsung illisible : ${(v1Resp.ifBlank { v3Resp }).take(180)}")

            val deviceProfileXml = when {
                v1Resp.contains("<") && v1Resp.contains("Certificate", ignoreCase = true) -> v1Resp
                v3Resp.contains("<") && v3Resp.contains("Certificate", ignoreCase = true) -> v3Resp
                else -> ""
            }

            // Sauvegarde chiffrée + fichiers PEM locaux
            SecureStore.save(
                ctx,
                SECURE_DIST_PRIV,
                Base64.encodeToString(distKp.private.encoded, Base64.NO_WRAP)
            )
            val dir = certDir(ctx)
            File(dir, "duid.txt").writeText(duid)
            File(dir, "author.crt").writeText(toPem("CERTIFICATE", authorLeaf.encoded))
            File(dir, "distributor.crt").writeText(toPem("CERTIFICATE", distLeaf.encoded))
            if (v1Resp.isNotBlank()) {
                File(dir, "distributor_v1.crt").writeText(v1Resp)
            } else {
                File(dir, "distributor_v1.crt").delete()
            }
            if (deviceProfileXml.isNotBlank()) {
                File(dir, "device-profile.xml").writeText(deviceProfileXml)
            } else {
                File(dir, "device-profile.xml").delete()
            }
            GearWatchPrefs.setWatchDuid(ctx, duid)

            GearSigningProfile(
                duid = duid,
                authorKey = authorKp.private,
                authorLeaf = authorLeaf,
                authorCa = authorCa,
                distKey = distKp.private,
                distLeaf = distLeaf,
                distCa = distCa,
                deviceProfileXml = deviceProfileXml
            )
        }
    }

    private fun loadOrCreateAuthorKeyPair(ctx: Context): KeyPair {
        val privB64 = SecureStore.load(ctx, SECURE_AUTHOR_PRIV)
        val pubB64 = SecureStore.load(ctx, SECURE_AUTHOR_PUB)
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
        SecureStore.save(ctx, SECURE_AUTHOR_PRIV, Base64.encodeToString(kp.private.encoded, Base64.NO_WRAP))
        SecureStore.save(ctx, SECURE_AUTHOR_PUB, Base64.encodeToString(kp.public.encoded, Base64.NO_WRAP))
        return kp
    }

    private fun postSamsungCsr(
        endpoint: String,
        accessToken: String,
        userId: String,
        csrFileName: String,
        csrPem: String,
        extraFields: Map<String, String>
    ): String {
        val boundary = "*****"
        val crlf = "\r\n"
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 35_000
            readTimeout = 35_000
            setRequestProperty("content-type", "multipart/form-data; boundary=\"$boundary\"")
        }

        val body = ByteArrayOutputStream()
        fun addField(name: String, value: String) {
            val part = "--$boundary$crlf" +
                "Content-Type: text/plain; charset=utf-8$crlf" +
                "Content-Disposition: form-data; name=$name$crlf$crlf" +
                "$value$crlf"
            body.write(part.toByteArray(Charsets.UTF_8))
        }

        addField("access_token", accessToken)
        addField("user_id", userId)
        for ((k, v) in extraFields) {
            addField(k, v)
        }

        val fileHeader = "--$boundary$crlf" +
            "Content-Disposition: form-data; name=csr; filename=$csrFileName; filename*=utf-8''$csrFileName$crlf$crlf"
        body.write(fileHeader.toByteArray(Charsets.UTF_8))
        body.write(csrPem.toByteArray(Charsets.UTF_8))
        body.write("$crlf--$boundary--$crlf".toByteArray(Charsets.UTF_8))

        conn.outputStream.use { it.write(body.toByteArray()) }

        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        conn.disconnect()

        if (code !in 200..299) {
            val detail = runCatching {
                val err = JSONObject(text).optJSONObject("error")
                val c = err?.optInt("code")
                val desc = err?.optString("description").orEmpty()
                if (code == 401 && c == 303) {
                    "Ton compte Samsung n'a pas d'adresse e-mail enregistrée sur account.samsung.com."
                } else if (desc.isNotBlank()) {
                    desc
                } else text.take(200)
            }.getOrDefault(text.take(200))
            error("Serveur Samsung ($code) : $detail")
        }
        return text
    }

    // ------------------------------------------------------------------
    // Constructeur ASN.1 DER PKCS#10 CSR (zéro dépendance externe)
    // ------------------------------------------------------------------

    private fun buildAuthorCsrPem(kp: KeyPair, commonName: String): String {
        val subject = derSeq(rdnUtf8("2.5.4.3", commonName.ifBlank { "YANIS" }))
        val attrs = derTlv(0xA0, ByteArray(0))
        return signCsr(kp.private, kp.public, subject, attrs)
    }

    private fun buildDistributorCsrPem(kp: KeyPair, duid: String, email: String): String {
        val rdns = ArrayList<ByteArray>()
        rdns.add(rdnUtf8("2.5.4.3", "TizenSDK"))
        if (email.isNotBlank()) {
            rdns.add(rdnIa5("1.2.840.113549.1.9.1", email))
        }
        val subject = derSeq(*rdns.toTypedArray())

        // SubjectAltName = URI:URN:tizen:packageid=, URI:URN:tizen:deviceid=<DUID>
        val gnPkg = derTlv(0x86, "URN:tizen:packageid=".toByteArray(Charsets.US_ASCII))
        val gnDev = derTlv(0x86, "URN:tizen:deviceid=$duid".toByteArray(Charsets.US_ASCII))
        val sanValue = derSeq(gnPkg, gnDev)
        val sanExt = derSeq(derOid("2.5.29.17"), derOctets(sanValue))
        val extReqAttr = derSeq(derOid("1.2.840.113549.1.9.14"), derSet(derSeq(sanExt)))
        val attrs = derTlv(0xA0, extReqAttr)

        return signCsr(kp.private, kp.public, subject, attrs)
    }

    private fun signCsr(priv: PrivateKey, pub: PublicKey, subjectDer: ByteArray, attrsDer: ByteArray): String {
        // pub.encoded est déjà SubjectPublicKeyInfo en DER X.509
        val cri = derSeq(byteArrayOf(0x02, 0x01, 0x00), subjectDer, pub.encoded, attrsDer)
        val sig = Signature.getInstance("SHA512withRSA").apply {
            initSign(priv)
            update(cri)
        }.sign()
        // sha512WithRSAEncryption = 1.2.840.113549.1.1.13
        val sigAlg = derSeq(derOid("1.2.840.113549.1.1.13"), byteArrayOf(0x05, 0x00))
        val csrDer = derSeq(cri, sigAlg, derBitString(sig))
        return toPem("CERTIFICATE REQUEST", csrDer)
    }

    private fun toPem(label: String, der: ByteArray): String {
        val b64 = Base64.encodeToString(der, Base64.NO_WRAP)
        val wrapped = b64.chunked(64).joinToString("\n")
        return "-----BEGIN $label-----\n$wrapped\n-----END $label-----\n"
    }

    private fun derLen(len: Int): ByteArray {
        if (len < 0x80) return byteArrayOf(len.toByte())
        val bytes = ArrayList<Byte>()
        var n = len
        while (n > 0) {
            bytes.add(0, (n and 0xFF).toByte())
            n = n ushr 8
        }
        val out = ByteArray(1 + bytes.size)
        out[0] = (0x80 or bytes.size).toByte()
        for (i in bytes.indices) out[i + 1] = bytes[i]
        return out
    }

    private fun derTlv(tag: Int, body: ByteArray): ByteArray {
        val lenBytes = derLen(body.size)
        val out = ByteArray(1 + lenBytes.size + body.size)
        out[0] = tag.toByte()
        System.arraycopy(lenBytes, 0, out, 1, lenBytes.size)
        System.arraycopy(body, 0, out, 1 + lenBytes.size, body.size)
        return out
    }

    private fun concat(vararg arrays: ByteArray): ByteArray {
        val total = arrays.sumOf { it.size }
        val out = ByteArray(total)
        var pos = 0
        for (a in arrays) {
            System.arraycopy(a, 0, out, pos, a.size)
            pos += a.size
        }
        return out
    }

    private fun derSeq(vararg items: ByteArray): ByteArray = derTlv(0x30, concat(*items))
    private fun derSet(vararg items: ByteArray): ByteArray = derTlv(0x31, concat(*items))
    private fun derUtf8(s: String): ByteArray = derTlv(0x0C, s.toByteArray(Charsets.UTF_8))
    private fun derIa5(s: String): ByteArray = derTlv(0x16, s.toByteArray(Charsets.US_ASCII))
    private fun derOctets(b: ByteArray): ByteArray = derTlv(0x04, b)
    private fun derBitString(b: ByteArray): ByteArray = derTlv(0x03, concat(byteArrayOf(0x00), b))

    private fun derOid(dot: String): ByteArray {
        val parts = dot.split(".").map { it.toInt() }
        val buf = ByteArrayOutputStream()
        buf.write(parts[0] * 40 + parts[1])
        for (i in 2 until parts.size) {
            var v = parts[i]
            if (v == 0) {
                buf.write(0)
            } else {
                val chunks = ArrayList<Int>()
                while (v > 0) {
                    chunks.add(0, v and 0x7F)
                    v = v ushr 7
                }
                for (j in chunks.indices) {
                    val b = if (j < chunks.size - 1) (chunks[j] or 0x80) else chunks[j]
                    buf.write(b)
                }
            }
        }
        return derTlv(0x06, buf.toByteArray())
    }

    private fun rdnUtf8(oid: String, value: String): ByteArray =
        derSet(derSeq(derOid(oid), derUtf8(value)))

    private fun rdnIa5(oid: String, value: String): ByteArray =
        derSet(derSeq(derOid(oid), derIa5(value)))
}

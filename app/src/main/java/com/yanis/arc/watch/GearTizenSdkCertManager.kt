package com.yanis.arc.watch

import android.content.Context
import android.util.Base64
import com.yanis.arc.ai.SecureStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.zip.ZipInputStream
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Sous-étape Montre 2 (v68) — Générateur local de certificats officiels Tizen SDK (`sdk-public`)
 * pour montres Tizen 4.0 (Samsung Gear S3) sans compte Samsung ni PC.
 *
 * Pourquoi ce module est indispensable en 2026 :
 * - Samsung a fermé fin 2025 l'autorité mobile `dev.tizen.samsung.com` (`OU=Mobile`).
 * - Le serveur `svdca.samsungqbe.com` restant n'émet plus que des certificats Smart TV (`OU=VD`,
 *   racine `VD DEVELOPER Public Root Class` créée en juin 2025), absents du firmware Tizen 4.0.0.7
 *   de la Gear S3 (`pkgcmd [-12] Invalid certificate chain with certificate in signature.:<-3>`).
 * - Les paquets Tizen Studio officiels (`certificate-generator_0.1.4`) fournissent la chaîne SDK
 *   standard `Tizen Developers CA → Tizen Developers Root` (2012–2027) ainsi que les deux signataires
 *   distributeurs publics `tizen-distributor-signer-new.p12` (2022–2032) et
 *   `tizen-distributor-signer.p12` (2012–2022, racine préinstallée sur les firmwares Tizen <= 6.5).
 */
object GearTizenSdkCertManager {

    private const val SDK_ZIP_UBUNTU =
        "https://download.tizen.org/sdk/tizenstudio/official/binary/certificate-generator_0.1.4_ubuntu-64.zip"
    private const val SDK_ZIP_WINDOWS =
        "https://download.tizen.org/sdk/tizenstudio/official/binary/certificate-generator_0.1.4_windows-64.zip"
    private const val FALLBACK_RAW_BASE =
        "https://raw.githubusercontent.com/sutaking/tizen-tv-dev-cli/master/resource/certificate-generator/certificates"

    // Passphrases publiques documentées dans le SDK officiel Apache-2.0 (`Samsung/webIDE-common-tizentv`)
    private const val DEV_CA_PASSPHRASE = "tizencertificatefordevelopercaroqkfwk"
    private const val DIST_SIGNER_PASSPHRASE = "tizenpkcs12passfordsigner"

    private const val SECURE_SDK_AUTHOR_PRIV = "gear_tizen_sdk_author_priv_b64"
    private const val SECURE_SDK_AUTHOR_PUB = "gear_tizen_sdk_author_pub_b64"

    private const val FILE_DEV_CA_CER = "tizen-developer-ca.cer"
    private const val FILE_DEV_CA_KEY = "tizen-developer-ca-privatekey.pem"
    private const val FILE_DIST_NEW_P12 = "tizen-distributor-signer-new.p12"
    private const val FILE_DIST_LEGACY_P12 = "tizen-distributor-signer.p12"
    private const val FILE_YANIS_AUTHOR_DER = "yanis-sdk-author.der"

    data class SdkCandidate(
        val id: String,
        val label: String,
        val isLegacy2022: Boolean,
        val profile: GearSamsungCertManager.GearSigningProfile
    )

    private fun sdkDir(ctx: Context): File =
        File(ctx.filesDir, "gear_tizen_sdk").apply { mkdirs() }

    fun hasCachedSdkProfiles(ctx: Context): Boolean {
        val dir = sdkDir(ctx)
        return File(dir, FILE_DEV_CA_CER).isFile &&
            File(dir, FILE_DEV_CA_KEY).isFile &&
            (File(dir, FILE_DIST_NEW_P12).isFile || File(dir, FILE_DIST_LEGACY_P12).isFile)
    }

    fun cachedSummary(ctx: Context): String? {
        if (!hasCachedSdkProfiles(ctx)) return null
        val dir = sdkDir(ctx)
        val hasNew = File(dir, FILE_DIST_NEW_P12).isFile
        val hasLegacy = File(dir, FILE_DIST_LEGACY_P12).isFile
        val variants = buildList {
            if (hasNew) add("SDK 2022–2032")
            if (hasLegacy) add("SDK 2012–2022 Tizen 4.0")
        }.joinToString(" + ")
        return "Profil Tizen SDK prêt sur le Z Fold 5 ($variants, Auteur YANIS → Tizen Developers Root)"
    }

    suspend fun ensureSdkProfiles(
        ctx: Context,
        duid: String,
        onStep: (String) -> Unit = {}
    ): Result<List<SdkCandidate>> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = sdkDir(ctx)
            if (!File(dir, FILE_DEV_CA_CER).isFile ||
                !File(dir, FILE_DEV_CA_KEY).isFile ||
                (!File(dir, FILE_DIST_NEW_P12).isFile && !File(dir, FILE_DIST_LEGACY_P12).isFile)
            ) {
                onStep("Téléchargement unique des certificats officiels Tizen SDK (~180 Ko)…")
                downloadSdkCerts(dir)
            }

            onStep("Préparation du certificat Auteur local YANIS (Tizen Developers CA)…")
            val devCaText = File(dir, FILE_DEV_CA_CER).readText(Charsets.UTF_8)
            val devCaCert = GearSamsungCa.parseX509FromPemOrXml(devCaText).firstOrNull()
                ?: error("Certificat Tizen Developers CA illisible.")
            val devCaKey = decryptOpenSslPemRsaKey(
                File(dir, FILE_DEV_CA_KEY).readText(Charsets.UTF_8),
                DEV_CA_PASSPHRASE
            )

            val (authorKey, authorLeaf) = loadOrMintAuthorIdentity(ctx, dir, devCaCert, devCaKey)
            check(GearSamsungCa.isIssuedBy(authorLeaf, devCaCert)) {
                "La signature locale du certificat Auteur Tizen SDK est invalide."
            }

            val out = ArrayList<SdkCandidate>(2)
            val newP12 = File(dir, FILE_DIST_NEW_P12)
            if (newP12.isFile && newP12.length() > 256) {
                runCatching {
                    val (dKey, dLeaf, dCa) = loadDistributorPkcs12(newP12.readBytes(), DIST_SIGNER_PASSPHRASE)
                    out.add(
                        SdkCandidate(
                            id = "sdk-new",
                            label = "Tizen SDK Public Signer (2022–2032)",
                            isLegacy2022 = false,
                            profile = GearSamsungCertManager.GearSigningProfile(
                                duid = duid,
                                authorKey = authorKey,
                                authorLeaf = authorLeaf,
                                authorCa = devCaCert,
                                distKey = dKey,
                                distLeaf = dLeaf,
                                distCa = dCa,
                                deviceProfileXml = ""
                            )
                        )
                    )
                }
            }

            val legacyP12 = File(dir, FILE_DIST_LEGACY_P12)
            if (legacyP12.isFile && legacyP12.length() > 256) {
                val (dKey, dLeaf, dCa) = loadDistributorPkcs12(legacyP12.readBytes(), DIST_SIGNER_PASSPHRASE)
                out.add(
                    SdkCandidate(
                        id = "sdk-legacy",
                        label = "Tizen SDK Public Distributor (racine 2012 Tizen 4.0)",
                        isLegacy2022 = true,
                        profile = GearSamsungCertManager.GearSigningProfile(
                            duid = duid,
                            authorKey = authorKey,
                            authorLeaf = authorLeaf,
                            authorCa = devCaCert,
                            distKey = dKey,
                            distLeaf = dLeaf,
                            distCa = dCa,
                            deviceProfileXml = ""
                        )
                    )
                )
            }

            require(out.isNotEmpty()) {
                "Aucun profil distributeur Tizen SDK n'a pu être chargé."
            }
            out
        }
    }

    // ------------------------------------------------------------------
    // Téléchargement unique du paquet officiel Tizen Studio
    // ------------------------------------------------------------------

    private fun downloadSdkCerts(dir: File) {
        for (zipUrl in listOf(SDK_ZIP_UBUNTU, SDK_ZIP_WINDOWS)) {
            val ok = runCatching {
                val zipBytes = httpGetBytes(zipUrl)
                extractCertsFromZip(zipBytes, dir)
                File(dir, FILE_DEV_CA_CER).isFile &&
                    File(dir, FILE_DEV_CA_KEY).isFile &&
                    (File(dir, FILE_DIST_NEW_P12).isFile || File(dir, FILE_DIST_LEGACY_P12).isFile)
            }.getOrDefault(false)
            if (ok) return
        }

        // Miroir de secours si download.tizen.org est indisponible sur l'opérateur mobile
        val caBytes = httpGetBytes("$FALLBACK_RAW_BASE/developer/$FILE_DEV_CA_CER")
        val keyBytes = httpGetBytes("$FALLBACK_RAW_BASE/developer/$FILE_DEV_CA_KEY")
        val p12Bytes = httpGetBytes("$FALLBACK_RAW_BASE/distributor/$FILE_DIST_LEGACY_P12")
        File(dir, FILE_DEV_CA_CER).writeBytes(caBytes)
        File(dir, FILE_DEV_CA_KEY).writeBytes(keyBytes)
        File(dir, FILE_DIST_LEGACY_P12).writeBytes(p12Bytes)
    }

    private fun extractCertsFromZip(zipBytes: ByteArray, dir: File) {
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                if (!entry.isDirectory) {
                    val path = entry.name.replace('\\', '/')
                    val targetName = when {
                        path.endsWith("/developer/$FILE_DEV_CA_CER") -> FILE_DEV_CA_CER
                        path.endsWith("/developer/$FILE_DEV_CA_KEY") -> FILE_DEV_CA_KEY
                        path.endsWith("/distributor/sdk-public/$FILE_DIST_NEW_P12") -> FILE_DIST_NEW_P12
                        path.endsWith("/distributor/sdk-public/$FILE_DIST_LEGACY_P12") -> FILE_DIST_LEGACY_P12
                        else -> null
                    }
                    if (targetName != null) {
                        val bos = ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        while (true) {
                            val r = zis.read(buf)
                            if (r <= 0) break
                            bos.write(buf, 0, r)
                        }
                        File(dir, targetName).writeBytes(bos.toByteArray())
                    }
                }
                zis.closeEntry()
            }
        }
    }

    private fun httpGetBytes(urlStr: String): ByteArray {
        var current = urlStr
        repeat(4) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = 20_000
                readTimeout = 35_000
                setRequestProperty("User-Agent", "YANIS-TizenSDK/1.0")
            }
            try {
                val code = conn.responseCode
                if (code in 301..308) {
                    val loc = conn.getHeaderField("Location") ?: error("Redirection HTTP sans Location")
                    current = URL(URL(current), loc).toString()
                    return@repeat
                }
                if (code !in 200..299) {
                    error("HTTP $code sur $current")
                }
                return conn.inputStream.use { it.readBytes() }
            } finally {
                conn.disconnect()
            }
        }
        error("Trop de redirections HTTP pour $urlStr")
    }

    // ------------------------------------------------------------------
    // Déchiffrement OpenSSL PEM (`DEK-Info: AES-128-CBC,<IV>`) & PKCS#12
    // ------------------------------------------------------------------

    private fun decryptOpenSslPemRsaKey(pem: String, password: String): PrivateKey {
        var ivHex: String? = null
        val b64 = StringBuilder()
        for (rawLine in pem.lineSequence()) {
            val line = rawLine.trim()
            when {
                line.isEmpty() || line.startsWith("-----") -> Unit
                line.startsWith("DEK-Info:", ignoreCase = true) -> {
                    val parts = line.substringAfter(':').trim().split(',')
                    require(parts.size >= 2 && parts[0].trim().equals("AES-128-CBC", ignoreCase = true)) {
                        "Chiffrement PEM inattendu : $line"
                    }
                    ivHex = parts[1].trim()
                }
                line.contains(':') -> Unit // ex: Proc-Type: 4,ENCRYPTED
                else -> b64.append(line)
            }
        }
        val hex = requireNotNull(ivHex) { "En-tête DEK-Info manquant dans la clé CA Tizen." }
        val iv = hexToBytes(hex)
        val encBytes = Base64.decode(b64.toString(), Base64.DEFAULT)

        // OpenSSL EVP_BytesToKey(AES-128-CBC, MD5, salt = iv[0..7], count = 1)
        val md5 = MessageDigest.getInstance("MD5")
        md5.update(password.toByteArray(Charsets.UTF_8))
        md5.update(iv, 0, 8)
        val aesKey = md5.digest() // 16 octets exacts pour AES-128

        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(aesKey, "AES"), IvParameterSpec(iv))
        val pkcs1Der = cipher.doFinal(encBytes)

        // Enveloppe PKCS#1 RSAPrivateKey -> PKCS#8 PrivateKeyInfo pour KeyFactory Android natif
        val rsaAlgId = derSeq(derOid(intArrayOf(1, 2, 840, 113549, 1, 1, 1)), byteArrayOf(0x05, 0x00))
        val pkcs8Der = derSeq(
            byteArrayOf(0x02, 0x01, 0x00),
            rsaAlgId,
            derTag(0x04, pkcs1Der)
        )
        return KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(pkcs8Der))
    }

    private fun loadDistributorPkcs12(
        p12Bytes: ByteArray,
        password: String
    ): Triple<PrivateKey, X509Certificate, X509Certificate> {
        val pass = password.toCharArray()
        val ks = KeyStore.getInstance("PKCS12")
        ByteArrayInputStream(p12Bytes).use { ks.load(it, pass) }

        var privKey: PrivateKey? = null
        val allCerts = LinkedHashSet<X509Certificate>()
        val aliases = ks.aliases()
        while (aliases.hasMoreElements()) {
            val alias = aliases.nextElement()
            if (ks.isKeyEntry(alias) && privKey == null) {
                privKey = ks.getKey(alias, pass) as? PrivateKey
                ks.getCertificateChain(alias)?.forEach { c ->
                    if (c is X509Certificate) allCerts.add(c)
                }
            }
            (ks.getCertificate(alias) as? X509Certificate)?.let { allCerts.add(it) }
        }

        val key = requireNotNull(privKey) { "Clé privée absente du keystore distributeur Tizen SDK." }
        val nonRoots = allCerts.filter { it.subjectX500Principal != it.issuerX500Principal }
        val leaf = nonRoots.firstOrNull { GearSamsungCa.matchesPrivateKey(it, key) }
            ?: nonRoots.firstOrNull()
            ?: error("Certificat feuille distributeur introuvable.")
        val ca = nonRoots.firstOrNull { it != leaf && GearSamsungCa.isIssuedBy(leaf, it) }
            ?: nonRoots.firstOrNull { it != leaf }
            ?: error("Certificat intermédiaire distributeur introuvable.")
        return Triple(key, leaf, ca)
    }

    // ------------------------------------------------------------------
    // Génération locale X.509 v3 Auteur (`CN=YANIS Gear S3` signé par `Tizen Developers CA`)
    // ------------------------------------------------------------------

    private fun loadOrMintAuthorIdentity(
        ctx: Context,
        dir: File,
        devCaCert: X509Certificate,
        devCaKey: PrivateKey
    ): Pair<PrivateKey, X509Certificate> {
        val kp = loadOrCreateAuthorKeyPair(ctx)
        val cachedDerFile = File(dir, FILE_YANIS_AUTHOR_DER)
        if (cachedDerFile.isFile) {
            val existing = runCatching {
                val cf = CertificateFactory.getInstance("X.509")
                cf.generateCertificate(ByteArrayInputStream(cachedDerFile.readBytes())) as X509Certificate
            }.getOrNull()
            if (existing != null &&
                GearSamsungCa.matchesPrivateKey(existing, kp.private) &&
                GearSamsungCa.isIssuedBy(existing, devCaCert)
            ) {
                return kp.private to existing
            }
        }

        val certDer = buildSignedAuthorCertDer(kp, devCaCert, devCaKey)
        cachedDerFile.writeBytes(certDer)
        val cf = CertificateFactory.getInstance("X.509")
        val cert = cf.generateCertificate(ByteArrayInputStream(certDer)) as X509Certificate
        return kp.private to cert
    }

    private fun loadOrCreateAuthorKeyPair(ctx: Context): KeyPair {
        val privB64 = SecureStore.load(ctx, SECURE_SDK_AUTHOR_PRIV)
        val pubB64 = SecureStore.load(ctx, SECURE_SDK_AUTHOR_PUB)
        if (!privB64.isNullOrBlank() && !pubB64.isNullOrBlank()) {
            val loaded = runCatching {
                val kf = KeyFactory.getInstance("RSA")
                val priv = kf.generatePrivate(PKCS8EncodedKeySpec(Base64.decode(privB64, Base64.DEFAULT)))
                val pub = kf.generatePublic(X509EncodedKeySpec(Base64.decode(pubB64, Base64.DEFAULT)))
                KeyPair(pub, priv)
            }.getOrNull()
            if (loaded != null) return loaded
        }
        val kp = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        SecureStore.save(ctx, SECURE_SDK_AUTHOR_PRIV, Base64.encodeToString(kp.private.encoded, Base64.NO_WRAP))
        SecureStore.save(ctx, SECURE_SDK_AUTHOR_PUB, Base64.encodeToString(kp.public.encoded, Base64.NO_WRAP))
        return kp
    }

    private fun buildSignedAuthorCertDer(
        leafKeyPair: KeyPair,
        devCaCert: X509Certificate,
        devCaKey: PrivateKey
    ): ByteArray {
        val versionV3 = derTag(0xA0, byteArrayOf(0x02, 0x01, 0x02))
        val randSerial = ByteArray(15).also { SecureRandom().nextBytes(it) }
        val serialInt = derTag(0x02, byteArrayOf(0x01) + randSerial)
        val sha256WithRsa = derSeq(derOid(intArrayOf(1, 2, 840, 113549, 1, 1, 11)), byteArrayOf(0x05, 0x00))

        // Nom exact de l'émetteur = Subject ASN.1 DER de Tizen Developers CA
        val issuerNameDer = devCaCert.subjectX500Principal.encoded

        // Couvre à la fois 2020–2022 (si test horloge 2021) et 2026 jusqu'à l'échéance CA (2027-01-01)
        val validity = derSeq(
            derTag(0x17, "200101000000Z".toByteArray(Charsets.US_ASCII)),
            derTag(0x17, "261231235959Z".toByteArray(Charsets.US_ASCII))
        )

        val subjectDn = derSeq(
            derTag(
                0x31,
                derSeq(
                    derOid(intArrayOf(2, 5, 4, 3)), // CN
                    derTag(0x0C, "YANIS Gear S3".toByteArray(Charsets.UTF_8))
                )
            )
        )

        val spkiDer = leafKeyPair.public.encoded

        // Extensions X.509 v3 : BasicConstraints(critical, CA:FALSE), KeyUsage(digitalSignature), EKU(codeSigning)
        val extBasicConstraints = derSeq(
            derOid(intArrayOf(2, 5, 29, 19)),
            byteArrayOf(0x01, 0x01, 0xFF.toByte()),
            derTag(0x04, derSeq())
        )
        val extKeyUsage = derSeq(
            derOid(intArrayOf(2, 5, 29, 15)),
            derTag(0x04, derTag(0x03, byteArrayOf(0x07, 0x80.toByte())))
        )
        val extCodeSigning = derSeq(
            derOid(intArrayOf(2, 5, 29, 37)),
            derTag(0x04, derSeq(derOid(intArrayOf(1, 3, 6, 1, 5, 5, 7, 3, 3))))
        )
        val extensions = derTag(0xA3, derSeq(extBasicConstraints, extKeyUsage, extCodeSigning))

        val tbs = derSeq(
            versionV3,
            serialInt,
            sha256WithRsa,
            issuerNameDer,
            validity,
            subjectDn,
            spkiDer,
            extensions
        )

        val sigBytes = Signature.getInstance("SHA256withRSA").run {
            initSign(devCaKey)
            update(tbs)
            sign()
        }
        val sigBitString = derTag(0x03, byteArrayOf(0x00) + sigBytes)
        return derSeq(tbs, sha256WithRsa, sigBitString)
    }

    // ------------------------------------------------------------------
    // Helpers ASN.1 DER compacts (zéro dépendance externe)
    // ------------------------------------------------------------------

    private fun hexToBytes(hex: String): ByteArray {
        val clean = hex.trim()
        require(clean.length % 2 == 0) { "Hex invalide" }
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    private fun derSeq(vararg items: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream()
        for (it in items) bos.write(it)
        return derTag(0x30, bos.toByteArray())
    }

    private fun derOid(arcs: IntArray): ByteArray {
        val bos = ByteArrayOutputStream()
        bos.write(arcs[0] * 40 + arcs[1])
        for (i in 2 until arcs.size) {
            var v = arcs[i]
            val tmp = ByteArray(5)
            var pos = tmp.size - 1
            tmp[pos] = (v and 0x7F).toByte()
            v = v ushr 7
            while (v > 0) {
                pos--
                tmp[pos] = ((v and 0x7F) or 0x80).toByte()
                v = v ushr 7
            }
            bos.write(tmp, pos, tmp.size - pos)
        }
        return derTag(0x06, bos.toByteArray())
    }

    private fun derTag(tag: Int, content: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream(content.size + 6)
        bos.write(tag)
        val len = content.size
        if (len < 0x80) {
            bos.write(len)
        } else {
            val lenBytes = ByteArray(4)
            var n = len
            var pos = 4
            while (n > 0) {
                pos--
                lenBytes[pos] = (n and 0xFF).toByte()
                n = n ushr 8
            }
            val count = 4 - pos
            bos.write(0x80 or count)
            bos.write(lenBytes, pos, count)
        }
        bos.write(content)
        return bos.toByteArray()
    }
}

package com.yanis.arc.watch

import android.util.Base64
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.X509Certificate
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Signataire W3C XML-DSIG pour paquets Tizen `.wgt` (v67).
 *
 * Produit `author-signature.xml` (`Id="AuthorSignature"`) puis `signature1.xml`
 * (`Id="DistributorSignature"` couvrant `author-signature.xml` + fichiers du widget)
 * avec `RSA-SHA512` + empreintes `SHA-512`, aligné octet pour octet sur le SDK Tizen officiel.
 */
object GearWgtSigner {

    private const val XML_DSIG_NS = "http://www.w3.org/2000/09/xmldsig#"
    private const val DSP_NS = "http://www.w3.org/2009/xmldsig-properties"
    private const val EXC_C14N = "http://www.w3.org/2001/10/xml-exc-c14n#"
    private const val C14N_11 = "http://www.w3.org/2006/12/xml-c14n11"
    private const val RSA_SHA512 = "http://www.w3.org/2001/04/xmldsig-more#rsa-sha512"
    private const val SHA512_URI = "http://www.w3.org/2001/04/xmlenc#sha512"

    data class WgtFile(val path: String, val bytes: ByteArray)

    fun buildSignedWgt(
        originalFiles: List<WgtFile>,
        profile: GearSamsungCertManager.GearSigningProfile
    ): ByteArray {
        val cleanOriginals = originalFiles.filter {
            val lower = it.path.lowercase()
            !lower.endsWith("author-signature.xml") && !lower.endsWith("signature1.xml")
        }

        // 1. Signature Auteur sur les fichiers du paquet
        val authorSig = buildSignatureXml(
            id = "AuthorSignature",
            role = "author",
            fileName = "author-signature.xml",
            files = cleanOriginals,
            privateKey = profile.authorKey,
            certChain = listOf(profile.authorLeaf, profile.authorCa)
        )

        // 2. Signature Distributeur sur les fichiers du paquet + author-signature.xml
        val distInputs = ArrayList<WgtFile>(cleanOriginals.size + 1)
        distInputs.addAll(cleanOriginals)
        distInputs.add(authorSig)

        val distSig = buildSignatureXml(
            id = "DistributorSignature",
            role = "distributor",
            fileName = "signature1.xml",
            files = distInputs,
            privateKey = profile.distKey,
            certChain = listOf(profile.distLeaf, profile.distCa)
        )

        // 3. Assemblage ZIP (.wgt)
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zos ->
            zos.setLevel(Deflater.DEFAULT_COMPRESSION)
            writeZipEntry(zos, authorSig)
            for (f in cleanOriginals) {
                writeZipEntry(zos, f)
            }
            writeZipEntry(zos, distSig)
        }
        return bos.toByteArray()
    }

    private fun writeZipEntry(zos: ZipOutputStream, file: WgtFile) {
        val entry = ZipEntry(file.path)
        zos.putNextEntry(entry)
        zos.write(file.bytes)
        zos.closeEntry()
    }

    private fun buildSignatureXml(
        id: String,
        role: String,
        fileName: String,
        files: List<WgtFile>,
        privateKey: PrivateKey,
        certChain: List<X509Certificate>
    ): WgtFile {
        val propObjectBody = buildString {
            append("<SignatureProperties xmlns:dsp=\"$DSP_NS\">")
            append("<SignatureProperty Id=\"profile\" Target=\"#$id\">")
            append("<dsp:Profile URI=\"http://www.w3.org/ns/widgets-digsig#profile\"></dsp:Profile>")
            append("</SignatureProperty>")
            append("<SignatureProperty Id=\"role\" Target=\"#$id\">")
            append("<dsp:Role URI=\"http://www.w3.org/ns/widgets-digsig#role-$role\"></dsp:Role>")
            append("</SignatureProperty>")
            append("<SignatureProperty Id=\"identifier\" Target=\"#$id\">")
            append("<dsp:Identifier></dsp:Identifier>")
            append("</SignatureProperty>")
            append("</SignatureProperties>")
        }

        val propElementXml = "<Object xmlns=\"$XML_DSIG_NS\" Id=\"prop\">$propObjectBody</Object>"
        val propDigestB64 = wrap76(sha512Base64(propElementXml.toByteArray(Charsets.UTF_8)))

        // Construction de <SignedInfo> identique au SDK Tizen officiel (TetrisApp.wgt)
        val signedInfoCanonical = buildString {
            append("<SignedInfo xmlns=\"$XML_DSIG_NS\">\n")
            append("<CanonicalizationMethod Algorithm=\"$EXC_C14N\"></CanonicalizationMethod>\n")
            append("<SignatureMethod Algorithm=\"$RSA_SHA512\"></SignatureMethod>\n")
            for (f in files) {
                val uri = escapeUriPath(f.path)
                val dig = wrap76(sha512Base64(f.bytes))
                append("<Reference URI=\"$uri\">\n")
                append("<DigestMethod Algorithm=\"$SHA512_URI\"></DigestMethod>\n")
                append("<DigestValue>$dig\n</DigestValue>\n")
                append("</Reference>\n")
            }
            append("<Reference URI=\"#prop\">\n")
            append("<Transforms>\n<Transform Algorithm=\"$C14N_11\"></Transform>\n</Transforms>\n")
            append("<DigestMethod Algorithm=\"$SHA512_URI\"></DigestMethod>\n")
            append("<DigestValue>$propDigestB64\n</DigestValue>\n")
            append("</Reference>\n")
            append("</SignedInfo>")
        }

        val sigBytes = Signature.getInstance("SHA512withRSA").apply {
            initSign(privateKey)
            update(signedInfoCanonical.toByteArray(Charsets.UTF_8))
        }.sign()
        val sigB64Wrapped = wrap76(Base64.encodeToString(sigBytes, Base64.NO_WRAP))

        val keyInfoXml = buildString {
            append("<KeyInfo>\n<X509Data>\n")
            for (cert in certChain) {
                val b64 = wrap76(Base64.encodeToString(cert.encoded, Base64.NO_WRAP))
                append("<X509Certificate>\n$b64\n</X509Certificate>\n")
            }
            append("</X509Data>\n</KeyInfo>")
        }

        val fullXml = buildString {
            append("<Signature xmlns=\"$XML_DSIG_NS\" Id=\"$id\">\n")
            append(signedInfoCanonical).append('\n')
            append("<SignatureValue>\n$sigB64Wrapped\n</SignatureValue>\n")
            append(keyInfoXml).append('\n')
            append(propElementXml).append('\n')
            append("</Signature>")
        }

        return WgtFile(fileName, fullXml.toByteArray(Charsets.UTF_8))
    }

    private fun sha512Base64(data: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-512").digest(data)
        return Base64.encodeToString(digest, Base64.NO_WRAP)
    }

    private fun wrap76(b64: String): String =
        b64.chunked(76).joinToString("\n")

    private fun escapeUriPath(path: String): String =
        URLEncoder.encode(path, "UTF-8").replace("+", "%20")
}

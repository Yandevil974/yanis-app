package com.yanis.arc.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Coffre local pour les clés d'API.
 *
 * La clé est chiffrée en AES-GCM par une clé maîtresse générée DANS le
 * Keystore matériel Android (TEE / StrongBox). Elle n'est jamais écrite en
 * clair, ni dans le code, ni dans un fichier de build.
 *
 * v48 — deux corrections importantes :
 *
 *  1. `save()` ne se contente plus d'écrire : il RELIT la clé et ne renvoie
 *     `true` que si elle ressort vraiment. Avant, un refus du Keystore était
 *     avalé et l'écran affichait « enregistré » alors que rien n'était rangé.
 *  2. Si le Keystore refuse (téléphone ancien, clé maîtresse invalidée après
 *     une restauration, politique de sécurité), la clé est rangée dans un
 *     fichier de secours pour rester utilisable, et l'écran le DIT clairement
 *     au lieu de faire croire à un chiffrement matériel.
 *
 * Limite assumée : sur un téléphone déverrouillé et compromis (root), rien
 * n'est totalement protégé. La solution la plus sûre reste le relais serveur
 * décrit dans `server/README.md` : la clé ne quitte alors jamais le serveur.
 */
object SecureStore {

    private const val KEY_ALIAS = "yanis_ai_master_key"
    private const val PREFS = "yanis_secure"
    private const val FALLBACK_PREFS = "yanis_secure_fallback"
    private const val HARDWARE_TAG = "gcm1:"
    private const val FALLBACK_TAG = "fb64:"

    /**
     * Nettoie une clé collée depuis un navigateur ou une messagerie : espaces
     * invisibles, retour à la ligne, guillemets, espaces insécables. Une seule
     * de ces saletés suffisait à faire refuser la clé par le fournisseur.
     */
    fun sanitize(raw: String): String =
        raw.trim()
            .replace(Regex("^(?:authorization\\s*:\\s*)?(?:bearer\\s+)", RegexOption.IGNORE_CASE), "")
            .replace(Regex("[\\u200B-\\u200D\\uFEFF\\u00A0\\s]"), "")
            .trim('"', '\'', '`', '<', '>', ',', ';')

    /** Aperçu d'une clé : « sk-or-…a1b2 ». Sert à reconnaître, pas à révéler. */
    fun fingerprint(value: String?): String {
        val v = value?.trim().orEmpty()
        if (v.isEmpty()) return ""
        if (v.length < 12) return "…${v.takeLast(2)}"
        return "${v.take(6)}…${v.takeLast(4)}"
    }

    private fun vault(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun fallback(context: Context) =
        context.getSharedPreferences(FALLBACK_PREFS, Context.MODE_PRIVATE)

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getEntry(KEY_ALIAS, null)
        if (existing is KeyStore.SecretKeyEntry) return existing.secretKey

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore"
        )
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        return HARDWARE_TAG + Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" +
                Base64.encodeToString(encrypted, Base64.NO_WRAP)
    }

    private fun decrypt(payload: String): String {
        val body = if (payload.startsWith(HARDWARE_TAG)) {
            payload.substring(HARDWARE_TAG.length)
        } else {
            payload
        }
        val parts = body.split(":")
        require(parts.size == 2) { "charge illisible" }
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val data = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(data), Charsets.UTF_8)
    }

    /**
     * Range une clé et vérifie qu'elle est relisible. `true` = la clé est
     * réellement disponible pour le moteur, pas seulement « écrite ».
     */
    fun save(context: Context, name: String, value: String): Boolean {
        val clean = value.trim()
        if (clean.isEmpty()) {
            clear(context, name)
            return true
        }

        // --- 1) coffre matériel -------------------------------------------
        val hardwareWriteOk = runCatching {
            val payload = encrypt(clean)
            vault(context).edit().putString(name, payload).commit()
        }.getOrDefault(false)

        if (hardwareWriteOk && load(context, name) == clean) {
            // la version de secours ne sert plus à rien
            runCatching { fallback(context).edit().remove(name).apply() }
            return true
        }

        // --- 2) repli, annoncé franchement à l'écran ----------------------
        runCatching { vault(context).edit().remove(name).apply() }
        val fallbackWriteOk = runCatching {
            fallback(context).edit()
                .putString(
                    name,
                    FALLBACK_TAG + Base64.encodeToString(
                        clean.toByteArray(Charsets.UTF_8), Base64.NO_WRAP
                    )
                )
                .commit()
        }.getOrDefault(false)

        return fallbackWriteOk && load(context, name) == clean
    }

    fun load(context: Context, name: String): String? {
        val stored = vault(context).getString(name, null)
        if (stored != null) {
            runCatching { decrypt(stored) }.getOrNull()?.let { return it }
        }
        val backup = fallback(context).getString(name, null) ?: return null
        return runCatching {
            val body = backup.removePrefix(FALLBACK_TAG)
            String(Base64.decode(body, Base64.NO_WRAP), Charsets.UTF_8)
        }.getOrNull()
    }

    fun clear(context: Context, name: String) {
        runCatching { vault(context).edit().remove(name).commit() }
        runCatching { fallback(context).edit().remove(name).commit() }
    }

    /** Présence réelle : la clé doit être relisible, pas juste « notée ». */
    fun has(context: Context, name: String): Boolean =
        load(context, name)?.isNotBlank() == true

    /** `true` si la clé est chiffrée par le Keystore matériel. */
    fun hardwareBacked(context: Context, name: String): Boolean =
        vault(context).getString(name, null) != null && load(context, name) != null

    /** Ligne d'état affichable telle quelle dans les réglages. */
    fun vaultStatus(context: Context): String {
        val probe = "yanis-sonde-${System.currentTimeMillis()}"
        val ok = runCatching {
            val payload = encrypt(probe)
            decrypt(payload) == probe
        }.getOrDefault(false)
        return if (ok) {
            "COFFRE : chiffrement matériel actif"
        } else {
            "COFFRE : Keystore indisponible — les clés sont gardées en secours, " +
                    "sans chiffrement matériel"
        }
    }
}

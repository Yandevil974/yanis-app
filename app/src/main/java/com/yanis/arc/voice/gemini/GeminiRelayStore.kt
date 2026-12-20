package com.yanis.arc.voice.gemini

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Coffre Gemini séparé : aucun repli en clair en cas d'échec Keystore. */
object GeminiRelayStore {
    private const val PREFS = "yanis_gemini_relay"
    private const val ALIAS = "yanis_gemini_relay_key"
    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    fun save(context: Context, secret: String): Boolean = saveNamed(context, "secret", secret)
    fun saveApiKey(context: Context, secret: String): Boolean = saveNamed(context, "api_key", secret)
    private fun saveNamed(context: Context, name: String, secret: String): Boolean = runCatching {
        require(secret.length in 20..512 && secret.all { it.code in 33..126 })
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encoded = Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(cipher.doFinal(secret.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        prefs(context).edit().putString(name, encoded).commit() && loadNamed(context, name) == secret
    }.getOrDefault(false)
    fun load(context: Context): String? = loadNamed(context, "secret")
    fun loadApiKey(context: Context): String? = loadNamed(context, "api_key")
    private fun loadNamed(context: Context, name: String): String? = runCatching {
        val parts = (prefs(context).getString(name, null) ?: error("absent")).split(":")
        require(parts.size == 2)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)))
        String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), Charsets.UTF_8)
    }.getOrNull()
    fun clear(context: Context) { prefs(context).edit().remove("secret").apply() }
    fun hasStoredKey(context: Context): Boolean = prefs(context).contains("api_key")
    fun clearApiKey(context: Context) { prefs(context).edit().remove("api_key").apply() }
}

package com.yanis.arc.data

import android.content.Context
import com.yanis.arc.ai.SecureStore
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * VERROUILLAGE À 4 CHIFFRES (Lot C / v61).
 *
 * - Le code n'est JAMAIS enregistré en clair : sel aléatoire de 16 octets +
 *   10 000 rondes SHA-256, lui-même rangé dans [SecureStore] (Keystore Android).
 * - Anti-martelage : après 5 essais faux d'affilée, pause obligatoire de 30 s
 *   (sans jamais effacer les clés de l'utilisateur).
 * - Par défaut, le code protège l'ouverture de `⚙ Réglages` (clés d'API,
 *   routines, journal, notes). Une option permet aussi de l'exiger à la sortie
 *   de l'écran Réacteur.
 */
object PinLockStore {

    private const val SECRET_NAME = "yanis_pin_v1"
    private const val PREFS = "yanis_pin_prefs"
    private const val KEY_LOCK_REACTOR = "lock_reactor"
    private const val KEY_FAILED_COUNT = "failed_count"
    private const val KEY_COOLDOWN_UNTIL = "cooldown_until"

    private const val ITERATIONS = 10_000
    const val MAX_ATTEMPTS = 5
    private const val COOLDOWN_MS = 30_000L

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isValidFormat(pin: String): Boolean =
        pin.length == 4 && pin.all { it in '0'..'9' }

    fun isEnabled(ctx: Context): Boolean {
        val raw = SecureStore.load(ctx, SECRET_NAME) ?: return false
        return raw.startsWith("v1:") && raw.split(":").size == 3
    }

    fun lockReactor(ctx: Context): Boolean =
        prefs(ctx).getBoolean(KEY_LOCK_REACTOR, false)

    fun setLockReactor(ctx: Context, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_LOCK_REACTOR, enabled).commit()
    }

    fun cooldownRemainingMs(ctx: Context): Long {
        val until = prefs(ctx).getLong(KEY_COOLDOWN_UNTIL, 0L)
        if (until <= 0L) return 0L
        return (until - System.currentTimeMillis()).coerceAtLeast(0L)
    }

    fun failedAttempts(ctx: Context): Int =
        prefs(ctx).getInt(KEY_FAILED_COUNT, 0)

    /**
     * Enregistre un nouveau code à 4 chiffres et vérifie par relecture réelle
     * qu'il déverrouille bien le coffre avant de confirmer.
     */
    fun setPin(ctx: Context, pin: String): Boolean {
        if (!isValidFormat(pin)) return false
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = derive(salt, pin)
        val payload = "v1:${toHex(salt)}:${toHex(hash)}"
        val saved = SecureStore.save(ctx, SECRET_NAME, payload)
        if (!saved) return false
        prefs(ctx).edit()
            .remove(KEY_FAILED_COUNT)
            .remove(KEY_COOLDOWN_UNTIL)
            .commit()
        return verify(ctx, pin)
    }

    fun clearPin(ctx: Context) {
        SecureStore.clear(ctx, SECRET_NAME)
        prefs(ctx).edit()
            .remove(KEY_FAILED_COUNT)
            .remove(KEY_COOLDOWN_UNTIL)
            .putBoolean(KEY_LOCK_REACTOR, false)
            .commit()
    }

    /**
     * Vérifie un code à 4 chiffres en temps constant.
     * En cas de 5 erreurs consécutives, impose une pause de 30 secondes.
     */
    fun verify(ctx: Context, candidate: String): Boolean {
        if (cooldownRemainingMs(ctx) > 0L) return false
        if (!isValidFormat(candidate)) return false
        val raw = SecureStore.load(ctx, SECRET_NAME) ?: return false
        val parts = raw.split(":")
        if (parts.size != 3 || parts[0] != "v1") return false
        val salt = fromHex(parts[1]) ?: return false
        val expected = fromHex(parts[2]) ?: return false
        val actual = derive(salt, candidate)
        val ok = MessageDigest.isEqual(expected, actual)
        if (ok) {
            prefs(ctx).edit()
                .remove(KEY_FAILED_COUNT)
                .remove(KEY_COOLDOWN_UNTIL)
                .commit()
        } else {
            val nextCount = failedAttempts(ctx) + 1
            val editor = prefs(ctx).edit()
            if (nextCount >= MAX_ATTEMPTS) {
                editor.putInt(KEY_FAILED_COUNT, 0)
                editor.putLong(KEY_COOLDOWN_UNTIL, System.currentTimeMillis() + COOLDOWN_MS)
            } else {
                editor.putInt(KEY_FAILED_COUNT, nextCount)
            }
            editor.commit()
        }
        return ok
    }

    private fun derive(salt: ByteArray, pin: String): ByteArray {
        val pinBytes = pin.toByteArray(Charsets.UTF_8)
        val md = MessageDigest.getInstance("SHA-256")
        var state = ByteArray(0)
        repeat(ITERATIONS) {
            md.reset()
            md.update(salt)
            md.update(state)
            md.update(pinBytes)
            state = md.digest()
        }
        return state
    }

    private fun toHex(bytes: ByteArray): String = buildString(bytes.size * 2) {
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            append("0123456789abcdef"[v ushr 4])
            append("0123456789abcdef"[v and 0x0F])
        }
    }

    private fun fromHex(hex: String): ByteArray? {
        if (hex.length % 2 != 0) return null
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            val hi = Character.digit(hex[i * 2], 16)
            val lo = Character.digit(hex[i * 2 + 1], 16)
            if (hi < 0 || lo < 0) return null
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }
}

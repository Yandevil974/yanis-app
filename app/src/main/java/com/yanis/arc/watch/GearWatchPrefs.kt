package com.yanis.arc.watch

import android.content.Context
import com.yanis.arc.ai.SecureStore
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Préférences et état réel de la liaison Samsung Gear S3 (v63+).
 */
object GearWatchPrefs {

    private const val PREFS = "yanis_gear_watch"
    private const val KEY_BT_BRIDGE = "bt_bridge_enabled"
    private const val KEY_SPEAK_PHONE = "speak_on_phone"
    private const val KEY_BT_SCO_MIC = "bt_sco_mic_enabled"
    private const val KEY_LOCAL_SERVER = "local_server_enabled"
    private const val KEY_SERVER_PORT = "local_server_port"
    private const val KEY_WATCH_IP = "watch_ip"
    private const val KEY_WATCH_DUID = "watch_duid"
    private const val KEY_LAST_QUERY = "last_query"
    private const val KEY_LAST_REPLY = "last_reply"
    private const val KEY_LAST_SOURCE = "last_source"
    private const val KEY_LAST_AT = "last_at"

    private const val SECURE_WATCH_TOKEN = "gear_watch_local_token"
    const val DEFAULT_PORT = 8765

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isBtBridgeEnabled(ctx: Context): Boolean =
        prefs(ctx).getBoolean(KEY_BT_BRIDGE, true)

    fun setBtBridgeEnabled(ctx: Context, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_BT_BRIDGE, enabled).apply()
    }

    fun isSpeakOnPhoneEnabled(ctx: Context): Boolean =
        prefs(ctx).getBoolean(KEY_SPEAK_PHONE, false)

    fun setSpeakOnPhoneEnabled(ctx: Context, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_SPEAK_PHONE, enabled).apply()
    }

    fun isBtScoMicEnabled(ctx: Context): Boolean =
        prefs(ctx).getBoolean(KEY_BT_SCO_MIC, false)

    fun setBtScoMicEnabled(ctx: Context, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_BT_SCO_MIC, enabled).apply()
    }

    fun isLocalServerEnabled(ctx: Context): Boolean =
        prefs(ctx).getBoolean(KEY_LOCAL_SERVER, false)

    fun setLocalServerEnabled(ctx: Context, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_LOCAL_SERVER, enabled).commit()
    }

    fun serverPort(ctx: Context): Int =
        prefs(ctx).getInt(KEY_SERVER_PORT, DEFAULT_PORT).coerceIn(1024, 65535)

    fun watchIp(ctx: Context): String =
        prefs(ctx).getString(KEY_WATCH_IP, "")?.trim().orEmpty()

    fun setWatchIp(ctx: Context, ip: String) {
        prefs(ctx).edit().putString(KEY_WATCH_IP, ip.trim()).apply()
    }

    fun watchDuid(ctx: Context): String =
        prefs(ctx).getString(KEY_WATCH_DUID, "")?.trim().orEmpty()

    fun setWatchDuid(ctx: Context, duid: String) {
        prefs(ctx).edit().putString(KEY_WATCH_DUID, duid.trim()).commit()
    }

    /** Jeton à 6 chiffres chiffré dans SecureStore pour authentifier la montre sur le Wi-Fi local. */
    fun watchToken(ctx: Context): String {
        val existing = SecureStore.load(ctx, SECURE_WATCH_TOKEN)?.trim().orEmpty()
        if (existing.length == 6 && existing.all { it.isDigit() }) return existing
        return regenerateWatchToken(ctx)
    }

    fun regenerateWatchToken(ctx: Context): String {
        val rnd = SecureRandom()
        val code = (100_000 + rnd.nextInt(900_000)).toString()
        SecureStore.save(ctx, SECURE_WATCH_TOKEN, code)
        return code
    }

    fun recordExchange(ctx: Context, source: String, query: String, reply: String) {
        prefs(ctx).edit()
            .putString(KEY_LAST_SOURCE, source)
            .putString(KEY_LAST_QUERY, query.take(240))
            .putString(KEY_LAST_REPLY, reply.take(400))
            .putLong(KEY_LAST_AT, System.currentTimeMillis())
            .apply()
    }

    data class LastWatchExchange(
        val source: String,
        val query: String,
        val reply: String,
        val atMs: Long
    ) {
        val formattedTime: String
            get() = if (atMs <= 0L) "" else SimpleDateFormat("HH:mm:ss", Locale.FRANCE).format(Date(atMs))
    }

    fun lastExchange(ctx: Context): LastWatchExchange? {
        val p = prefs(ctx)
        val at = p.getLong(KEY_LAST_AT, 0L)
        if (at <= 0L) return null
        val q = p.getString(KEY_LAST_QUERY, "") ?: ""
        val r = p.getString(KEY_LAST_REPLY, "") ?: ""
        val s = p.getString(KEY_LAST_SOURCE, "Bluetooth") ?: "Bluetooth"
        if (q.isBlank() && r.isBlank()) return null
        return LastWatchExchange(s, q, r, at)
    }

    /**
     * Retourne les vraies adresses IPv4 locales du Z Fold 5 (Wi-Fi maison `wlan0`
     * ou partage de connexion mobile `swlan0` / `ap0`). Aucune adresse n'est inventée.
     */
    fun localIpv4Addresses(): List<String> {
        val result = ArrayList<String>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            for (nif in interfaces) {
                if (!nif.isUp || nif.isLoopback) continue
                val name = nif.name.lowercase(Locale.ROOT)
                // On écarte les interfaces purement cellulaires WAN (rmnet) pour privilégier Wi-Fi / Hotspot
                if (name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("dummy")) continue
                val addrs = nif.inetAddresses ?: continue
                for (addr in addrs) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (!ip.startsWith("169.254.") && ip !in result) {
                            result.add(ip)
                        }
                    }
                }
            }
        }
        return result
    }

    /**
     * Choisit l'IPv4 locale du Z Fold 5 appartenant au même sous-réseau que la montre
     * (ex : partage de connexion `10.77.254.x` vs Wi-Fi domestique `192.168.1.x`).
     */
    fun bestFoldIpForWatch(watchIp: String): String? {
        val locals = localIpv4Addresses()
        if (locals.isEmpty()) return null
        val parts = watchIp.trim().split('.')
        if (parts.size == 4) {
            val prefix24 = "${parts[0]}.${parts[1]}.${parts[2]}."
            locals.firstOrNull { it.startsWith(prefix24) }?.let { return it }
            val prefix16 = "${parts[0]}.${parts[1]}."
            locals.firstOrNull { it.startsWith(prefix16) }?.let { return it }
        }
        return locals.first()
    }
}

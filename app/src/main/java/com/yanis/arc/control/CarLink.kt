package com.yanis.arc.control

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.android.gms.location.LocationServices
import com.google.android.gms.tasks.Tasks
import com.yanis.arc.data.MessageAlert
import java.util.concurrent.TimeUnit

/** Voiture reconnue par le Bluetooth : mode voiture automatique, et l'endroit où elle est restée. */
object CarLink {
    data class Parked(val at: Long, val lat: Double?, val lng: Double?)

    private val carName = Regex("\\b(ford|sync|explorer|carplay|car audio|car kit|my car|voiture)\\b", RegexOption.IGNORE_CASE)
    private const val CLASS_CAR_AUDIO = 1056

    /** Nom appris à la voix, sinon un nom ou une catégorie de voiture. Pur : testable. */
    fun isCar(name: String, deviceClass: Int, saved: String): Boolean =
        if (saved.isNotBlank()) name.trim().equals(saved.trim(), true) else deviceClass == CLASS_CAR_AUDIO || carName.containsMatchIn(name)

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("yanis_voiture", Context.MODE_PRIVATE)
    fun saved(ctx: Context): String = prefs(ctx).getString("name", "").orEmpty()

    /** Appareils audio Bluetooth reliés en ce moment. */
    fun connected(ctx: Context): List<String> {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager ?: return emptyList()
        return am.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)
            .filter { it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
            .map { it.productName?.toString().orEmpty() }.filter { it.isNotBlank() }.distinct()
    }
    fun learn(ctx: Context, name: String) = prefs(ctx).edit().putString("name", name).apply()

    fun parked(ctx: Context): Parked? = prefs(ctx).let { p ->
        if (!p.contains("at")) null else Parked(p.getLong("at", 0L), p.getString("lat", null)?.toDoubleOrNull(), p.getString("lng", null)?.toDoubleOrNull())
    }

    fun onConnected(ctx: Context) {
        val mode = MessageAlert.mode(ctx)
        if (mode == "car" || mode == "quiet") return
        MessageAlert.setMode(ctx, "car", auto = true)
        note(ctx, "Mode voiture activé", "Je demande avant de lire un message. Dites « mode normal » pour l'arrêter.")
    }

    @SuppressLint("MissingPermission")
    fun onDisconnected(ctx: Context) {
        if (MessageAlert.mode(ctx) == "car" && MessageAlert.isAuto(ctx)) MessageAlert.setMode(ctx, "off")
        val where = runCatching { Tasks.await(LocationServices.getFusedLocationProviderClient(ctx).lastLocation, 6, TimeUnit.SECONDS) }.getOrNull()
            ?.takeIf { System.currentTimeMillis() - it.time < 10 * 60_000L }
        prefs(ctx).edit().putLong("at", System.currentTimeMillis()).putString("lat", where?.latitude?.toString()).putString("lng", where?.longitude?.toString()).apply()
    }

    private fun note(ctx: Context, title: String, text: String) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager ?: return
        if (android.os.Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(android.app.NotificationChannel("yanis_voiture", "Voiture", android.app.NotificationManager.IMPORTANCE_LOW))
        runCatching { nm.notify(7461, androidx.core.app.NotificationCompat.Builder(ctx, "yanis_voiture").setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("YANIS — $title").setContentText(text).setTimeoutAfter(60_000L).setAutoCancel(true).build()) }
    }
}

class CarReceiver : BroadcastReceiver() {
    @SuppressLint("MissingPermission")
    override fun onReceive(context: Context, intent: Intent?) {
        val i = intent ?: return
        val on = when (i.action) { BluetoothDevice.ACTION_ACL_CONNECTED -> true; BluetoothDevice.ACTION_ACL_DISCONNECTED -> false; else -> return }
        val app = context.applicationContext
        @Suppress("DEPRECATION") val d = i.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE) ?: return
        val name = runCatching { d.name }.getOrNull().orEmpty()
        val cls = runCatching { d.bluetoothClass?.deviceClass }.getOrNull() ?: 0
        if (!CarLink.isCar(name, cls, CarLink.saved(app))) return
        val async = goAsync()
        Thread { try { if (on) CarLink.onConnected(app) else CarLink.onDisconnected(app) } catch (_: Exception) {} finally { async.finish() } }.start()
    }
}

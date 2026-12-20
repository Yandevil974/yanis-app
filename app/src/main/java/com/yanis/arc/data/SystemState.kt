package com.yanis.arc.data

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/* ============================================================
   DONNÉES RÉELLES — batterie, thermique, RAM, stockage, réseau
   ============================================================ */

@Immutable
data class SystemSnapshot(
    val batteryPct: Int = 0,
    val charging: Boolean = false,
    val tempC: Float = 0f,
    val voltageV: Float = 0f,
    val ramUsedMb: Int = 0,
    val ramTotalMb: Int = 0,
    val storageUsedGb: Float = 0f,
    val storageTotalGb: Float = 0f,
    val network: String = "—",
    val signalBars: Int = 0
) {
    val ramFrac: Float get() = if (ramTotalMb > 0) ramUsedMb.toFloat() / ramTotalMb else 0f
    val storageFrac: Float get() = if (storageTotalGb > 0) storageUsedGb / storageTotalGb else 0f
}

/** BatteryManager + ActivityManager + StatFs, rafraîchis en direct. */
@Composable
fun rememberSystemSnapshot(intervalMs: Long = 2000L): State<SystemSnapshot> {
    val ctx = LocalContext.current
    val state = remember { mutableStateOf(SystemSnapshot()) }

    // batterie : broadcast sticky, mis à jour par le système
    DisposableEffect(ctx) {
        val recv = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
                i ?: return
                val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                val temp = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
                val volt = i.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) / 1000f
                state.value = state.value.copy(
                    batteryPct = if (scale > 0) level * 100 / scale else 0,
                    charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                            status == BatteryManager.BATTERY_STATUS_FULL,
                    tempC = temp, voltageV = volt
                )
            }
        }
        // Android 14 (API 34+) : le flag RECEIVER_EXPORTED / NOT_EXPORTED est OBLIGATOIRE
        // sur registerReceiver. Sans ça => SecurityException et crash au démarrage.
        // 4 = RECEIVER_NOT_EXPORTED ; constant introduced in core-ktx 1.9+
        val flags = if (Build.VERSION.SDK_INT >= 33) 4 else 0
        ContextCompat.registerReceiver(
            ctx, recv, IntentFilter(Intent.ACTION_BATTERY_CHANGED), flags
        )
        onDispose { runCatching { ctx.unregisterReceiver(recv) } }
    }

    // RAM / stockage / réseau : polling léger
    LaunchedEffect(ctx) {
        while (true) {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
            val totalMb = (mi.totalMem / 1048576L).toInt()
            val availMb = (mi.availMem / 1048576L).toInt()

            val stat = StatFs(Environment.getDataDirectory().path)
            val totalGb = stat.blockCountLong * stat.blockSizeLong / 1.073741824e9
            val freeGb = stat.availableBlocksLong * stat.blockSizeLong / 1.073741824e9

            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            val net = when {
                caps == null -> "HORS LIGNE"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WI-FI"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "CELLULAIRE"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ETHERNET"
                else -> "LIAISON"
            }
            val bars = when {
                caps == null -> 0
                caps.linkDownstreamBandwidthKbps > 50_000 -> 4
                caps.linkDownstreamBandwidthKbps > 10_000 -> 3
                caps.linkDownstreamBandwidthKbps > 2_000 -> 2
                else -> 1
            }

            state.value = state.value.copy(
                ramUsedMb = totalMb - availMb, ramTotalMb = totalMb,
                storageUsedGb = (totalGb - freeGb).toFloat(), storageTotalGb = totalGb.toFloat(),
                network = net, signalBars = bars
            )
            delay(intervalMs)
        }
    }
    return state
}

/** Horloge temps réel. */
@Composable
fun rememberClock(): State<Triple<String, String, String>> {
    val s = remember { mutableStateOf(Triple("--:--", "", "")) }
    LaunchedEffect(Unit) {
        val hm = SimpleDateFormat("HH:mm", Locale.FRANCE)
        val hms = SimpleDateFormat("HH:mm:ss", Locale.FRANCE)
        val date = SimpleDateFormat("EEEE d MMMM", Locale.FRANCE)
        while (true) {
            val now = Date()
            s.value = Triple(hm.format(now), hms.format(now), date.format(now).uppercase(Locale.FRANCE))
            delay(500)
        }
    }
    return s
}

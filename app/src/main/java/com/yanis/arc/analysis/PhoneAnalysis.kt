package com.yanis.arc.analysis

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs

/** Une mesure du téléphone, avec d'où elle vient et ce qu'on peut en dire. */
data class PhoneFinding(val label: String, val value: String, val source: String, val warn: Boolean, val comment: String)

/** Mesures brutes lues sur le téléphone (null = non disponible). */
data class PhoneMeasures(
    val batteryPercent: Int?, val charging: Boolean?, val batteryTempC: Double?,
    val ramFreePercent: Int?, val storageUsedPercent: Int?
)

object PhoneAnalysis {
    /** Seuils simples et annoncés tels quels ; une seule mesure ne dit pas ce qui est « habituel ». */
    fun judge(m: PhoneMeasures): List<PhoneFinding> {
        val out = ArrayList<PhoneFinding>()
        m.batteryPercent?.let { p ->
            val charging = m.charging == true
            val warn = p <= 15 && !charging
            out.add(PhoneFinding("Batterie", "$p %" + if (charging) " (en charge)" else "", "BatteryManager", warn,
                if (warn) "Batterie faible et pas en charge." else "Niveau correct."))
        }
        m.batteryTempC?.let { t ->
            val warn = t >= 40.0
            out.add(PhoneFinding("Température batterie", "${DataAnalysis.fmt(t)} °C", "BatteryManager", warn,
                if (warn) "Plutôt chaud : évite la charge rapide ou le soleil." else "Normale."))
        }
        m.ramFreePercent?.let { r ->
            val warn = r < 15
            out.add(PhoneFinding("Mémoire vive libre", "$r %", "ActivityManager", warn,
                if (warn) "Peu de mémoire libre : le téléphone peut ralentir." else "Suffisante."))
        }
        m.storageUsedPercent?.let { s ->
            val warn = s >= 90
            out.add(PhoneFinding("Stockage utilisé", "$s %", "StatFs", warn,
                if (warn) "Presque plein : pense à libérer de la place." else "Correct."))
        }
        return out
    }

    /** Limite dite clairement : un seul relevé ne dit rien sur l'évolution. */
    const val LIMIT = "Un seul relevé : je ne peux pas dire si c'est habituel ni comment ça évolue."

    fun spoken(findings: List<PhoneFinding>): String {
        if (findings.isEmpty()) return "Je n'ai pas pu lire les mesures du téléphone."
        return findings.joinToString(" ") { "${it.label} : ${it.value}. ${it.comment}" } + " " + LIMIT
    }

    /** Lecture réelle ; ne demande aucune permission. */
    fun measure(ctx: Context): PhoneMeasures {
        val app = ctx.applicationContext
        val intent: Intent? = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        var pct: Int? = null; var charging: Boolean? = null; var temp: Double? = null
        if (intent != null) {
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level >= 0 && scale > 0) pct = (level * 100 / scale)
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            if (status != -1) charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            val t = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            if (t != Int.MIN_VALUE) temp = t / 10.0
        }
        var ram: Int? = null
        try {
            val am = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            if (mi.totalMem > 0) ram = (mi.availMem * 100 / mi.totalMem).toInt()
        } catch (_: Exception) { }
        var storage: Int? = null
        try {
            val st = StatFs(Environment.getDataDirectory().path)
            val total = st.blockCountLong * st.blockSizeLong
            val free = st.availableBlocksLong * st.blockSizeLong
            if (total > 0) storage = ((total - free) * 100 / total).toInt()
        } catch (_: Exception) { }
        return PhoneMeasures(pct, charging, temp, ram, storage)
    }
}

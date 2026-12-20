package com.yanis.arc.briefing

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.yanis.arc.data.ProactivePrefs

/**
 * Arrivée à la maison : une zone surveillée par Android (pas de suivi continu). À l'entrée, une notification propose
 * le récap de la journée ; rien ne parle tout seul. Les zones sont perdues au redémarrage, d'où le ré-enregistrement.
 */
object ProactiveHome {
    private const val REQ = 7401
    private const val PREFS = "yanis_proactive_state"

    fun hasBackgroundLocation(ctx: Context): Boolean =
        android.os.Build.VERSION.SDK_INT < 29 ||
            ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun pending(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, REQ, Intent(ctx, HomeArrivalReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or (if (android.os.Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
    )

    /** Retourne un message clair sur ce qui a été fait. */
    @SuppressLint("MissingPermission")
    fun register(ctx: Context): String {
        val app = ctx.applicationContext
        if (!ProactivePrefs.enabled(app)) return "L'IA proactive est coupée."
        val home = ProactivePrefs.home(app) ?: return "Définis d'abord la maison."
        if (ContextCompat.checkSelfPermission(app, android.Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            return "Il manque l'autorisation de position."
        if (!hasBackgroundLocation(app)) return "Il manque l'autorisation « Toujours » pour la position : Android ne préviendra pas YANIS sinon."
        return try {
            val fence = Geofence.Builder().setRequestId("home")
                .setCircularRegion(home.lat, home.lng, home.radiusM)
                .setExpirationDuration(Geofence.NEVER_EXPIRE)
                .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER).build()
            val req = GeofencingRequest.Builder().setInitialTrigger(0).addGeofence(fence).build()
            LocationServices.getGeofencingClient(app).addGeofences(req, pending(app))
            "Zone de la maison surveillée (${home.radiusM.toInt()} m)."
        } catch (e: Exception) {
            "Impossible de surveiller la zone : ${e.javaClass.simpleName}."
        }
    }

    fun unregister(ctx: Context) {
        runCatching { LocationServices.getGeofencingClient(ctx.applicationContext).removeGeofences(pending(ctx.applicationContext)) }
    }

    /** Au plus une proposition toutes les 4 heures. */
    fun shouldNotify(ctx: Context, nowMs: Long): Boolean {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val last = p.getLong("last_arrival", 0L)
        return allowedAgain(last, nowMs)
    }

    fun markNotified(ctx: Context, nowMs: Long) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong("last_arrival", nowMs).apply()
    }

    /** Pure : testable. */
    fun allowedAgain(lastMs: Long, nowMs: Long, gapMs: Long = 4L * 3600_000L): Boolean = nowMs - lastMs >= gapMs
}

class HomeArrivalReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext
        val ev = runCatching { GeofencingEvent.fromIntent(intent ?: return) }.getOrNull() ?: return
        if (ev.hasError() || ev.geofenceTransition != Geofence.GEOFENCE_TRANSITION_ENTER) return
        if (!ProactivePrefs.enabled(app)) return
        val now = System.currentTimeMillis()
        if (!ProactiveHome.shouldNotify(app, now)) return
        val async = goAsync()
        Thread {
            try {
                val cfg = MorningBriefing.load(app)
                MorningBriefing.notifyBriefing(app, MorningBriefing.buildText(app, cfg, arrival = true), "YANIS — tu arrives à la maison")
                ProactiveHome.markNotified(app, now)
            } catch (_: Exception) {
            } finally {
                async.finish()
            }
        }.start()
    }
}

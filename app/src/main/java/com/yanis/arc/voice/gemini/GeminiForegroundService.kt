package com.yanis.arc.voice.gemini

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.yanis.arc.MainActivity
import com.yanis.arc.R

/**
 * Garde la conversation Gemini en vie quand YANIS ouvre une autre application.
 * Notification visible « YANIS écoute » avec un bouton Arrêter. Ne démarre qu'à la demande de l'utilisateur
 * (bouton YANIS) et s'arrête avec la conversation.
 */
class GeminiForegroundService : Service() {
    companion object {
        private const val CHANNEL = "yanis_gemini_live"
        private const val ID = 4417
        private const val ACTION_STOP = "com.yanis.arc.GEMINI_STOP"
        @Volatile var onStopRequested: (() -> Unit)? = null
        /** Vrai tant que le service est au premier plan. */
        @Volatile var running = false
            private set

        fun start(ctx: Context) {
            runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, GeminiForegroundService::class.java)) }
        }

        fun stop(ctx: Context) {
            runCatching { ctx.stopService(Intent(ctx, GeminiForegroundService::class.java)) }
        }
    }

    private var awake: android.os.PowerManager.WakeLock? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            onStopRequested?.invoke()
            stopSelf()
            return START_NOT_STICKY
        }
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Conversation YANIS", NotificationManager.IMPORTANCE_LOW))
        }
        try {
            ServiceCompat.startForeground(
                this, ID, notification(),
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
            )
            running = true
            // Écran éteint, Android endort le processeur : la conversation s'arrêterait au milieu d'un mot.
            if (awake == null) awake = runCatching { (getSystemService(Context.POWER_SERVICE) as android.os.PowerManager)
                .newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "yanis:conversation").apply { setReferenceCounted(false); acquire() } }.getOrNull()
        } catch (_: Exception) {
            // Android peut refuser hors écran visible : la conversation continue sans le service.
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stop = PendingIntent.getService(this, 1,
            Intent(this, GeminiForegroundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("YANIS écoute")
            .setContentText("Conversation en cours. Touchez Arrêter pour couper le micro.")
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, "Arrêter", stop)
            .build()
    }

    override fun onDestroy() {
        running = false
        runCatching { awake?.release() }; awake = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

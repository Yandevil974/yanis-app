package com.yanis.arc.watch

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import com.yanis.arc.MainActivity
import com.yanis.arc.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * PASSERELLE BLUETOOTH SAMSUNG GEAR S3 (v63 — via Galaxy Wearable).
 *
 * Principe réel sur Tizen 4.0 + Galaxy Wearable :
 * - Galaxy Wearable relaie sur la Gear S3 toute notification Android non-permanente
 *   (`setOngoing(false)`) de catégorie `CATEGORY_MESSAGE` dotée d'une action `RemoteInput`.
 * - Sur le cadran de la Gear S3, l'utilisateur touche « Parler à YANIS » (micro de la montre
 *   ou réponses rapides à la lunette rotative).
 * - Galaxy Wearable renvoie le texte dicté à [GearWatchReceiver] en Bluetooth, même écran du
 *   Z Fold 5 verrouillé dans la poche.
 * - YANIS exécute réellement la commande et renvoie aussitôt sa réponse dans une nouvelle
 *   carte montre portant de nouveau le bouton « Parler à YANIS » pour poursuivre l'échange.
 */
object GearWatchBridge {

    const val ACTION_WATCH_REPLY = "com.yanis.arc.watch.ACTION_WATCH_REPLY"
    const val ACTION_SEND_WATCH_CARD = "com.yanis.arc.watch.ACTION_SEND_WATCH_CARD"
    const val KEY_VOICE_REPLY = "yanis_watch_voice_input"

    private const val CHANNEL_ID = "yanis_gear_watch_bridge"
    private const val NOTIF_ID = 7801
    private const val REQ_REPLY = 78010
    private const val REQ_OPEN = 78011

    private val QUICK_CHOICES = arrayOf(
        "Quel est ton état ?",
        "Allume la lampe",
        "Éteins la lampe",
        "Minuteur de 5 minutes",
        "Lis mes notifications",
        "Mode conduite"
    )

    fun hasNotificationPermission(context: Context): Boolean {
        val appCtx = context.applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(appCtx, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                return false
            }
        }
        val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        return nm.areNotificationsEnabled()
    }

    private fun ensureChannel(appCtx: Context, nm: NotificationManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Passerelle Montre Gear S3",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Relais vocal bidirectionnel vers la Samsung Gear S3 via Galaxy Wearable"
                enableVibration(true)
            }
            nm.createNotificationChannel(ch)
        }
    }

    /**
     * Envoie une carte interactive YANIS vers la montre (via Galaxy Wearable).
     * Retourne `(succès, message d'état honnête)`.
     */
    fun postWatchCard(
        context: Context,
        message: String = "Touche « Parler à YANIS » sur ta Gear S3 pour dicter une commande.",
        lastUserText: String? = null
    ): Pair<Boolean, String> {
        val appCtx = context.applicationContext
        if (!GearWatchPrefs.isBtBridgeEnabled(appCtx)) {
            return false to "La passerelle Bluetooth montre est désactivée dans les réglages YANIS."
        }
        if (!hasNotificationPermission(appCtx)) {
            return false to "Autorise d'abord les notifications Android pour YANIS, sinon rien ne peut être relayé à la montre."
        }
        val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return false to "Service de notifications Android indisponible."
        ensureChannel(appCtx, nm)

        // Intent explicite obligatoire sur Android 14+ avec FLAG_MUTABLE (requis par RemoteInput)
        val replyIntent = Intent(appCtx, GearWatchReceiver::class.java).apply {
            action = ACTION_WATCH_REPLY
            setPackage(appCtx.packageName)
        }
        val replyFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val replyPi = PendingIntent.getBroadcast(appCtx, REQ_REPLY, replyIntent, replyFlags)

        val remoteInput = RemoteInput.Builder(KEY_VOICE_REPLY)
            .setLabel("Parler à YANIS")
            .setChoices(QUICK_CHOICES)
            .setAllowFreeFormInput(true)
            .build()

        val replyAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_btn_speak_now,
            "Parler à YANIS",
            replyPi
        )
            .addRemoteInput(remoteInput)
            .setAllowGeneratedReplies(true)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .setShowsUserInterface(false)
            .build()

        val wearableAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_btn_speak_now,
            "Parler à YANIS",
            replyPi
        )
            .addRemoteInput(remoteInput)
            .setAllowGeneratedReplies(true)
            .build()

        val openIntent = Intent(appCtx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openFlags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        val openPi = PendingIntent.getActivity(appCtx, REQ_OPEN, openIntent, openFlags)

        val yanisPerson = Person.Builder().setName("YANIS").build()
        val mePerson = Person.Builder().setName("Toi").build()
        val now = System.currentTimeMillis()
        val msgStyle = NotificationCompat.MessagingStyle(mePerson)
            .setConversationTitle("YANIS · Montre")
        if (!lastUserText.isNullOrBlank()) {
            msgStyle.addMessage(lastUserText, now - 1000L, mePerson)
        }
        msgStyle.addMessage(message, now, yanisPerson)

        // IMPORTANT : setOngoing(false) ! Samsung Galaxy Wearable filtre et ignore
        // les notifications permanentes (ongoing) vers les montres Tizen Gear S3.
        val notification = NotificationCompat.Builder(appCtx, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("YANIS")
            .setContentText(message)
            .setStyle(msgStyle)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(false)
            .setAutoCancel(false)
            .setOnlyAlertOnce(false)
            .setContentIntent(openPi)
            .addAction(replyAction)
            .extend(NotificationCompat.WearableExtender().addAction(wearableAction))
            .build()

        nm.notify(NOTIF_ID, notification)
        return true to "Carte YANIS envoyée vers la montre. Vérifie que YANIS est bien coché dans Galaxy Wearable → Notifications."
    }
}

/**
 * Récepteur Android qui capte la voix dictée depuis la Samsung Gear S3
 * (ou une demande d'envoi de carte) et exécute l'ordre dans YANIS.
 */
class GearWatchReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val appCtx = context.applicationContext

        if (action == GearWatchBridge.ACTION_SEND_WATCH_CARD) {
            GearWatchBridge.postWatchCard(appCtx)
            return
        }

        if (action != GearWatchBridge.ACTION_WATCH_REPLY) return

        val remoteBundle = RemoteInput.getResultsFromIntent(intent)
        val spokenText = remoteBundle?.getCharSequence(GearWatchBridge.KEY_VOICE_REPLY)
            ?.toString()
            ?.trim()
            .orEmpty()

        if (spokenText.isEmpty()) {
            GearWatchBridge.postWatchCard(
                appCtx,
                message = "Aucun texte reçu depuis la montre. Réessaie « Parler à YANIS »."
            )
            return
        }

        val pendingResult = goAsync()
        val pm = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "yanis:gear_watch_reply")?.apply {
            setReferenceCounted(false)
            runCatching { acquire(20_000L) }
        }

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val reply = GearWatchExecutor.execute(appCtx, spokenText, "Bluetooth Gear S3")
                GearWatchBridge.postWatchCard(
                    context = appCtx,
                    message = reply.spoken,
                    lastUserText = spokenText
                )
            } finally {
                runCatching {
                    if (wakeLock?.isHeld == true) wakeLock.release()
                }
                runCatching { pendingResult.finish() }
            }
        }
    }
}

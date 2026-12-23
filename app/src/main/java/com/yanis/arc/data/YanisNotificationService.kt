package com.yanis.arc.data

import android.app.Notification
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

@Immutable
data class YanisNotif(
    val key: String,
    val pkg: String,
    val appLabel: String,
    val title: String,
    val text: String,
    val postedAt: Long,
    val persistent: Boolean = false,
    val category: String = "",
    val importance: Int = 0,
    val summary: Boolean = false
)

/**
 * NotificationListenerService : les notifications réelles du téléphone
 * remontent dans le HUD sous forme de panneaux holographiques.
 * L'utilisateur doit accorder l'accès (Réglages > Accès aux notifications).
 */
class YanisNotificationService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        refresh()
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        refresh()
        if (sbn != null) runCatching { MessageAlert.consider(applicationContext, sbn) }
    }
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = refresh()

    /** Touchée par l'utilisateur, ou retirée par l'appli elle-même (conversation lue) : plus de relance pour ce message. */
    override fun onNotificationRemoved(sbn: StatusBarNotification?, rankingMap: RankingMap?, reason: Int) {
        super.onNotificationRemoved(sbn, rankingMap, reason)
        if (sbn != null && (reason == REASON_CLICK || reason == REASON_APP_CANCEL)) runCatching { MessageAlert.opened(applicationContext, sbn) }
    }

    private fun refresh() {
        val pm = packageManager
        // v52 : les notifications PERSISTANTES sont désormais lues aussi.
        // Une séance de sport, un chrono ou une navigation restent affichés en
        // permanence : les exclure rendait YANIS aveugle à ces applications.
        // Elles sont marquées comme telles pour pouvoir les filtrer à l'affichage.
        val allowPersistent = NotifPrefs.showPersistent(this)
        val ranking = runCatching { currentRanking }.getOrNull()
        val list = runCatching { activeNotifications }.getOrNull().orEmpty()
            .filter { it.isClearable || allowPersistent }
            .mapNotNull { sbn ->
                val ex = sbn.notification?.extras ?: return@mapNotNull null
                val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
                val text = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
                if (title.isBlank() && text.isBlank()) return@mapNotNull null
                val label = runCatching {
                    pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)).toString()
                }.getOrDefault(sbn.packageName)
                val imp = runCatching {
                    val r = NotificationListenerService.Ranking()
                    if (ranking != null && ranking.getRanking(sbn.key, r)) r.importance else 0
                }.getOrDefault(0)
                YanisNotif(
                    sbn.key, sbn.packageName, label.uppercase(), title, text, sbn.postTime,
                    persistent = !sbn.isClearable,
                    category = sbn.notification?.category.orEmpty(), importance = imp,
                    summary = ((sbn.notification?.flags ?: 0) and Notification.FLAG_GROUP_SUMMARY) != 0
                )
            }
            .sortedByDescending { it.postedAt }
        Repo.comms.value = list.filter { Comms.isReal(it.pkg, it.category, it.persistent, it.summary) }
        Repo.notifications.value = list.take(12)
    }

    object Repo {
        val notifications = MutableStateFlow<List<YanisNotif>>(emptyList())
        val stream: StateFlow<List<YanisNotif>> = notifications

        /** Seulement les messages, mails et appels, pour l'écran d'entrée et l'accueil. */
        val comms = MutableStateFlow<List<YanisNotif>>(emptyList())

        /**
         * Liste filtrée : si l'utilisateur a limité la surveillance à certaines
         * applications, seules celles-là sont rendues (et donc lues à voix haute).
         */
        fun visible(context: Context): List<YanisNotif> {
            val allowed = NotifPrefs.allowedPackages(context)
            val list = notifications.value
            if (allowed.isEmpty()) return list
            return list.filter { allowed.contains(it.pkg) }
        }
    }

    companion object {
        /** Instance vivante du service, nécessaire pour agir sur les notifications. */
        @Volatile
        var instance: YanisNotificationService? = null
            private set

        /** Efface toutes les notifications effaçables. Renvoie le nombre réellement effacé. */
        fun clearAll(context: Context, onlyPackage: String? = null): Int {
            val svc = instance ?: return -1
            val targets = runCatching { svc.activeNotifications }.getOrNull().orEmpty()
                .filter { it.isClearable }
                .filter { onlyPackage == null || it.packageName == onlyPackage }
            var done = 0
            for (sbn in targets) {
                if (runCatching { svc.cancelNotification(sbn.key) }.isSuccess) done++
            }
            return done
        }

        /**
         * Répond à une notification par le texte fourni.
         *
         * Fonctionne uniquement si la notification déclare une réponse directe
         * (RemoteInput) — c'est le cas de la plupart des applications de
         * messagerie. Sinon on le dit franchement, on ne fait pas semblant.
         */
        fun reply(context: Context, who: String, text: String): Pair<Boolean, String> {
            val svc = instance ?: return false to "Le service de notifications n'est pas actif."
            val all = runCatching { svc.activeNotifications }.getOrNull().orEmpty()
            val needle = who.trim().lowercase()
            val candidates = all.filter { sbn ->
                val ex = sbn.notification?.extras ?: return@filter false
                val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
                val conv = ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString().orEmpty()
                val label = runCatching {
                    svc.packageManager.getApplicationLabel(
                        svc.packageManager.getApplicationInfo(sbn.packageName, 0)
                    ).toString()
                }.getOrDefault(sbn.packageName)
                listOf(title, conv, label).any { it.lowercase().contains(needle) } ||
                        needle.isBlank()
            }
            if (candidates.isEmpty()) {
                return false to "Aucune notification de « $who » pour l'instant."
            }
            for (sbn in candidates) {
                val actions = sbn.notification?.actions.orEmpty()
                for (action in actions) {
                    val inputs = action.remoteInputs ?: continue
                    val input = inputs.firstOrNull { it.allowFreeFormInput }
                        ?: inputs.firstOrNull()
                        ?: continue
                    val intent = Intent()
                    val bundle = Bundle().apply { putCharSequence(input.resultKey, text) }
                    RemoteInput.addResultsToIntent(arrayOf(input), intent, bundle)
                    val sent = runCatching {
                        action.actionIntent.send(svc, 0, intent)
                        true
                    }.getOrDefault(false)
                    if (sent) return true to "Réponse envoyée à « $who »."
                }
            }
            return false to "« $who » n'accepte pas de réponse directe depuis YANIS."
        }
    }
}

/**
 * Préférences du panneau COMMS.
 *
 * v52 : possibilité de restreindre la surveillance à certaines applications.
 * Choix volontairement simple : une liste de paquets autorisés, vide = tout.
 */
object NotifPrefs {
    private const val PREFS = "yanis_notifs"
    private const val KEY_ALLOWED = "allowed"
    private const val KEY_PERSISTENT = "persistent"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Liste des paquets surveillés (vide = tous). */
    fun allowedPackages(ctx: Context): Set<String> =
        prefs(ctx).getStringSet(KEY_ALLOWED, emptySet()) ?: emptySet()

    fun setAllowedPackages(ctx: Context, packages: Set<String>) {
        prefs(ctx).edit().putStringSet(KEY_ALLOWED, packages).apply()
    }

    /** Lire aussi les notifications persistantes (activé par défaut depuis v52). */
    fun showPersistent(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_PERSISTENT, true)

    fun setShowPersistent(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_PERSISTENT, on).apply()
    }
}

object NotificationAccess {
    fun isGranted(ctx: Context): Boolean {
        val cn = ComponentName(ctx, YanisNotificationService::class.java)
        val flat = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners")
        return flat?.contains(cn.flattenToString()) == true || flat?.contains(ctx.packageName) == true
    }

    fun requestIntent(): Intent =
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

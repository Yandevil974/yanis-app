package com.yanis.arc

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent

/**
 * Administrateur de l'appareil — UNIQUEMENT pour verrouiller l'écran à la voix.
 *
 * Aucune autre capacité n'est demandée : pas d'effacement, pas de mot de passe,
 * pas de politique d'entreprise. L'utilisateur peut révoquer cette autorisation
 * à tout moment dans Paramètres > Sécurité > Administrateurs de l'appareil.
 */
class YanisDeviceAdmin : DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        context.getSharedPreferences("yanis", Context.MODE_PRIVATE)
            .edit().putBoolean("admin_enabled", true).apply()
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        context.getSharedPreferences("yanis", Context.MODE_PRIVATE)
            .edit().putBoolean("admin_enabled", false).apply()
    }
}

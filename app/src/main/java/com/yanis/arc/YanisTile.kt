package com.yanis.arc

import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi

/**
 * TUILE « YANIS » dans le panneau de réglages rapides.
 *
 * Un balayage depuis le haut, un appui : YANIS s'ouvre directement en écoute,
 * sans passer par l'écran d'accueil. Aucune autorisation supplémentaire.
 *
 * Si l'activité est déjà ouverte, on la ramène au premier plan et la demande
 * d'écoute est posée dans [YanisQuickAccess], lue par MainActivity.
 */
@RequiresApi(Build.VERSION_CODES.N)
class YanisTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = "YANIS"
            subtitle = "Parler"
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        YanisQuickAccess.voiceRequested = true
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra("yanis_voice", true)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(
                android.app.PendingIntent.getActivity(
                    this, 0, intent,
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or
                            android.app.PendingIntent.FLAG_IMMUTABLE
                )
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}

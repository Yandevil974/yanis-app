package com.yanis.arc.ui.hud

import android.content.res.Resources
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.imageResource
import com.yanis.arc.R

/** Photo du réacteur, partagée par l'écran d'entrée et la conversation : décodée une fois, hors de l'affichage si possible. */
object ReactorPhoto {
    @Volatile private var image: ImageBitmap? = null
    fun get(res: Resources): ImageBitmap = image ?: synchronized(this) {
        image ?: ImageBitmap.imageResource(res, R.drawable.reactor_mark6_bg).also { it.prepareToDraw(); image = it }
    }
    fun preload(res: Resources) { if (image == null) Thread { runCatching { get(res) } }.start() }
}

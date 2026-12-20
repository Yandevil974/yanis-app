package com.yanis.arc.ui.hud

/** Facteurs de réduction pour afficher une vidéo entière dans une vue donnée. */
internal object HologramVideoSizing {
    fun fit(viewWidth: Int, viewHeight: Int, videoWidth: Int, videoHeight: Int): Pair<Float, Float> {
        if (viewWidth <= 0 || viewHeight <= 0 || videoWidth <= 0 || videoHeight <= 0) return 1f to 1f
        val viewRatio = viewWidth.toFloat() / viewHeight
        val videoRatio = videoWidth.toFloat() / videoHeight
        return (if (viewRatio > videoRatio) videoRatio / viewRatio else 1f) to
            (if (viewRatio < videoRatio) viewRatio / videoRatio else 1f)
    }
}

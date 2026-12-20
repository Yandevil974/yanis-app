package com.yanis.arc.ui.hud

/** L'armure et ses zones tactiles gardent le même repère pendant le mouvement. */
internal object HologramIdleMotion {
    data class Pose(val scaleX: Float, val scaleY: Float, val riseDp: Float, val coreAlpha: Float)

    data class Point(val x: Float, val y: Float)

    /** Le point du cœur dans l'image source est projeté dans ContentScale.Fit. */
    fun corePosition(viewWidth: Float, viewHeight: Float, imageWidth: Float, imageHeight: Float): Point {
        if (viewWidth <= 0f || viewHeight <= 0f || imageWidth <= 0f || imageHeight <= 0f) return Point(0f, 0f)
        val scale = minOf(viewWidth / imageWidth, viewHeight / imageHeight)
        val width = imageWidth * scale
        val height = imageHeight * scale
        return Point((viewWidth - width) / 2f + width * 0.445f,
                     (viewHeight - height) / 2f + height * 0.284f)
    }

    fun pose(breath: Float, drift: Float): Pose {
        val b = breath.coerceIn(0f, 1f)
        val f = drift.coerceIn(-1f, 1f)
        return Pose(
            scaleX = 1f + 0.018f * b,
            scaleY = 1f + 0.022f * b,
            riseDp = 6f * f,
            coreAlpha = 0.14f + 0.28f * b
        )
    }
}

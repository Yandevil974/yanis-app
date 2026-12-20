package com.yanis.arc.ar

import kotlin.math.abs
import kotlin.math.sqrt

/** Calculs purs (sans Android) pour poser l'hologramme à l'écran à partir des matrices ARCore (colonnes d'abord). */
object ArMath {
    data class Screen(val x: Float, val y: Float, val depth: Float)

    /** Produit M(4x4, colonnes d'abord) × v(4). */
    fun mulMV(m: FloatArray, v: FloatArray): FloatArray = FloatArray(4) { r ->
        m[r] * v[0] + m[4 + r] * v[1] + m[8 + r] * v[2] + m[12 + r] * v[3]
    }

    /** Point du monde → pixels de l'écran ; null s'il est derrière la caméra. */
    fun project(projection: FloatArray, view: FloatArray, wx: Float, wy: Float, wz: Float, width: Int, height: Int): Screen? {
        val eye = mulMV(view, floatArrayOf(wx, wy, wz, 1f))
        val clip = mulMV(projection, eye)
        if (clip[3] <= 1e-4f) return null
        val nx = clip[0] / clip[3]
        val ny = clip[1] / clip[3]
        return Screen((nx * 0.5f + 0.5f) * width, (1f - (ny * 0.5f + 0.5f)) * height, clip[3])
    }

    /** Taille à l'écran d'une figure de [heightMeters] posée en (wx,wy,wz) : pied et tête projetés. */
    data class Figure(val centerX: Float, val bottomY: Float, val heightPx: Float, val distance: Float)

    fun figure(projection: FloatArray, view: FloatArray, wx: Float, wy: Float, wz: Float, heightMeters: Float, width: Int, height: Int): Figure? {
        val foot = project(projection, view, wx, wy, wz, width, height) ?: return null
        val head = project(projection, view, wx, wy + heightMeters, wz, width, height) ?: return null
        val h = abs(foot.y - head.y)
        if (h < 4f || h > height * 3f) return null
        return Figure(foot.x, foot.y, h, foot.depth)
    }

    fun distance(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float): Float {
        val dx = ax - bx; val dy = ay - by; val dz = az - bz
        return sqrt(dx * dx + dy * dy + dz * dz)
    }
}

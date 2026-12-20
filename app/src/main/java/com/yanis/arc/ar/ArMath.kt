package com.yanis.arc.ar

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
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

    private const val PI_F = Math.PI.toFloat()

    /** Point 3D du monde (mètres). */
    data class P3(val x: Float, val y: Float, val z: Float)

    /** Différence d'angles a - b ramenée entre -π et π. */
    fun angleDiff(a: Float, b: Float): Float {
        var d = (a - b) % (2f * PI_F)
        if (d > PI_F) d -= 2f * PI_F
        if (d < -PI_F) d += 2f * PI_F
        return d
    }

    /** Direction (horizontale) de la caméra vue depuis l'ancre, en radians. */
    fun bearing(camX: Float, camZ: Float, anchorX: Float, anchorZ: Float): Float = atan2(camX - anchorX, camZ - anchorZ)

    /** Rapproche doucement [current] de [target] (constante de temps [tau] secondes), par le chemin le plus court. */
    fun easeAngle(current: Float, target: Float, dtSeconds: Float, tau: Float): Float {
        if (dtSeconds <= 0f || tau <= 0f) return current
        val k = 1f - exp(-dtSeconds / tau)
        return current + angleDiff(target, current) * k
    }

    /** Largeur apparente d'une figure plate qui tourne de [diff] radians : jamais moins de 30 %. */
    fun turnScale(diff: Float): Float = max(0.3f, cos(diff))

    /** Vrai si l'angle de la charnière (0 = fermé, 180 = à plat) correspond à un Fold à moitié plié. */
    fun isFlex(angleDeg: Float): Boolean = angleDeg in 50f..150f

    /** Direction « droite » de la caméra dans le plan horizontal, normalisée (par défaut vers +x). */
    fun horizontalRight(xAxisX: Float, xAxisZ: Float): Pair<Float, Float> {
        val n = sqrt(xAxisX * xAxisX + xAxisZ * xAxisZ)
        return if (n < 1e-4f) Pair(1f, 0f) else Pair(xAxisX / n, xAxisZ / n)
    }

    /** Position dans le monde du panneau [index] (0 gauche, 1 droite, 2 au-dessus) autour de la figure posée en (ax,ay,az). */
    fun panelWorld(ax: Float, ay: Float, az: Float, rx: Float, rz: Float, index: Int): P3 = when (index) {
        0 -> P3(ax - rx * 0.40f, ay + 0.38f, az - rz * 0.40f)
        1 -> P3(ax + rx * 0.40f, ay + 0.38f, az + rz * 0.40f)
        else -> P3(ax, ay + 0.80f, az)
    }

    /** Points régulièrement espacés le long de a→b, sans les [margin] mètres de chaque bout. */
    fun segmentPoints(a: P3, b: P3, spacing: Float, margin: Float): List<P3> {
        val dx = b.x - a.x; val dy = b.y - a.y; val dz = b.z - a.z
        val len = sqrt(dx * dx + dy * dy + dz * dz)
        if (len < 1e-3f || spacing <= 0f) return emptyList()
        val usable = len - 2f * margin
        if (usable < 0f) return emptyList()
        val n = (usable / spacing).toInt() + 1
        return List(n) { i ->
            val t = (margin + i * spacing) / len
            P3(a.x + dx * t, a.y + dy * t, a.z + dz * t)
        }
    }

    /** Un objet réel (profondeur [sceneMm], 0 = inconnue) cache la figure si il est nettement plus proche qu'elle. */
    fun isOccluded(sceneMm: Int, figureMeters: Float, marginMm: Int = 150): Boolean =
        sceneMm > 0 && sceneMm < figureMeters * 1000f - marginMm

    /** Opacité de l'hologramme selon la lumière de la pièce (0 = noir, 1 = très claire) : un peu plus faible dans le noir. */
    fun glowAlpha(light: Float): Float = 0.70f + 0.30f * light.coerceIn(0f, 1f)

    /** Force de l'ombre au sol : plus marquée dans une pièce claire. */
    fun shadowAlpha(light: Float): Float = 0.15f + 0.35f * light.coerceIn(0f, 1f)

    fun guideLabel(step: Int, total: Int): String = "Étape ${step + 1} sur $total"
}

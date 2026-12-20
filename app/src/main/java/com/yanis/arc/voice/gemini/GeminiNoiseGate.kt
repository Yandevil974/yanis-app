package com.yanis.arc.voice.gemini

import kotlin.math.sqrt

/**
 * Environnement bruyant : pendant que Gemini parle, n'envoie le micro que pour un son nettement
 * plus fort que le bruit ambiant et qui dure. Sinon du silence part à la place ; le micro reste actif.
 * Hors lecture, tout passe. Aucun son n'est conservé au-delà de la fraction de seconde en attente.
 */
class GeminiNoiseGate {
    companion object {
        const val OPEN_CHUNKS = 4      // 160 ms de son fort avant d'ouvrir
        const val HANGOVER_CHUNKS = 20 // reste ouvert 800 ms après le dernier son fort
        const val MIN_THRESHOLD = 900.0
        const val MAX_THRESHOLD = 5000.0 // en lieu très bruyant, parler fort doit encore suffire
        const val FLOOR_RATIO = 3.0
    }

    private var floor = 0.0
    private val held = ArrayList<ByteArray>()
    private var openFor = 0

    val threshold: Double get() = (floor * FLOOR_RATIO).coerceIn(MIN_THRESHOLD, MAX_THRESHOLD)

    /** Renvoie les blocs à envoyer, dans l'ordre. `playing` : une réponse est en cours de lecture. */
    fun process(chunk: ByteArray, playing: Boolean): List<ByteArray> {
        val level = rms(chunk)
        if (!playing) {
            // Le bruit de fond descend vite et monte lentement, pour ne pas apprendre la parole.
            floor += (level - floor) * if (level < floor) 0.3 else 0.01
            val pending = held.toList()
            held.clear()
            openFor = 0
            return pending + chunk
        }
        val loud = level >= threshold
        if (openFor > 0) {
            openFor = if (loud) HANGOVER_CHUNKS else openFor - 1
            return listOf(chunk)
        }
        if (!loud) {
            // Un bruit bref est remplacé par du silence de même durée.
            val silent = List(held.size + 1) { ByteArray(chunk.size) }
            held.clear()
            return silent
        }
        held.add(chunk)
        if (held.size < OPEN_CHUNKS) return emptyList()
        // Vraie prise de parole : envoyer aussi son début.
        val start = held.toList()
        held.clear()
        openFor = HANGOVER_CHUNKS
        return start
    }

    private fun rms(pcm: ByteArray): Double {
        var sum = 0.0
        var i = 0
        while (i + 1 < pcm.size) {
            val sample = ((pcm[i + 1].toInt() shl 8) or (pcm[i].toInt() and 0xff)).toDouble()
            sum += sample * sample
            i += 2
        }
        return if (i == 0) 0.0 else sqrt(sum / (i / 2))
    }
}

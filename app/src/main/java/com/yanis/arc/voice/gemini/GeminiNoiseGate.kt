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
        const val LEARN_CHUNKS = 20 // 800 ms de voix pour mesurer l'écho
        const val ECHO_RATIO = 1.6
        const val ECHO_MAX = 16_000.0
        const val ECHO_OPEN_CHUNKS = 6 // sur enceinte, 240 ms de voix avant de couper YANIS
    }

    private var floor = 0.0
    private val held = ArrayList<ByteArray>()
    private var openFor = 0

    /** Son sur une enceinte sans micro : le téléphone entend YANIS et ne sait pas l'effacer. Il faut parler nettement plus fort que cet écho. */
    @Volatile var echoPath = false
        set(value) { field = value; echo = 0.0; learning = LEARN_CHUNKS }
    private var echo = 0.0
    private var learning = LEARN_CHUNKS
    private var quiet = 0

    val threshold: Double get() = (floor * FLOOR_RATIO).coerceIn(MIN_THRESHOLD, MAX_THRESHOLD)

    /** Renvoie les blocs à envoyer, dans l'ordre. `playing` : une réponse est en cours de lecture. */
    fun process(chunk: ByteArray, playing: Boolean, waiting: Boolean = false): List<ByteArray> {
        val level = rms(chunk)
        // Une annonce part dans un instant : un bruit de salle ne doit pas la couper avant son premier mot. Une vraie voix passe.
        if (!playing && waiting) { quiet++; return pass(chunk, level >= threshold, OPEN_CHUNKS) }
        // Sur enceinte, l'écho est remesuré au début de chaque nouvelle réponse (après une vraie pause).
        if (echoPath && playing && quiet >= 50) learning = maxOf(learning, LEARN_CHUNKS / 2)
        quiet = if (playing) 0 else quiet + 1
        if (!playing) {
            // Le bruit de fond descend vite et monte lentement, pour ne pas apprendre la parole.
            floor += (level - floor) * if (level < floor) 0.3 else 0.01
            val pending = held.toList()
            held.clear()
            openFor = 0
            return pending + chunk
        }
        var limit = threshold
        if (echoPath && openFor == 0) {
            limit = maxOf(limit, (echo * ECHO_RATIO).coerceAtMost(ECHO_MAX))
            if (learning > 0 || level < limit) echo = maxOf(level, echo * 0.998)
            if (learning > 0) { learning--; limit = Double.MAX_VALUE }
        }
        return pass(chunk, level >= limit, if (echoPath) ECHO_OPEN_CHUNKS else OPEN_CHUNKS)
    }

    private fun pass(chunk: ByteArray, loud: Boolean, open: Int): List<ByteArray> {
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
        if (held.size < open) return emptyList()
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

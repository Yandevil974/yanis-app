package com.yanis.arc.voice.gemini

/**
 * Effet « voix Jarvis » : la voix est doublée de trois très courts retards (14, 58 et 150 ms), sans retour,
 * donc sans risque d'emballement. PCM 16 bits little-endian mono. L'état (mémoire des derniers échantillons)
 * passe d'un morceau au suivant ; reset() à chaque interruption pour ne pas rejouer l'écho d'une phrase coupée.
 */
class JarvisEcho(sampleRate: Int = 24_000) {
    private val taps = intArrayOf(sampleRate * 14 / 1000, sampleRate * 58 / 1000, sampleRate * 150 / 1000)
    private val gains = floatArrayOf(0.30f, 0.20f, 0.12f)
    private val size = taps.max() + 1
    private val history = ShortArray(size)
    private var pos = 0

    fun reset() { history.fill(0); pos = 0 }

    /** Transforme le morceau sur place et le renvoie. Un morceau de taille impaire est laissé tel quel. */
    fun process(pcm: ByteArray): ByteArray {
        if (pcm.size % 2 != 0) return pcm
        var i = 0
        while (i < pcm.size) {
            val dry = ((pcm[i + 1].toInt() shl 8) or (pcm[i].toInt() and 0xFF)).toShort()
            var acc = dry * 0.82f
            for (t in taps.indices) acc += history[(pos - taps[t] + size) % size] * gains[t]
            history[pos] = dry
            pos = (pos + 1) % size
            val out = acc.toInt().coerceIn(-32768, 32767)
            pcm[i] = (out and 0xFF).toByte()
            pcm[i + 1] = ((out shr 8) and 0xFF).toByte()
            i += 2
        }
        return pcm
    }
}

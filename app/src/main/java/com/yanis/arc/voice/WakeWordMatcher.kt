package com.yanis.arc.voice

import java.text.Normalizer
import java.util.Locale

/**
 * Détection du mot d'activation « Yanis » dans une transcription.
 *
 * Le service de reconnaissance vocale du téléphone n'est pas parfait sur un
 * prénom : il écrit tour à tour « Yanis », « Yannis », « Yannick », « Yanice »…
 * et, à voix basse, il découpe parfois en « y a nis ».
 *
 * Trois niveaux de sensibilité (v57) — le niveau LARGE est le défaut, parce que
 * « il faut crier » était le vrai problème vécu sur l'appareil :
 *   0 STRICTE : variantes connues uniquement.
 *   1 NORMALE : variantes + une lettre d'écart.
 *   2 LARGE   : variantes + deux lettres d'écart sur les mots longs,
 *               et les découpages « y a nis » / « il y a nis ».
 *
 * Aucun modèle n'est téléchargé, aucune donnée n'est envoyée : c'est du texte
 * déjà transcrit par le moteur du téléphone qui est comparé localement.
 */
object WakeWordMatcher {

    const val STRICT = 0
    const val NORMAL = 1
    const val LARGE = 2

    /** Formes réellement produites par les moteurs français. */
    private val variants = listOf(
        "yanis", "yannis", "yani", "yannick", "yanice", "yanisse", "yannisse",
        "ianis", "iannis", "janis", "janice", "illianis", "yann", "yaniss",
        "yannys", "yannik", "yanix", "yansi", "yans", "yanais", "yanique",
        "yannique", "yannysse", "ianys", "yiannis", "yianis"
    )

    /**
     * Première lettre plausible d'une déformation de « Yanis ». Une tolérance
     * trop large sans ce garde-fou déclencherait YANIS sur des mots courants
     * (« avis », « anis », « Denis »…).
     */
    private const val PLAUSIBLE_INITIALS = "yij"

    fun normalize(input: String): String {
        val noAccents = Normalizer.normalize(input, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
        return noAccents.lowercase(Locale.FRENCH)
            .replace("’", "'")
            .replace(Regex("[^a-z0-9' ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /** Vrai si la phrase contient le mot d'activation. */
    fun contains(text: String, level: Int = LARGE): Boolean = indexOfWake(text, level) >= 0

    /**
     * Position du mot d'activation dans le texte normalisé,
     * ou -1 s'il est absent.
     */
    fun indexOfWake(text: String, level: Int = LARGE): Int {
        val tokens = tokens(text, level)
        var cursor = 0
        for (t in tokens) {
            if (t.matches) return cursor
            cursor += t.raw.length + 1
        }
        return -1
    }

    /**
     * Ce que l'utilisateur a dit APRÈS le mot d'activation
     * (« Yanis ouvre YouTube » -> « ouvre YouTube »).
     * Chaîne vide si la phrase s'arrête au prénom.
     */
    fun commandAfterWake(text: String, level: Int = LARGE): String {
        val tokens = tokens(text, level)
        val idx = tokens.indexOfFirst { it.matches }
        if (idx < 0) return ""
        return tokens.drop(idx + 1).joinToString(" ") { it.raw }.trim()
    }

    /** Un mot (ou un groupe de mots fusionnés) et son verdict. */
    private class Token(val raw: String, val matches: Boolean)

    /**
     * Découpe en mots, puis tente les fusions de mots courts : les moteurs
     * rendent souvent « y a nis » ou « il y a nis » pour un prénom prononcé
     * doucement. La fusion n'est tentée que sur des fragments de 1 à 3 lettres,
     * ce qui évite de recoller des phrases entières.
     */
    private fun tokens(text: String, level: Int): List<Token> {
        val n = normalize(text)
        if (n.isEmpty()) return emptyList()
        val words = n.split(' ').map { it.trim('\'') }.filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()

        val out = ArrayList<Token>(words.size)
        var i = 0
        while (i < words.size) {
            val w = words[i]
            out.add(Token(w, matches(w, level)))
            // Fusions : 2 ou 3 fragments courts collés.
            if (level >= LARGE && w.length <= 3) {
                var merged = w
                var j = i + 1
                var taken = 1
                while (j < words.size && words[j].length <= 3 && taken < 3) {
                    merged += words[j]
                    taken++
                    if (matches(merged, level)) out.add(Token(merged, true))
                    j++
                }
            }
            i++
        }
        return out
    }

    private fun matches(word: String, level: Int): Boolean {
        if (word.length < 4) return false
        if (variants.contains(word)) return true
        if (level <= STRICT) return false

        // Garde-fou : une déformation du prénom commence par y, i ou j.
        if (PLAUSIBLE_INITIALS.indexOf(word[0]) < 0) return false

        val maxDistance = if (level >= LARGE && word.length >= 6) 2 else 1
        for (v in variants) {
            if (kotlin.math.abs(v.length - word.length) > maxDistance) continue
            if (editDistanceAtMost(v, word, maxDistance)) return true
        }
        return false
    }

    /** Distance d'édition <= max (substitution, insertion ou suppression). */
    private fun editDistanceAtMost(a: String, b: String, max: Int): Boolean {
        if (a == b) return true
        if (kotlin.math.abs(a.length - b.length) > max) return false
        var i = 0
        var j = 0
        var diff = 0
        while (i < a.length && j < b.length) {
            if (a[i] == b[j]) {
                i++
                j++
            } else {
                diff++
                if (diff > max) return false
                if (a.length > b.length) i++
                else if (b.length > a.length) j++
                else {
                    i++
                    j++
                }
            }
        }
        return true
    }
}

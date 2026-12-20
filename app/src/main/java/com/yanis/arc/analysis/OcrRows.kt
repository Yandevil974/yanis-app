package com.yanis.arc.analysis

/** Un morceau de texte lu sur la photo, avec sa position (pixels). */
data class OcrPiece(val text: String, val left: Int, val top: Int, val bottom: Int)

/**
 * Une lecture de tableau donne souvent chaque case comme un morceau séparé : on remet ensemble
 * les morceaux qui sont sur la même ligne (même hauteur), de gauche à droite.
 */
object OcrRows {
    fun group(pieces: List<OcrPiece>): List<String> {
        val ordered = pieces.filter { it.text.isNotBlank() }.sortedWith(compareBy({ (it.top + it.bottom) / 2 }, { it.left }))
        val rows = ArrayList<MutableList<OcrPiece>>()
        for (p in ordered) {
            val cy = (p.top + p.bottom) / 2
            val last = rows.lastOrNull()
            val sameRow = last != null && run {
                val lt = last.minOf { it.top }; val lb = last.maxOf { it.bottom }
                val tolerance = (lb - lt) / 2
                cy in (lt - tolerance)..(lb + tolerance)
            }
            if (sameRow) last!!.add(p) else rows.add(mutableListOf(p))
        }
        return rows.map { row -> row.sortedBy { it.left }.joinToString(" ") { it.text.trim() } }
    }
}

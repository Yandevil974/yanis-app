package com.yanis.arc.analysis

/** Un morceau de texte lu sur la photo, avec sa position (pixels). */
data class OcrPiece(val text: String, val left: Int, val top: Int, val bottom: Int, val right: Int = left)

/** Une ligne de tableau remise ensemble, avec le rectangle qu'elle occupe sur l'image. */
data class OcrRow(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int)

/**
 * Une lecture de tableau donne souvent chaque case comme un morceau séparé : on remet ensemble
 * les morceaux qui sont sur la même ligne (même hauteur), de gauche à droite.
 */
object OcrRows {
    fun groupRows(pieces: List<OcrPiece>): List<OcrRow> {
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
        return rows.map { row ->
            val sorted = row.sortedBy { it.left }
            OcrRow(
                sorted.joinToString(" ") { it.text.trim() },
                sorted.minOf { it.left }, row.minOf { it.top }, sorted.maxOf { maxOf(it.right, it.left) }, row.maxOf { it.bottom }
            )
        }
    }

    fun group(pieces: List<OcrPiece>): List<String> = groupRows(pieces).map { it.text }
}

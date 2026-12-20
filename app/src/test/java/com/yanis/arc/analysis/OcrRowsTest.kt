package com.yanis.arc.analysis

import org.junit.Assert.assertEquals
import org.junit.Test

class OcrRowsTest {
    @Test fun cellsOnTheSameLineAreJoinedLeftToRight() {
        val pieces = listOf(
            OcrPiece("2,45", 300, 100, 130), OcrPiece("3", 10, 102, 128), OcrPiece("Enfant C", 60, 99, 131),
            OcrPiece("1,80", 300, 40, 70), OcrPiece("1", 10, 42, 68), OcrPiece("Enfant A", 60, 41, 69)
        )
        assertEquals(listOf("1 Enfant A 1,80", "3 Enfant C 2,45"), OcrRows.group(pieces))
    }

    @Test fun blankPiecesAreDropped() {
        assertEquals(listOf("a"), OcrRows.group(listOf(OcrPiece("  ", 0, 0, 10), OcrPiece("a", 0, 0, 10))))
    }
}

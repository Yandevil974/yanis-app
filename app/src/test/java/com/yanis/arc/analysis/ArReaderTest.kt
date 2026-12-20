package com.yanis.arc.analysis

import org.junit.Assert.*
import org.junit.Test

class ArReaderTest {
    private fun row(text: String, top: Int) = OcrRow(text, 10, top, 300, top + 30)

    @Test fun tagsMarkMaxMinAndUnreadable() {
        val rows = listOf(row("Saut", 0), row("1 Enfant A 1,80", 40), row("2 Enfant B 2,45", 80), row("3 Enfant C ?", 120), row("4 Enfant D 2,10", 160))
        val r = ArReader.build(rows, emptyList())
        assertEquals(3, r.analysis.readings.size)
        val max = r.tags.first { it.kind == TagKind.MAX }
        assertEquals(80, max.row.top)
        assertTrue(max.label.startsWith("2,45"))
        assertEquals(40, r.tags.first { it.kind == TagKind.MIN }.row.top)
        assertEquals(120, r.tags.first { it.kind == TagKind.UNREADABLE }.row.top)
    }

    @Test fun singleValueIsNotMarkedMaxOrMin() {
        val r = ArReader.build(listOf(row("Enfant A 3,5", 0)), emptyList())
        assertEquals(TagKind.NORMAL, r.tags.single().kind)
    }

    @Test fun emptyReadIsEmpty() {
        assertTrue(ArReader.build(emptyList(), emptyList()).isEmpty)
        assertFalse(ArReader.build(emptyList(), listOf(BarcodeHit("x", 0, 0, 1, 1))).isEmpty)
    }

    @Test fun groupRowsKeepsTheBox() {
        val rows = OcrRows.groupRows(listOf(OcrPiece("A", 10, 0, 30, 40), OcrPiece("1,5", 200, 2, 28, 260)))
        assertEquals(1, rows.size)
        assertEquals("A 1,5", rows[0].text)
        assertEquals(10, rows[0].left); assertEquals(260, rows[0].right)
        assertEquals(0, rows[0].top); assertEquals(30, rows[0].bottom)
    }
}

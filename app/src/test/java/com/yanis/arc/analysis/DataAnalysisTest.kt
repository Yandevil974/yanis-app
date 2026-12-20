package com.yanis.arc.analysis

import org.junit.Assert.*
import org.junit.Test

class DataAnalysisTest {
    @Test fun parsesTableLinesWithIndexAndFrenchDecimals() {
        val p = DataAnalysis.parseLines(listOf("Ligne Enfant Saut", "1 Enfant A 1,80", "2 Enfant B 2,10", "3 Enfant C 2,45"))
        assertEquals(3, p.readings.size)
        assertEquals(1.80, p.readings[0].value, 1e-9)
        assertEquals("ligne 2", p.readings[0].source)
        assertEquals("Enfant A", p.readings[0].label)
        assertEquals(2.45, p.readings[2].value, 1e-9)
    }

    @Test fun unreadableLinesAreNeverCounted() {
        val p = DataAnalysis.parseLines(listOf("Saut", "1 Enfant A 1,80", "2 Enfant B ?", "3 Enfant C illisible", "4 Enfant D 2,00"))
        assertEquals(2, p.readings.size)
        assertEquals(2, p.unreadable.size)
        val a = DataAnalysis.analyze(p.readings, p.unreadable)
        assertEquals(1.90, a.stats!!.mean, 1e-9)
        assertTrue(a.notes.any { it.contains("illisible") })
    }

    @Test fun dateLinesAndHeadersAreIgnored() {
        val p = DataAnalysis.parseLines(listOf("Séance du 12/03", "Nom Valeur", "Enfant A 3,5"))
        assertEquals(1, p.readings.size)
        assertEquals(3.5, p.readings[0].value, 1e-9)
    }

    @Test fun statsAndSources() {
        val r = listOf(Reading("a", 2.0, "ligne 1"), Reading("b", 4.0, "ligne 2"), Reading("c", 9.0, "ligne 3"))
        val s = DataAnalysis.analyze(r).stats!!
        assertEquals(5.0, s.mean, 1e-9)
        assertEquals(4.0, s.median, 1e-9)
        assertEquals(9.0, s.max, 1e-9); assertEquals("ligne 3", s.maxSource)
        assertEquals(2.0, s.min, 1e-9); assertEquals("ligne 1", s.minSource)
    }

    @Test fun photoTableNeverClaimsAProgression() {
        val r = (1..6).map { Reading("x", it.toDouble(), "ligne $it") }
        val a = DataAnalysis.analyze(r, ordered = false)
        assertNull(a.trend)
        assertTrue(a.notes.any { it.contains("chronologie") })
    }

    @Test fun tooFewPointsSaysItCannotConclude() {
        val r = listOf(Reading("s1", 1.0, "a"), Reading("s2", 2.0, "b"), Reading("s3", 3.0, "c"))
        val a = DataAnalysis.analyze(r, ordered = true)
        assertNull(a.trend)
        assertTrue(a.notes.any { it.contains("au moins 4") })
    }

    @Test fun clearRiseIsDetected() {
        val r = listOf(1.0, 1.1, 1.0, 1.1, 2.0, 2.1, 2.0, 2.1).mapIndexed { i, v -> Reading("s$i", v, "r$i") }
        val t = DataAnalysis.analyze(r, ordered = true).trend!!
        assertEquals(TrendDirection.UP, t.direction)
    }

    @Test fun noisyDataIsFlat() {
        val r = listOf(1.0, 2.0, 1.5, 1.6, 1.4, 2.0, 1.2, 1.9).mapIndexed { i, v -> Reading("s$i", v, "r$i") }
        assertEquals(TrendDirection.FLAT, DataAnalysis.analyze(r, ordered = true).trend!!.direction)
    }

    @Test fun emptyInputSaysNothingWasRead() {
        val a = DataAnalysis.analyze(emptyList())
        assertNull(a.stats)
        assertTrue(a.notes.single().contains("aucune valeur"))
    }

    @Test fun farOutlierIsFlagged() {
        val r = listOf(2.0, 2.1, 1.9, 2.0, 2.05, 1.95, 2.0, 20.0).mapIndexed { i, v -> Reading("s$i", v, "ligne $i") }
        assertTrue(DataAnalysis.analyze(r).notes.any { it.contains("très éloignée") })
    }

    @Test fun frenchFormat() {
        assertEquals("2,12", DataAnalysis.fmt(2.1234))
        assertEquals("3", DataAnalysis.fmt(3.0))
        assertEquals("2,5", DataAnalysis.fmt(2.5))
    }

    @Test fun spokenTextKeepsLimits() {
        val r = listOf(Reading("a", 2.0, "ligne 1"))
        val txt = DataAnalysis.spoken("Test", "m", DataAnalysis.analyze(r))
        assertTrue(txt.contains("moyenne 2 m"))
        assertTrue(txt.contains("Une seule valeur"))
    }
}

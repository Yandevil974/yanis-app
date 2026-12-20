package com.yanis.arc.analysis

import org.junit.Assert.*
import org.junit.Test

class HandisportSeriesTest {
    private val json = """{"ok":true,"athletes":[{"id":"a1","name":"Sportif Un","disciplines":[
        {"key":"vortex","name":"Lancer de Vortex","unit":"m","dir":"up","points":[{"valeur":10.5,"date":"2026-01-10"},{"valeur":11,"date":"2026-01-17"}]},
        {"key":"sprint","name":"Sprint","unit":"s","dir":"down","points":[{"valeur":9.1,"date":""}]}]}]}"""

    @Test fun parsesAthletesAndDisciplines() {
        val l = HandisportSeries.parse(json)!!
        assertEquals(1, l.size)
        assertEquals(2, l[0].disciplines.size)
        assertTrue(l[0].disciplines[0].higherIsBetter)
        assertFalse(l[0].disciplines[1].higherIsBetter)
        assertEquals(2, l[0].disciplines[0].points.size)
    }

    @Test fun readingsKeepOrderAndDateSource() {
        val d = HandisportSeries.parse(json)!![0].disciplines[0]
        val r = HandisportSeries.readings(d)
        assertEquals("Séance 1", r[0].label)
        assertTrue(r[0].source.contains("2026-01-10"))
    }

    @Test fun missingDateFallsBackToIndex() {
        val d = HandisportSeries.parse(json)!![0].disciplines[1]
        assertEquals("relevé 1", HandisportSeries.readings(d)[0].source)
    }

    @Test fun garbageIsNull() {
        assertNull(HandisportSeries.parse("pas du json"))
        assertNull(HandisportSeries.parse("""{"ok":true}"""))
    }
}

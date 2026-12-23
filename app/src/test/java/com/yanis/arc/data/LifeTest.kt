package com.yanis.arc.data

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class LifeTest {
    private val today = LocalDate.of(2026, 12, 23)
    private val tyres = Life.Item(LocalDate.of(2026, 9, 2), "Changé les pneus de la voiture")
    private val old = Life.Item(LocalDate.of(2024, 5, 1), "Pneu avant changé")

    @Test fun findsTheLatestFirst() {
        assertEquals(listOf(tyres, old), Life.find("mon dernier pneu", listOf(old, Life.Item(today, "Dentiste"), tyres)))
        assertTrue(Life.find("le vaccin", listOf(tyres)).isEmpty()); assertTrue(Life.find("mon dernier", listOf(tyres)).isEmpty())
    }
    @Test fun datesAreSpokenAndChecked() {
        assertEquals("il y a 3 mois", Life.ago(tyres.day, today)); assertEquals("hier", Life.ago(today.minusDays(1), today)); assertEquals("il y a 2 ans", Life.ago(old.day, today))
        assertEquals(today.minusDays(3), Life.day("", 3, today)); assertEquals(LocalDate.of(2026, 1, 5), Life.day("2026-01-05", 0, today)); assertNull(Life.day("hier", 0, today))
        assertEquals(listOf(tyres, old), Life.parse(Life.toJson(listOf(tyres, old))))
    }
}

package com.yanis.arc.data

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MonthPointTest {
    @Test fun onlyTheFirstSundayOfTheMonth() {
        assertTrue(MonthPoint.due(LocalDate.of(2027, 1, 3)))
        assertFalse(MonthPoint.due(LocalDate.of(2027, 1, 10)))
        assertFalse(MonthPoint.due(LocalDate.of(2027, 1, 4)))
    }

    @Test fun comparisonNeverInventsAValue() {
        assertEquals("Depuis le relevé précédent : Squat : +2,5 kg.", MonthPoint.compare(mapOf("Squat" to 100.0), mapOf("Squat" to 102.5, "Banc" to 80.0)))
        assertEquals("Pas encore de relevé d'un mois précédent à comparer.", MonthPoint.compare(emptyMap(), mapOf("Squat" to 100.0)))
    }
}

package com.yanis.arc.data

import com.yanis.arc.control.WeeklyReview
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class WeekStatsTest {
    private val today = LocalDate.of(2026, 12, 23)
    @Test fun countsOnlyTheLastSevenDays() {
        var m = WeekStats.add(emptyMap(), WeekStats.key(today.minusDays(9), "CUT", "x"), 0, today.minusDays(9))
        repeat(3) { m = WeekStats.add(m, WeekStats.key(today, "TOOL_FAIL", "web_search"), 0, today) }
        m = WeekStats.add(m, WeekStats.key(today, "AUDIO_GAP", "la connexion"), 900, today); m = WeekStats.add(m, WeekStats.key(today, "START", ""), 0, today)
        assertEquals(4, WeekStats.problems(m))
        val s = WeekStats.summary(m)
        assertTrue(s.contains("TOOL_FAIL web_search : 3 fois")); assertTrue(s.contains("900 ms")); assertTrue(s.contains("Conversations : 1")); assertFalse(s.contains("CUT"))
        assertEquals(m, WeekStats.parse(WeekStats.toJson(m)))
    }
    @Test fun reviewIsWeeklyAndNeverForNothing() {
        val d = 86_400_000L
        assertTrue(WeeklyReview.due(1, 0, 8 * d, 5, true)); assertFalse(WeeklyReview.due(1, 0, 8 * d, 4, true)); assertFalse(WeeklyReview.due(1, 0, 6 * d, 50, true))
        assertFalse(WeeklyReview.due(1, 8 * d - 1000, 8 * d, 9, true)); assertFalse(WeeklyReview.due(1, 0, 8 * d, 9, false)); assertFalse(WeeklyReview.due(0, 0, 80 * d, 9, true))
    }
}

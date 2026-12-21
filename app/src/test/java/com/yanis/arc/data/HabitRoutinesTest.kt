package com.yanis.arc.data

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HabitRoutinesTest {
    private fun at(day: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 12, day, h, m) // 21 déc. 2026 = lundi

    @Test fun habitNeedsThreeDifferentDaysAroundTheSameTime() {
        var map = emptyMap<String, List<HabitRoutines.Hit>>()
        map = HabitRoutines.Habits.add(map, "lancer la séance de sport", at(14, 17, 40)) // lundi
        map = HabitRoutines.Habits.add(map, "lancer la séance de sport", at(15, 17, 20))
        assertTrue(HabitRoutines.Habits.due(map, at(21, 17, 30)).isEmpty())
        map = HabitRoutines.Habits.add(map, "lancer la séance de sport", at(16, 17, 50))
        assertEquals(listOf("lancer la séance de sport"), HabitRoutines.Habits.due(map, at(21, 17, 30)))
    }

    @Test fun weekendHabitDoesNotFireOnAWeekday() {
        var map = emptyMap<String, List<HabitRoutines.Hit>>()
        for (d in listOf(5, 12, 19)) map = HabitRoutines.Habits.add(map, "ouvrir Spotify", at(d, 10, 0)) // samedis
        assertTrue(HabitRoutines.Habits.due(map, at(21, 10, 0)).isEmpty())
        assertEquals(listOf("ouvrir Spotify"), HabitRoutines.Habits.due(map, at(26, 10, 10))) // samedi 26
    }

    @Test fun farAwayTimeDoesNotMatch() {
        var map = emptyMap<String, List<HabitRoutines.Hit>>()
        for (d in listOf(14, 15, 16)) map = HabitRoutines.Habits.add(map, "ouvrir Spotify", at(d, 8, 0))
        assertTrue(HabitRoutines.Habits.due(map, at(21, 17, 0)).isEmpty())
    }

    @Test fun repeatedRemindersAreCounted() {
        val now = 1_800_000_000_000L
        assertEquals(1, HabitRoutines.Habits.repeats(listOf(now), now))
        assertEquals(3, HabitRoutines.Habits.repeats(listOf(now - 86_400_000L, now - 2 * 86_400_000L, now), now))
        assertEquals(1, HabitRoutines.Habits.repeats(listOf(now - 20 * 86_400_000L, now), now))
    }
}

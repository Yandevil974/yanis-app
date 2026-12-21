package com.yanis.arc.control

import com.yanis.arc.control.Planner.Ev
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlannerTest {
    @Test fun freeWindowsBetweenEvents() {
        val ev = listOf(Ev("Dentiste", 9 * 60, 10 * 60), Ev("Réunion", 14 * 60, 15 * 60 + 30))
        assertEquals(listOf(6 * 60 to 9 * 60, 10 * 60 to 14 * 60, 15 * 60 + 30 to 21 * 60 + 30), Planner.freeWindows(ev))
    }

    @Test fun overlappingEventsAndShortGaps() {
        val ev = listOf(Ev("A", 6 * 60, 12 * 60), Ev("B", 11 * 60, 13 * 60), Ev("C", 13 * 60 + 30, 21 * 60 + 30))
        assertEquals(emptyList<Pair<Int, Int>>(), Planner.freeWindows(ev)) // 13h-13h30 : trop court
    }

    @Test fun emptyDayIsFreeAllDay() {
        assertEquals(listOf(Planner.DAY_START to Planner.DAY_END), Planner.freeWindows(emptyList()))
        assertTrue(Planner.spokenDay("Demain", emptyList()).contains("Rien à l'agenda"))
    }

    @Test fun travelAndLeaveTime() {
        assertEquals(8, Planner.travelMinutes(0.0))
        assertEquals(26, Planner.travelMinutes(7.5)) // 7,5 km x 1,4 / 35 km/h = 18 min + 8
        assertEquals(14 * 60 - 26 - 10, Planner.leaveAt(14 * 60, 26))
    }

    @Test fun hoursAreSpokenNaturally() {
        assertEquals("09 h", Planner.hhmm(9 * 60))
        assertEquals("14 h 30", Planner.hhmm(14 * 60 + 30))
    }
}

package com.yanis.arc.briefing

import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class SportReminderTest {
    private val zone = ZoneId.of("Indian/Mauritius")
    private fun at(h: Int, m: Int) = ZonedDateTime.of(2026, 12, 20, h, m, 0, 0, zone)

    @Test fun laterTodayWhenTheHourIsAhead() {
        val t = SportReminder.nextTrigger(at(9, 0), 17 * 60 + 30)
        assertEquals(at(17, 30), t)
    }

    @Test fun tomorrowWhenTheHourHasPassed() {
        val t = SportReminder.nextTrigger(at(18, 0), 17 * 60 + 30)
        assertEquals(at(17, 30).plusDays(1), t)
    }

    @Test fun exactlyNowGoesToTomorrow() {
        assertEquals(at(17, 30).plusDays(1), SportReminder.nextTrigger(at(17, 30), 17 * 60 + 30))
    }

    @Test fun minutesAreClamped() {
        assertEquals(at(23, 59), SportReminder.nextTrigger(at(0, 0), 99999))
    }

    @Test fun aMovedSessionRingsBeforeAndOnTime() {
        val due = at(10, 30).toInstant().toEpochMilli()
        fun now(h: Int, m: Int) = at(h, m).toInstant().toEpochMilli()
        assertEquals(now(10, 15) to due, SportMove.alarms(due, now(8, 0)))
        assertEquals(null to due, SportMove.alarms(due, now(10, 20))); assertEquals(null to null, SportMove.alarms(due, now(11, 0)))
        val m = SportMove.Move(due, "Jambes")
        assertEquals("10:30", m.hour(zone)); assertTrue(SportMove.phrase(m, false, zone).contains("10 heures 30 : c'est l'heure"))
        assertEquals(m, SportMove.current(m, now(23, 0), zone)); assertNull(SportMove.current(m, at(1, 0).plusDays(1).toInstant().toEpochMilli(), zone))
    }
}

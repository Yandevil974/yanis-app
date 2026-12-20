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
}

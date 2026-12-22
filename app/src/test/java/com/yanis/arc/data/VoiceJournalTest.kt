package com.yanis.arc.data

import com.yanis.arc.data.VoiceJournal.Event
import com.yanis.arc.data.VoiceJournal.Kind
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class VoiceJournalTest {
    private val zone = ZoneId.of("Indian/Reunion")
    private val t = ZonedDateTime.of(2026, 12, 22, 9, 0, 0, 0, zone).toInstant().toEpochMilli()

    @Test fun tellsTheCauseInPlainWords() {
        val list = listOf(Event(t, Kind.START, "m"), Event(t + 1_000, Kind.TOOL_TIMEOUT, "sport_status", 7_000), Event(t + 14_000, Kind.GAVE_UP))
        val s = VoiceJournal.explain(list, t + 60_000, zone)
        assertTrue(s, s.contains("09:00") && s.contains("l'appli de sport n'a pas répondu en 7 secondes") && s.contains("muet"))
    }

    @Test fun goodDaysAndOldProblemsSayNothingWrong() {
        assertTrue(VoiceJournal.explain(listOf(Event(t, Kind.TOOL_OK, "meal_plan"), Event(t, Kind.HANG_UP)), t, zone).contains("aucune panne"))
        assertTrue(VoiceJournal.explain(listOf(Event(t, Kind.ERROR, "x")), t + 90_000_000, zone).contains("aucune panne"))
    }

    @Test fun repeatedCauseIsCounted() {
        val list = (0..3).map { Event(t + it * 600_000L, Kind.TOOL_FAIL, "web_search") }
        assertTrue(VoiceJournal.explain(list, t + 2_000_000, zone).contains("4 fois"))
    }

    @Test fun keysNeverEnterAndRoundTripWorks() {
        val s = VoiceJournal.safe("https://x/ws?key=AIzaSyABCDEFGHIJKLMNOP&a=1 gsk_abcdefghijklmnop")
        assertFalse(s.contains("AIza") || s.contains("gsk_a"))
        val list = listOf(Event(t, Kind.CUT, "code 1011"), Event(t, Kind.ANSWER_SLOW, "", 9_000))
        assertEquals(list, VoiceJournal.parse(VoiceJournal.toJson(list)))
        assertTrue(VoiceJournal.text(list, zone, "v").contains("code 1011"))
    }
}

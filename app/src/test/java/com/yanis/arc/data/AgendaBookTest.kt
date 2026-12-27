package com.yanis.arc.data

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgendaBookTest {
    private val today = LocalDate.of(2027, 1, 11)
    private val zone = ZoneId.of("Indian/Reunion")
    private fun at(d: Int, h: Int) = LocalDateTime.of(2027, 1, d, h, 0).atZone(zone)

    @Test fun onlyCompleteFutureAppointmentsAreKept() {
        val p = AgendaBook.parse("""[{"date":"2027-01-14","time":"14h30","title":"Client A"},
            {"date":"2027-01-15","time":"matin","title":"Sans heure"},
            {"date":"2027-01-01","time":"10h","title":"Passé"},
            {"time":"10h","title":"Sans date"}]""", today)
        assertEquals(1, p.rdv.size)
        assertEquals(3, p.rejected)
        assertEquals(14 * 60 + 30, p.rdv[0].start)
        assertEquals("jeudi 14/1 à 14:30, Client A", p.rdv[0].spoken)
        assertTrue(AgendaBook.parse("n'importe quoi", today).rdv.isEmpty())
    }

    @Test fun thursdayStartsOnTheFourteenth() {
        val before = LocalDateTime.of(2026, 12, 27, 19, 0).atZone(zone)
        assertEquals(at(14, 9), AgendaBook.nextThursday(before, 9 * 60))
        assertEquals(at(14, 9), AgendaBook.nextThursday(at(14, 8), 9 * 60))
        assertEquals(at(21, 9), AgendaBook.nextThursday(at(14, 9), 9 * 60))
    }

    @Test fun ideasSurviveSavingAndCanBeClosed() {
        val s = Plan2027.idea(Plan2027.State(), today, "Vendre mes apk")
        assertEquals(s.ideas, Plan2027.fromJson(Plan2027.toJson(s)).ideas)
        assertTrue(Plan2027.reminderDue(s, LocalDate.of(2027, 1, 17)))
        assertEquals(1, Plan2027.ideaDone(s, "vendre").second)
    }
}

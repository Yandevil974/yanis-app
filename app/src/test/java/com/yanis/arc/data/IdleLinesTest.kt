package com.yanis.arc.data

import com.yanis.arc.control.SportSummary
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class IdleLinesTest {
    private val zone = ZoneId.of("Indian/Reunion")
    private fun ms(d: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 12, d, h, m).atZone(zone).toInstant().toEpochMilli()
    private val now = ms(23, 14)
    private fun sport(date: String, status: String) = SportSummary.parse("""{"ready":true,"date":"$date","today":[{"name":"Jambes","status":"$status"}]}""")
    private fun project(step: Atelier.Step) = Atelier.Project(1, 1, "Yanis Handisport", "x", step, now)
    private fun lines(ev: List<IdleLines.Event> = emptyList(), s: SportSummary? = null, p: Atelier.Project? = null, hide: Boolean = false) =
        IdleLines.build(ev, s, p, hide, now, zone).map { it.text }

    @Test fun showsTheThreeLines() {
        val ev = listOf(IdleLines.Event("Dentiste", ms(24, 9)), IdleLines.Event("Garage", ms(23, 16, 30)), IdleLines.Event("Passé", ms(23, 8)))
        assertEquals(listOf("16:30 · Garage", "Jambes · à faire", "Handisport · maquette à valider"),
            lines(ev, sport("2026-12-23", "planned"), project(Atelier.Step.MOCKUP)))
    }

    @Test fun emptyInformationHasNoLine() {
        assertTrue(lines().isEmpty())
        assertTrue(lines(s = sport("2026-12-22", "planned"), p = project(Atelier.Step.DONE)).isEmpty())
        assertTrue(lines(listOf(IdleLines.Event("Loin", ms(26, 9)))).isEmpty())
    }

    @Test fun codeHidesTheDetails() {
        val all = lines(listOf(IdleLines.Event("Dentiste", ms(24, 9))), sport("2026-12-23", "completed"), hide = true)
        assertEquals(listOf("Demain 09:00", "Faite"), all)
    }

    @Test fun theDayIsAlwaysShownEvenWhenNothingIsPlanned() {
        fun day(s: SportSummary?, m: com.yanis.arc.briefing.SportMove.Move? = null, ev: List<IdleLines.Event> = emptyList(), hide: Boolean = false) =
            IdleLines.build(ev, s, null, hide, now, zone, m, calendar = true, sportApp = true).map { it.text }
        assertEquals(listOf("Rien de prévu d'ici demain soir", "Ouvrez l'appli de sport pour l'actualiser"), day(sport("2026-12-22", "completed")))
        assertEquals("Pas de séance aujourd'hui", day(SportSummary.parse("""{"ready":true,"date":"2026-12-23","today":[]}"""))[1])
        // L'appli de sport n'a pas été ouverte ce matin : la séance annoncée hier pour aujourd'hui reste visible.
        assertEquals("Dos · 18:00 · à faire", day(SportSummary.parse("""{"ready":true,"date":"2026-12-22","today":[],"next":{"name":"Dos","date":"2026-12-23","time":"18:00"}}"""))[1])
        val move = com.yanis.arc.briefing.SportMove.Move(ms(23, 16, 30), "Jambes")
        assertEquals("Jambes · 16:30 · à faire", day(null, move)[1]); assertEquals("16:30 · à faire", day(null, move, hide = true)[1])
        assertEquals("Jambes · faite", day(sport("2026-12-23", "completed"), move)[1])
        assertEquals("Jambes · reportée à demain 10:30", day(null, com.yanis.arc.briefing.SportMove.Move(ms(24, 10, 30), "Jambes"))[1])
        assertEquals("Prochain rappel", IdleLines.build(listOf(IdleLines.Event("Eau", ms(23, 15), reminder = true)), null, null, false, now, zone).single().label)
    }
}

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
}

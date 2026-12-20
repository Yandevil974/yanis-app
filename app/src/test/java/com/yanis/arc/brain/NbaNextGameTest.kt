package com.yanis.arc.brain

import com.yanis.arc.control.NbaNextGame
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class NbaNextGameTest {
    private val now = Instant.parse("2026-12-01T15:00:00Z")
    private val zone = ZoneId.of("Indian/Reunion")
    private fun event(date: String, status: String = "STATUS_SCHEDULED", valid: Boolean = true, opponent: String = "Toronto Raptors") = """
        {"date":"$date","timeValid":$valid,"competitions":[{"timeValid":$valid,
        "status":{"type":{"name":"$status","state":"pre","completed":false}},
        "competitors":[{"homeAway":"home","team":{"id":"24","displayName":"San Antonio Spurs"}},
        {"homeAway":"away","team":{"id":"28","displayName":"$opponent"}}]}]}
    """.trimIndent()
    private fun response(vararg events: String) = "{\"team\":{\"id\":\"24\",\"nextEvent\":[${events.joinToString(",")}]}}"

    @Test fun selectsUpcomingAndConvertsToPhoneTime() {
        val data = response(event("2026-10-01T01:00Z"), event("2026-12-03T01:00Z"), event("2026-12-05T01:00Z"))
        val answer = NbaNextGame.parseSpurs(data, now, zone)!!
        assertTrue(answer, answer.contains("Toronto Raptors"))
        assertTrue(answer, answer.contains("3 décembre 2026"))
        assertTrue(answer, answer.contains("05 h 00"))
        assertTrue(answer, answer.contains("Indian/Reunion"))
        assertFalse(answer, answer.contains("octobre"))
    }

    @Test fun invalidPostponedOrUnknownGamesAreNotInvented() {
        assertNull(NbaNextGame.parseSpurs("{}", now, zone))
        assertNull(NbaNextGame.parseSpurs(response(event("2026-10-01T01:00Z")), now, zone))
        assertNull(NbaNextGame.parseSpurs(response(event("2026-12-03T01:00Z", "STATUS_POSTPONED")), now, zone))
        val answer = NbaNextGame.parseSpurs(response(event("2026-12-03T01:00Z", valid = false)), now, zone)!!
        assertTrue(answer.contains("date et un horaire à confirmer"))
        assertFalse(answer.contains("05 h 00"))
    }

    @Test fun onlySpecificUpcomingSpursRequestsUseSchedule() {
        assertTrue(NbaNextGame.isSpursNextQuestion("Quand joue les Spurs de San Antonio ?"))
        assertTrue(NbaNextGame.isSpursNextQuestion("Quel est le prochain match des Spurs ?"))
        assertFalse(NbaNextGame.isSpursNextQuestion("Quel était le dernier résultat des Spurs ?"))
        assertFalse(NbaNextGame.isSpursNextQuestion("Quand jouent les Spurs contre les Lakers ?"))
        assertFalse(NbaNextGame.isSpursNextQuestion("Quand jouent les Lakers ?"))
    }
}

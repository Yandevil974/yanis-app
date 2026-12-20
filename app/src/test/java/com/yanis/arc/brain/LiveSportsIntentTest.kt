package com.yanis.arc.brain

import org.junit.Assert.*
import org.junit.Test

class LiveSportsIntentTest {
    @Test fun sportsQuestionsUseLiveSearchNotMedia() {
        for (question in listOf(
            "quand joue les Spurs de San Antonio",
            "prochain match de San Antonio Spurs",
            "quel est le prochain match des Spurs de San Antonio ?",
            "quand jouent les Lakers ?",
            "résultat NBA"
        )) {
            assertTrue(question, LiveSportsIntent.matches(question))
            assertFalse(question, FrenchNlu.parse(question).any { it.tool == "media" || it.tool == "play_search" })
        }
    }

    @Test fun musicAndExplicitSearchAreNotIntercepted() {
        for (request in listOf("joue du jazz", "arrête la musique", "pause", "cherche le prochain match des Spurs", "mon calendrier", "ouvre YouTube")) {
            assertFalse(request, LiveSportsIntent.matches(request))
        }
        assertEquals("media", FrenchNlu.parse("arrête la musique").first().tool)
        assertEquals("pause", FrenchNlu.parse("arrête la musique").first().args["action"])
        assertEquals("pause", FrenchNlu.parse("stoppe la musique").first().args["action"])
        assertEquals("play_search", FrenchNlu.parse("joue du jazz").first().tool)
    }
}

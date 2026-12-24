package com.yanis.arc.briefing

import org.junit.Assert.*
import org.junit.Test

class SpeakNowTest {
    @Test fun speaksOnlyOnYanisUnlockedAndNotDiscreet() {
        assertTrue(SpeakNow.allowed(true, true, true, "")); assertTrue(SpeakNow.allowed(true, true, true, "car"))
        assertFalse(SpeakNow.allowed(false, true, true, "")); assertFalse(SpeakNow.allowed(true, false, true, ""))
        assertFalse(SpeakNow.allowed(true, true, false, "")); assertFalse(SpeakNow.allowed(true, true, true, "quiet")); assertFalse(SpeakNow.allowed(true, true, true, "work"))
    }

    @Test fun answerMissedIsKeptThenToldOnce() {
        val c = MorningBriefing.MARK_CLAUDE; val a = MorningBriefing.MARK_PROJECT
        listOf(c, a, MorningBriefing.MARK_THOUGHT).forEach(SpeakNow::forget)
        SpeakNow.keep(MorningBriefing.MARK_MSG + "WhatsApp|Léa", 1_000L)
        assertNull(SpeakNow.next("", 2_000L)) // un message reçu n'est jamais gardé
        SpeakNow.keep(c + "ancienne", 1_000L); SpeakNow.keep(c + "réponse", 2_000L); SpeakNow.keep(a + "prêt", 3_000L)
        assertNull(SpeakNow.next("quiet", 4_000L))
        assertEquals(c + "réponse", SpeakNow.next("", 4_000L))
        com.yanis.arc.data.TaskQueue.heard("Claude") // donnée autrement : plus à redire
        assertEquals(a + "prêt", SpeakNow.next("", 4_000L))
        assertNull(SpeakNow.next("", 3_000L + 13 * 3_600_000L))
    }

    @Test fun anOpenConversationIsAlwaysAnswered() {
        assertTrue(SpeakNow.allowed(true, true, true, "quiet", talking = true)); assertFalse(SpeakNow.allowed(false, true, true, "", talking = true))
        val c = MorningBriefing.MARK_CLAUDE + "réponse"
        listOf(MorningBriefing.MARK_CLAUDE, MorningBriefing.MARK_PROJECT, MorningBriefing.MARK_THOUGHT).forEach(SpeakNow::forget)
        SpeakNow.keep(c, 1_000L)
        assertNull(SpeakNow.next("quiet", 2_000L)); assertEquals(c, SpeakNow.next("quiet", 2_000L, talking = true))
        SpeakNow.forget(MorningBriefing.MARK_CLAUDE)
    }
}

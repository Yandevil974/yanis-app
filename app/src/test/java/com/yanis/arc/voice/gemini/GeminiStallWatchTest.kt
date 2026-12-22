package com.yanis.arc.voice.gemini

import com.yanis.arc.voice.gemini.GeminiStallWatch.Action.*
import org.junit.Assert.*
import org.junit.Test

class GeminiStallWatchTest {
    private val t = 100_000L

    @Test fun silenceAfterAQuestionIsNudgedThenGivenUp() {
        val w = GeminiStallWatch()
        w.heard("quelle est ma séance du jour", t)
        assertEquals(NONE, w.check(t + 4_000)); assertEquals(NUDGE, w.check(t + 5_000))
        assertEquals(NONE, w.check(t + 9_000)); assertEquals(GIVE_UP, w.check(t + 11_000))
    }

    @Test fun anAnswerStopsTheWatch() {
        val w = GeminiStallWatch()
        w.heard("quelle est ma séance du jour", t); w.responded(); w.turnEnded(t + 2_000)
        assertEquals(NONE, w.check(t + 60_000)); assertFalse(w.waiting)
    }

    @Test fun lateTranscriptionOfAnAnsweredQuestionIsIgnored() {
        val w = GeminiStallWatch()
        w.responded(); w.heard("quelle est ma séance", t); w.turnEnded(t + 500); w.heard("du jour yanis", t + 1_000)
        assertEquals(NONE, w.check(t + 60_000))
        w.heard("et demain alors", t + 10_000)
        assertEquals(NUDGE, w.check(t + 15_000))
    }

    @Test fun runningToolIsNotAStallButItsUnspokenResultIs() {
        val w = GeminiStallWatch()
        w.heard("ma séance du jour", t); w.toolStarted()
        assertEquals(NONE, w.check(t + 20_000))
        w.toolAnswered(GeminiTools.SPORT_STATUS, "Au programme aujourd'hui : Pectoraux.", t + 20_000)
        assertEquals(NUDGE, w.check(t + 25_000)); assertEquals(GIVE_UP, w.check(t + 31_000))
        assertEquals("Au programme aujourd'hui : Pectoraux.", GeminiStallWatch.fallbackSpeech(w.tool, w.result))
    }

    @Test fun openingAnAppOrANoiseExpectsNothing() {
        val w = GeminiStallWatch()
        w.toolStarted(); w.toolAnswered(GeminiTools.OPEN_APP, "à ouvrir", t, expectsSpeech = false)
        assertEquals(NONE, w.check(t + 60_000))
        w.heard("hum", t); assertEquals(NONE, w.check(t + 60_000))
    }

    @Test fun phoneVoiceNeverReadsReceivedMessagesOrPendingSends() {
        for (n in listOf(GeminiTools.ALERT_DO, GeminiTools.READ_NOTIFICATIONS, GeminiTools.SEND_SMS, null))
            assertTrue(GeminiStallWatch.fallbackSpeech(n, "secret").startsWith("Gemini ne répond pas"))
    }

    @Test fun instructionNeverLooksLikeCode() {
        val text = GeminiTools.instruction(java.time.ZonedDateTime.now())
        assertFalse(Regex("[a-z]+_[a-z]+\\(").containsMatchIn(text))
        assertTrue(text.contains("sport_do avec action status"))
    }
}

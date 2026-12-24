package com.yanis.arc.voice.gemini

import com.yanis.arc.voice.gemini.GeminiStallWatch.Action.*
import org.junit.Assert.*
import org.junit.Test

class GeminiStallWatchTest {
    private val t = 100_000L

    @Test fun silenceAfterAQuestionIsNudgedThenGivenUp() {
        val w = GeminiStallWatch()
        w.heard("Yanis, quelle est ma séance du jour", t)
        assertEquals(NONE, w.check(t + 6_000)); assertEquals(NUDGE, w.check(t + 7_000))
        assertEquals(NONE, w.check(t + 12_000)); assertEquals(GIVE_UP, w.check(t + 13_000))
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
        w.heard("quel temps demain", t + 10_000)
        assertEquals(NUDGE, w.check(t + 17_000))
    }

    @Test fun runningToolIsNotAStallButItsUnspokenResultIs() {
        val w = GeminiStallWatch()
        w.heard("ma séance du jour", t); w.toolStarted()
        assertEquals(NONE, w.check(t + 20_000))
        w.toolAnswered(GeminiTools.SPORT_STATUS, "Au programme aujourd'hui : Pectoraux.", t + 20_000)
        assertEquals(NUDGE, w.check(t + 27_000)); assertEquals(GIVE_UP, w.check(t + 33_000))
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
        assertTrue(text.contains("sport_status"))
    }

    @Test fun nudgeQuotesTheRealQuestionInsteadOfTheLastText() {
        val w = GeminiStallWatch()
        w.heard("quel est mon ", t); w.heard("repas du jour", t + 200)
        val n = GeminiStallWatch.nudge(w.question, false)
        assertTrue(n, n.contains("« quel est mon repas du jour »") && n.contains("ni la météo"))
        w.responded(); assertEquals("", w.question)
    }

    @Test fun ambientTalkIsNeitherNudgedNorAnnounced() {
        val w = GeminiStallWatch()
        w.heard("elle est partie au marché avec sa sœur ce matin", t)
        for (s in 1..30) assertEquals(NONE, w.check(t + s * 1_000L))
        // Une question d'ambiance : une relance qui permet le silence, puis plus rien.
        w.heard("tu peux me passer le sel", t + 60_000)
        assertEquals(NUDGE, w.check(t + 67_000))
        assertEquals(NONE, w.check(t + 74_000)); assertFalse(w.waiting)
        assertTrue(GeminiStallWatch.nudge("x", false).contains("reste silencieux"))
    }

    @Test fun answerHandedOverIsNudgedOnceAndNeverHangsUp() {
        val w = GeminiStallWatch(); w.delivered(10_000L)
        assertEquals(GeminiStallWatch.Action.NONE, w.check(15_000L))
        assertEquals(GeminiStallWatch.Action.NUDGE, w.check(17_000L))
        assertEquals(GeminiStallWatch.Action.NONE, w.check(24_000L))
        assertFalse(w.waiting)
        w.delivered(30_000L); w.responded()
        assertEquals(GeminiStallWatch.Action.NONE, w.check(40_000L))
    }
}

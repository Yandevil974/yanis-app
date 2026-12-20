package com.yanis.arc.voice.gemini

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiConfirmationTest {
    private var t = 0L
    private var ran = 0
    private fun make() = GeminiConfirmation(now = { t }, ttlMs = 90_000L, echoGuardMs = 1_200L)
    private fun pending(c: GeminiConfirmation) = c.create("SMS à Marie : salut") { ran++; "fait" }

    @Test fun nothingPendingMeansNothingRuns() {
        assertEquals(GeminiConfirmation.Status.NONE, make().confirm().status)
    }

    @Test fun noExecutionWithoutAnswer() {
        val c = make(); pending(c); c.arm()
        assertEquals(GeminiConfirmation.Status.WAITING, c.confirm().status)
        assertEquals(0, ran)
    }

    @Test fun speechBeforeTheRecapEndedDoesNotCount() {
        val c = make(); pending(c)
        c.hear("oui envoie le message")
        c.arm(); t += 2_000
        assertEquals(GeminiConfirmation.Status.WAITING, c.confirm().status)
        assertEquals(0, ran)
    }

    @Test fun echoRightAfterTheRecapIsIgnored() {
        val c = make(); pending(c); c.arm()
        t += 300; c.hear("ok")
        assertEquals(GeminiConfirmation.Status.WAITING, c.confirm().status)
    }

    @Test fun yesAfterTheRecapRunsOnce() {
        val c = make(); pending(c); c.arm(); t += 2_000
        c.hear("Oui, vas-y")
        val r = c.confirm()
        assertEquals(GeminiConfirmation.Status.CONFIRMED, r.status)
        assertEquals("fait", r.message)
        assertEquals(1, ran)
        assertEquals(GeminiConfirmation.Status.NONE, c.confirm().status)
        assertEquals(1, ran)
    }

    @Test fun noCancels() {
        val c = make(); pending(c); c.arm(); t += 2_000
        c.hear("non attends")
        assertEquals(GeminiConfirmation.Status.CANCELLED, c.confirm().status)
        assertEquals(0, ran)
    }

    @Test fun yesWithNegationIsNotAYes() {
        val c = make(); pending(c); c.arm(); t += 2_000
        c.hear("oui mais non annule")
        assertEquals(GeminiConfirmation.Status.CANCELLED, c.confirm().status)
        assertEquals(0, ran)
    }

    @Test fun expires() {
        val c = make(); pending(c); c.arm(); t += 2_000; c.hear("oui")
        t += 100_000
        assertEquals(GeminiConfirmation.Status.EXPIRED, c.confirm().status)
        assertEquals(0, ran)
    }

    @Test fun newRequestResetsWhatWasHeard() {
        val c = make(); pending(c); c.arm(); t += 2_000; c.hear("oui")
        pending(c); c.arm(); t += 2_000
        assertEquals(GeminiConfirmation.Status.WAITING, c.confirm().status)
    }

    @Test fun yesAndNoWords() {
        assertTrue(GeminiConfirmation.isYes("Ouais, d'accord"))
        assertTrue(GeminiConfirmation.isYes("bien sûr"))
        assertTrue(GeminiConfirmation.isYes("C'est bon"))
        assertFalse(GeminiConfirmation.isYes("peut-être"))
        assertFalse(GeminiConfirmation.isYes("hum"))
        assertTrue(GeminiConfirmation.isNo("non merci"))
        assertTrue(GeminiConfirmation.isNo("pas maintenant"))
        assertFalse(GeminiConfirmation.isNo("oui"))
    }

    @Test fun sensitiveToolsAreActionsAndInputTranscriptionIsParsed() {
        for (n in listOf(GeminiTools.SEND_SMS, GeminiTools.CALL_NOW, GeminiTools.REPLY_NOTIFICATION, GeminiTools.CONFIRM_PENDING))
            assertTrue(GeminiTools.isAction(n))
        val e = GeminiLiveProtocol.parse(JSONObject().put("serverContent",
            JSONObject().put("inputTranscription", JSONObject().put("text", "oui"))).toString())
        assertEquals("oui", e.inputText)
    }
}

class GeminiConfirmationFastYesTest {
    @Test fun aQuickYesAfterTheRecapCounts() {
        var t = 0L
        var ran = 0
        val c = GeminiConfirmation(now = { t })
        c.create("x") { ran++; "fait" }
        c.arm(); t += 700
        c.hear("oui")
        assertEquals(GeminiConfirmation.Status.CONFIRMED, c.confirm().status)
        assertEquals(1, ran)
    }
}

class GeminiConfirmationDegradedTest {
    @Test fun degradedConfirmNeedsTheRecapToBeFinished() {
        var t = 0L
        var ran = 0
        val c = GeminiConfirmation(now = { t })
        c.create("x") { ran++; "fait" }
        assertEquals(GeminiConfirmation.Status.WAITING, c.forceConfirm().status)
        c.arm(); t += 500
        assertEquals(GeminiConfirmation.Status.WAITING, c.forceConfirm().status)
        t += 2_000
        assertEquals(GeminiConfirmation.Status.CONFIRMED, c.forceConfirm().status)
        assertEquals(1, ran)
        assertEquals(GeminiConfirmation.Status.NONE, c.forceConfirm().status)
    }

    @Test fun degradedConfirmStillHonoursANo() {
        var t = 0L
        val c = GeminiConfirmation(now = { t }, echoGuardMs = 0L)
        c.create("x") { "fait" }
        c.arm(); t += 2_000; c.hear("non")
        assertEquals(GeminiConfirmation.Status.CANCELLED, c.forceConfirm().status)
    }
}

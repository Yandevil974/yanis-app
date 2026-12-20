package com.yanis.arc.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceTurnTimingTest {
    @Test fun measuresOnlyActualEventsInOrder() {
        val t = VoiceTurnTiming()
        t.start(4)
        t.speechEnded(4, 1000)
        t.recognized(4, 1600)
        t.replyReady(4, 3100)
        assertEquals(VoiceTurnTiming.Durations(600, 1500, 200), t.speechStarted(4, 3300))
    }
    @Test fun missingLateOrReorderedEventsNeverProduceAResult() {
        val t = VoiceTurnTiming()
        t.start(4)
        t.recognized(4, 20)
        t.replyReady(4, 40)
        assertNull(t.speechStarted(4, 50))
        t.speechEnded(4, 25)
        assertNull(t.speechStarted(4, 50))
        t.start(5)
        t.speechEnded(4, 1)
        t.recognized(5, 20)
        t.replyReady(5, 40)
        assertNull(t.speechStarted(5, 50))
        t.clear()
        assertNull(t.speechStarted(5, 50))
    }
}

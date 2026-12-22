package com.yanis.arc.voice.gemini

import org.junit.Assert.*
import org.junit.Test

class IdleHangUpTest {
    private val limit = IdleHangUp.NORMAL_MS

    @Test fun hangsUpAfterAMinuteOfSilence() {
        val i = IdleHangUp(); i.reset(1_000)
        assertFalse(i.due(60_000, limit)); assertTrue(i.due(61_000, limit))
        i.active(50_000); assertFalse(i.due(61_000, limit))
    }

    @Test fun neverCutsSomeoneMidSentenceButNoiseCannotHoldForever() {
        val i = IdleHangUp(); i.reset(1_000)
        i.heard(60_000); assertFalse(i.due(62_000, limit)); assertTrue(i.due(70_000, limit))
        i.heard(180_000); assertTrue(i.due(182_000, limit))
    }

    @Test fun stayAndHandsBusyLastLonger() {
        val i = IdleHangUp(); i.reset(1_000)
        assertFalse(i.due(200_000, IdleHangUp.HANDS_BUSY_MS))
        i.stayOpen(1_000); assertFalse(i.due(1_000_000, limit)); assertTrue(i.due(1_900_000, limit))
        i.reset(2_000_000); assertTrue(i.due(2_061_000, limit))
    }

    @Test fun stayPhrases() {
        for (s in listOf("ne raccroche pas", "Yanis, reste avec moi", "reste en ligne", "ne coupe pas la conversation")) { assertTrue(s, HangUp.wantsStay(s)); assertFalse(s, HangUp.matches(s)) }
        for (s in listOf("raccroche", "reste avec ma sœur", "ne raccroche pas le tableau")) assertFalse(s, HangUp.wantsStay(s))
    }
}

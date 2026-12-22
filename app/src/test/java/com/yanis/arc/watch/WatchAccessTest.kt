package com.yanis.arc.watch

import com.yanis.arc.watch.WatchAccess.Gate
import org.junit.Assert.*
import org.junit.Test

class WatchAccessTest {
    private var n = 40
    private fun gate() = Gate { ++n }

    @Test fun oneWatchIsApprovedOnceAndOnlyThatOne() {
        val g = gate(); val shown = g.ask("192.168.1.20", 0)
        assertEquals(shown, g.ask("192.168.1.20", 4_000))
        assertFalse(g.takeApproval("192.168.1.20", 4_000))
        assertEquals(Gate.Result.Approved(shown), g.approve(5_000))
        assertFalse(g.takeApproval("192.168.1.99", 6_000))
        assertTrue(g.takeApproval("192.168.1.20", 6_000)); assertFalse(g.takeApproval("192.168.1.20", 7_000))
    }

    @Test fun nobodyOrSeveralMeansNoApproval() {
        val g = gate(); assertEquals(Gate.Result.Nobody, g.approve(0))
        g.ask("a", 0); g.ask("b", 0); assertEquals(Gate.Result.Several, g.approve(1_000))
        assertEquals(Gate.Result.Nobody, g.approve(60_000)) // plus personne n'attend
    }

    @Test fun approvalExpires() {
        val g = gate(); g.ask("a", 0); g.approve(1_000); assertFalse(g.takeApproval("a", 200_000))
    }

    @Test fun guessingTheCodeIsBlocked() {
        val g = gate(); assertTrue(g.tokenOk("123456", "123456", 0)); assertFalse(g.tokenOk("", "123456", 0))
        repeat(10) { assertFalse(g.tokenOk("000000", "123456", 1_000)) }
        assertFalse(g.tokenOk("123456", "123456", 2_000)); assertTrue(g.tokenOk("123456", "123456", 700_000))
    }

    @Test fun cookieIsReadExactly() {
        assertEquals("abc", WatchAccess.cookieValue("x=1; yanis_montre=abc; y=2")); assertEquals("", WatchAccess.cookieValue("pas_yanis_montre=abc"))
        assertFalse(WatchAccess.same("", "")); assertTrue(WatchAccess.waitingHtml(47).contains("autorise la montre"))
    }
}

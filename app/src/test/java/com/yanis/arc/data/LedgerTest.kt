package com.yanis.arc.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerTest {
    private val now = 1_800_000_000_000L

    @Test fun repliedRemovesOnlyThatPerson() {
        val s = Ledger.State().addOpen(Ledger.Open("Emilie", "WhatsApp", now, "salut"), now)
            .addOpen(Ledger.Open("Paul", "SMS", now, "ok"), now)
            .replied("emilie")
        assertEquals(listOf("Paul"), s.open.map { it.who })
    }

    @Test fun oldOpenMessagesExpireAfterThreeDays() {
        val s = Ledger.State().addOpen(Ledger.Open("Vieux", "SMS", now, "x"), now)
            .addOpen(Ledger.Open("Neuf", "SMS", now + 4 * 86_400_000L, "y"), now + 4 * 86_400_000L)
        assertEquals(listOf("Neuf"), s.open.map { it.who })
    }

    @Test fun detectsPromisesInFrench() {
        assertNotNull(Ledger.detectPromise("Ok. Je te rappelle demain matin."))
        assertNotNull(Ledger.detectPromise("je t'envoie ça ce soir"))
        assertNotNull(Ledger.detectPromise("Elle me rappelle demain"))
        assertNull(Ledger.detectPromise("Super, merci beaucoup pour hier soir"))
        assertNull(Ledger.detectPromise("ok"))
    }

    @Test fun promisesCountMadeAndKept() {
        var s = Ledger.State().addPromise(Ledger.Promise("Emilie", "je te rappelle demain", now, true))
        s = s.addPromise(Ledger.Promise("Emilie", "je te rappelle demain", now, true)) // doublon ignoré
        s = s.addPromise(Ledger.Promise("Paul", "il m'envoie le fichier", now, false))
        assertEquals(1, s.promisesMade)
        val (after, removed) = s.keepPromise("Emilie")
        assertEquals(1, removed)
        assertEquals(1, after.promisesKept)
        assertEquals(1, after.promises.size)
    }

    @Test fun styleKeepsFewShortRealMessagesWithoutDuplicates() {
        var s = Ledger.State()
        repeat(20) { s = s.addStyle("message numéro $it à Emilie") }
        s = s.addStyle("message numéro 19 à Emilie")
        s = s.addStyle("ok")
        assertEquals(12, s.style.size)
        assertFalse(s.style.contains("ok"))
    }

    @Test fun jsonRoundTrip() {
        val s = Ledger.State()
            .addOpen(Ledger.Open("Emilie", "WhatsApp", now, "salut"), now)
            .addPromise(Ledger.Promise("Emilie", "je te rappelle", now, true))
            .addStyle("à tout à l'heure mon cœur")
            .snapshot(Ledger.Day("2026-12-21", 1, 1, true))
        val back = Ledger.parse(s.toJson())
        assertEquals(s, back)
        assertTrue(Ledger.parse("pas du json").open.isEmpty())
    }
}

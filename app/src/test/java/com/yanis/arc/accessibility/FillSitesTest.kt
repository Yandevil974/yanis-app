package com.yanis.arc.accessibility

import org.junit.Assert.*
import org.junit.Test

class FillSitesTest {
    @Test fun normalizeCleansWhatTheUserTypes() {
        assertEquals("exemple.com", FillSites.normalize(" https://www.Exemple.com/chemin?x=1 "))
        assertEquals("claude.ai", FillSites.normalize("claude.ai"))
    }

    @Test fun normalizeRejectsOddInput() {
        for (bad in listOf("", "exemple", "a b.com", "user@exemple.com", "exemple.com:8443", "192.168.0.1", "-x.com", "x.c", "http://", "exemple..com"))
            assertNull(bad, FillSites.normalize(bad))
    }

    @Test fun sensitiveSitesStayForbidden() {
        for (h in listOf("paypal.com", "mabanque.fr", "impots.gouv.fr", "accounts.google.com", "mail.google.com", "login.example.com", "monpaiement.com", "binance.com", "ameli.fr"))
            assertTrue(h, FillSites.isForbidden(h))
        for (h in listOf("arena.ai", "gemini.google.com", "grok.com", "claude.ai", "chatgpt.com", "suno.com", "perplexity.ai"))
            assertFalse(h, FillSites.isForbidden(h))
    }

    @Test fun effectiveListFollowsTheSwitches() {
        val start = FillSites.State(emptySet(), emptySet(), emptySet())
        val hosts = FillSites.effective(start)
        assertTrue("arena.ai" in hosts && "www.grok.com" in hosts && "gemini.google.com" in hosts)
        assertFalse("claude.ai" in hosts)
        val changed = FillSites.State(setOf("grok.com"), setOf("claude.ai", "monsite.com"), setOf("monsite.com"))
        val h2 = FillSites.effective(changed)
        assertFalse("grok.com" in h2); assertTrue("claude.ai" in h2); assertTrue("monsite.com" in h2)
    }

    @Test fun forbiddenHostNeverEnters() {
        val s = FillSites.State(emptySet(), setOf("paypal.com"), setOf("paypal.com"))
        assertFalse("paypal.com" in FillSites.effective(s))
    }
}

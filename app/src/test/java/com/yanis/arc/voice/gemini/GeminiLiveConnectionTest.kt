package com.yanis.arc.voice.gemini

import org.junit.Assert.*
import org.junit.Test

class GeminiLiveConnectionTest {
    @Test fun directAndEphemeralCredentialsUseDifferentGoogleEndpoints() {
        val direct = GeminiLiveConnection.endpoint("faux+secret", true)
        assertEquals("generativelanguage.googleapis.com", direct.host)
        assertEquals("https", direct.scheme)
        assertTrue(direct.encodedPath.endsWith("GenerativeService.BidiGenerateContent"))
        assertEquals("faux+secret", direct.queryParameter("key"))
        assertNull(direct.queryParameter("access_token"))
        val ephemeral = GeminiLiveConnection.endpoint("auth_tokens/fictif", false)
        assertTrue(ephemeral.encodedPath.endsWith("GenerativeService.BidiGenerateContentConstrained"))
        assertEquals("auth_tokens/fictif", ephemeral.queryParameter("access_token"))
        assertNull(ephemeral.queryParameter("key"))
    }
    @Test fun diagnosticsNeverEchoServerReasonsOrKeys() {
        assertTrue(GeminiLiveConnection.failureMessage(403).contains("403"))
        assertTrue(GeminiLiveConnection.failureMessage(429).contains("429"))
        assertTrue(GeminiLiveConnection.closeMessage(1008).contains("1008"))
        assertFalse(GeminiLiveConnection.failureMessage(null).contains("faux-secret"))
    }
}

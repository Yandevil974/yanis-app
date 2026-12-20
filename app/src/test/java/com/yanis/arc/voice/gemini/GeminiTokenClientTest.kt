package com.yanis.arc.voice.gemini

import org.junit.Assert.*
import org.junit.Test

class GeminiTokenClientTest {
    @Test fun endpointMustBeHttpsAndCannotHideRedirectOrCredentials() {
        assertTrue(GeminiTokenClient.validEndpoint("https://example.com/v1/live-token"))
        assertFalse(GeminiTokenClient.validEndpoint("http://example.com/v1/live-token"))
        assertFalse(GeminiTokenClient.validEndpoint("https://user:pass@example.com/v1/live-token"))
        assertFalse(GeminiTokenClient.validEndpoint("https://example.com/v1/live-token?next=other"))
        assertFalse(GeminiTokenClient.validEndpoint("https://example.com/other"))
    }
}

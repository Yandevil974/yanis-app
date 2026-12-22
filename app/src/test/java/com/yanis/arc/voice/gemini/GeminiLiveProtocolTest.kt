package com.yanis.arc.voice.gemini

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GeminiLiveProtocolTest {
    @Test fun setupIncludesVoiceAndAudioModality() {
        val setup = JSONObject(GeminiLiveProtocol.setup("example-model", "example-voice")).getJSONObject("setup")
        assertEquals("models/example-model", setup.getString("model"))
        val config = setup.getJSONObject("generationConfig")
        assertEquals("AUDIO", config.getJSONArray("responseModalities").getString(0))
        assertEquals("example-voice", config.getJSONObject("speechConfig").getJSONObject("voiceConfig").getJSONObject("prebuiltVoiceConfig").getString("voiceName"))
    }

    @Test fun pcmIsEncodedWithExpectedRate() {
        val audio = JSONObject(GeminiLiveProtocol.audio(byteArrayOf(0, 1, -1, 0))).getJSONObject("realtimeInput").getJSONObject("audio")
        assertEquals("audio/pcm;rate=16000", audio.getString("mimeType"))
        assertEquals("AAH/AA==", audio.getString("data"))
    }

    @Test(expected = IllegalArgumentException::class) fun incompleteSampleIsRejected() {
        GeminiLiveProtocol.audio(byteArrayOf(1))
    }

    @Test fun serverAudioAndInterruptionAreBothExposed() {
        val event = GeminiLiveProtocol.parse("""{"serverContent":{"interrupted":true,"modelTurn":{"parts":[{"inlineData":{"mimeType":"audio/pcm;rate=24000","data":"AAE="}}]}}}""")
        assertTrue(event.interrupted)
        assertArrayEquals(byteArrayOf(0, 1), event.audio.single())
        assertFalse(event.turnComplete)
    }

    @Test fun setupAndGoAwayAreDistinct() {
        assertTrue(GeminiLiveProtocol.parse("""{"setupComplete":{}}""").setupComplete)
        assertTrue(GeminiLiveProtocol.parse("""{"goAway":{}}""").goAway)
        assertTrue(JSONObject(GeminiLiveProtocol.audioStreamEnd()).getJSONObject("realtimeInput").getBoolean("audioStreamEnd"))
    }
    @Test fun optionalLowSensitivityKeepsAutomaticInterruptionEnabled() {
        val model = "gemini-2.5-flash-native-audio-preview-12-2025"
        val normal = JSONObject(GeminiLiveProtocol.setup(model, "Orus")).getJSONObject("setup")
        val normalVad = normal.getJSONObject("realtimeInputConfig").getJSONObject("automaticActivityDetection")
        assertEquals("END_SENSITIVITY_HIGH", normalVad.getString("endOfSpeechSensitivity"))
        assertEquals(500, normalVad.getInt("silenceDurationMs"))
        assertFalse(normalVad.has("startOfSpeechSensitivity"))
        assertFalse(normalVad.optBoolean("disabled", false))
        val setup = JSONObject(GeminiLiveProtocol.setup(model, "Orus", true)).getJSONObject("setup")
        val config = setup.getJSONObject("realtimeInputConfig")
        val vad = config.getJSONObject("automaticActivityDetection")
        assertEquals("START_SENSITIVITY_LOW", vad.getString("startOfSpeechSensitivity"))
        assertFalse(vad.optBoolean("disabled", false))
        assertFalse(config.has("activityHandling"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun lowSensitivityIsNotSilentlyAppliedToOtherModels() {
        GeminiLiveProtocol.setup("another-model", "Orus", true)
    }

    @Test fun disablesThinkingOnlyForGemini25() {
        fun generation(model: String) = org.json.JSONObject(GeminiLiveProtocol.setup(model, "Charon"))
            .getJSONObject("setup").getJSONObject("generationConfig")
        org.junit.Assert.assertEquals(0, generation("gemini-2.5-flash-native-audio-preview-12-2025")
            .getJSONObject("thinkingConfig").getInt("thinkingBudget"))
        org.junit.Assert.assertFalse(generation("gemini-3.8-live").has("thinkingConfig"))
    }

    @Test fun toolsAreDeclaredAndCallsAreRead() {
        val setup = JSONObject(GeminiLiveProtocol.setup("m", "v", tools = GeminiTools.declarations())).getJSONObject("setup")
        assertEquals(GeminiTools.declarations().length(), setup.getJSONArray("tools").getJSONObject(0).getJSONArray("functionDeclarations").length())
        assertEquals(54, GeminiTools.declarations().length())
        val event = GeminiLiveProtocol.parse("""{"toolCall":{"functionCalls":[{"id":"a","name":"open_app","args":{"app":"Spotify"}}]}}""")
        assertEquals("Spotify", event.toolCalls.single().args.getString("app"))
        assertEquals(listOf("a"), GeminiLiveProtocol.parse("""{"toolCallCancellation":{"ids":["a"]}}""").cancelledToolCalls)
        val response = JSONObject(GeminiLiveProtocol.toolResponse("a", "open_app", false, "absente"))
            .getJSONObject("toolResponse").getJSONArray("functionResponses").getJSONObject(0)
        assertEquals("a", response.getString("id"))
        assertFalse(response.getJSONObject("response").getBoolean("ok"))
    }

    @Test fun sessionExtrasAreOptionalAndCarryTheHandle() {
        val plain = JSONObject(GeminiLiveProtocol.setup("m", "v")).getJSONObject("setup")
        assertFalse(plain.has("sessionResumption")); assertFalse(plain.has("contextWindowCompression"))
        val extra = JSONObject(GeminiLiveProtocol.setup("m", "v", sessionExtras = true, resumptionHandle = "h1")).getJSONObject("setup")
        assertEquals("h1", extra.getJSONObject("sessionResumption").getString("handle"))
        assertTrue(extra.getJSONObject("contextWindowCompression").has("slidingWindow"))
        assertFalse(JSONObject(GeminiLiveProtocol.setup("m", "v", sessionExtras = true)).getJSONObject("setup")
            .getJSONObject("sessionResumption").has("handle"))
    }

    @Test fun onlyResumableUpdatesGiveAHandle() {
        assertEquals("abc", GeminiLiveProtocol.parse("""{"sessionResumptionUpdate":{"newHandle":"abc","resumable":true}}""").resumptionHandle)
        assertNull(GeminiLiveProtocol.parse("""{"sessionResumptionUpdate":{"newHandle":"abc","resumable":false}}""").resumptionHandle)
        assertNull(GeminiLiveProtocol.parse("""{"sessionResumptionUpdate":{}}""").resumptionHandle)
    }
}

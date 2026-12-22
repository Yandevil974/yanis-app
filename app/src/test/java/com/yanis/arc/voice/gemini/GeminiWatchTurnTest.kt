package com.yanis.arc.voice.gemini

import org.junit.Assert.*
import org.junit.Test

class GeminiWatchTurnTest {
    @Test fun watchCannotSendCallClickOrConfirm() {
        for (name in listOf(
            GeminiTools.SEND_SMS, GeminiTools.CALL_NOW, GeminiTools.REPLY_NOTIFICATION, GeminiTools.CONFIRM_PENDING,
            GeminiTools.MESSAGE_APP, GeminiTools.SCREEN_CLICK, GeminiTools.SCREEN_TYPE, GeminiTools.SCREEN_NAV,
            GeminiTools.SCREEN_READ, GeminiTools.LOOK_SCREEN, GeminiTools.LOOK_CAMERA, GeminiTools.FORGET,
            GeminiTools.OPEN_APP, GeminiTools.REMEMBER, GeminiTools.WEB_SITE, GeminiTools.APP_SEARCH
        )) assertFalse(name, name in GeminiWatchTurn.allowed)
    }

    private fun names(only: Set<String>?) = GeminiTools.declarations(only).let { arr -> (0 until arr.length()).map { arr.getJSONObject(it).getString("name") } }

    @Test fun allowedToolsAreReachableFromDeclaredTools() {
        val reachable = names(null).flatMap { GeminiTools.members(it) }.toSet()
        assertTrue(GeminiWatchTurn.allowed.all { it in reachable })
    }

    @Test fun watchDoesNotEvenSeeForbiddenFamilies() {
        val seen = names(GeminiWatchTurn.allowed)
        for (n in listOf(GeminiTools.SCREEN_DO, GeminiTools.DRAFT_DO, GeminiTools.SEND_SMS, GeminiTools.CALL_NOW, GeminiTools.REPLY_NOTIFICATION,
            GeminiTools.CONFIRM_PENDING, GeminiTools.OPEN_APP)) assertFalse(n, n in seen)
        assertTrue(GeminiTools.AGENDA_DO in seen)
        // Une famille partagée reste filtrée action par action : la montre lit la mémoire mais ne l'efface pas.
        assertFalse(GeminiTools.resolve(GeminiTools.MEMORY_DO, org.json.JSONObject("""{"action":"forget","topic":"x"}""")).name in GeminiWatchTurn.allowed)
    }

    @Test fun wavHeaderIsValid() {
        val pcm = ByteArray(480)
        val w = GeminiWatchTurn.wav(pcm)
        assertEquals(44 + 480, w.size)
        assertEquals("RIFF", String(w, 0, 4)); assertEquals("WAVE", String(w, 8, 4)); assertEquals("data", String(w, 36, 4))
        assertEquals(24000, (w[24].toInt() and 255) or ((w[25].toInt() and 255) shl 8))
    }

    @Test fun outputTranscriptionIsRead() {
        val e = GeminiLiveProtocol.parse("""{"serverContent":{"outputTranscription":{"text":"Il est huit heures."}}}""")
        assertEquals("Il est huit heures.", e.outputText)
        assertTrue(GeminiLiveProtocol.setup("gemini-2.5-flash-native-audio-preview-12-2025", "Charon", outputTranscript = true).contains("outputAudioTranscription"))
        assertFalse(GeminiLiveProtocol.setup("gemini-2.5-flash-native-audio-preview-12-2025", "Charon").contains("outputAudioTranscription"))
    }
}

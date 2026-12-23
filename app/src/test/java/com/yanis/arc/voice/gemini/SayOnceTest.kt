package com.yanis.arc.voice.gemini

import org.junit.Assert.*
import org.junit.Test

class SayOnceTest {
    @Test fun aSimpleRequestIsAnnouncedOnce() {
        assertTrue(SayOnce.mute(GeminiTools.OPEN_APP, true, true, "Yanis ouvre l'application Fitness"))
        assertTrue(SayOnce.mute(GeminiTools.PLAY_MUSIC, true, true, "mets du Maloya"))
    }

    @Test fun nothingUsefulIsSilenced() {
        assertFalse(SayOnce.mute(GeminiTools.OPEN_APP, true, false, "ouvre Fitness"))
        assertFalse(SayOnce.mute(GeminiTools.OPEN_APP, false, true, "ouvre Fitness"))
        assertFalse(SayOnce.mute(GeminiTools.OPEN_APP, true, true, "ouvre Fitness et dis-moi l'heure"))
        assertFalse(SayOnce.mute(GeminiTools.OPEN_APP, true, true, ""))
        assertFalse(SayOnce.mute(GeminiTools.WEB_SEARCH, true, true, "cherche la météo"))
        assertFalse(SayOnce.mute(GeminiTools.REMIND_IN, true, true, "rappelle-moi dans dix minutes"))
    }
}

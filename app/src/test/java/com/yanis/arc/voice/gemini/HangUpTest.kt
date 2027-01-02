package com.yanis.arc.voice.gemini

import org.junit.Assert.*
import org.junit.Test

class HangUpTest {
    @Test fun onlyHisSentenceHangsUp() {
        for (s in listOf("Tu peux couper la communication", "Yanis, tu peux couper la communication s'il te plaît.", "tu peux couper le communication", " c'est bon merci tu peux couper la  communication",
            "Dis-moi l'heure. Tu peux couper la communication !")) assertTrue(s, HangUp.matches(s))
    }

    @Test fun nothingElseDoes() {
        for (s in listOf("", "coupe", "raccroche", "au revoir Yanis", "va dormir", "bonne nuit", "mets-toi en veille", "coupe la communication", "stop", "ne coupe pas la communication", "tu peux couper le son",
            "tu peux couper la communication avec Paul", "dis à Paul tu peux couper la communication", "si je dis tu peux couper la communication")) assertFalse(s, HangUp.matches(s))
    }

    @Test fun toolIsDeclaredAndAllowedEvenAfterAReading() {
        val g = GeminiToolGuard(); g.ran(GeminiTools.ALERT_DO)
        assertTrue(g.allows(GeminiTools.END_CONVERSATION))
        assertFalse(GeminiTools.END_CONVERSATION in GeminiWatchTurn.allowed)
        assertTrue(GeminiTools.instruction(java.time.ZonedDateTime.now()).contains("end_conversation"))
    }



    @Test fun anAdviceThatKillsTheLineIsTheLast() {
        SideNotes.mute = false
        val n = SideNotes(); assertFalse(n.blame(0L))
        n.advise("plus court"); n.whisper(true, 1_000L); assertFalse(n.blame(9_000L)); assertTrue(n.blame(2_000L))
        n.advise("encore"); assertNull(n.whisper(true, 90_000L)); SideNotes.mute = false
    }
}

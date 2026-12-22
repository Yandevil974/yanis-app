package com.yanis.arc.voice.gemini

import org.junit.Assert.*
import org.junit.Test

class HangUpTest {
    @Test fun ordersToHangUpAreUnderstood() {
        for (s in listOf("Coupe la communication", "coupe le communication.", "Yanis, coupe la conversation s'il te plaît", "raccroche", "ok coupe le micro",
            "Arrête la discussion", "mets-toi en veille", "Au revoir Yanis !", "Retour à l'écran vidéo", "arrête d'écouter", " coupe la  communication")) assertTrue(s, HangUp.matches(s))
    }

    @Test fun ordinarySentencesDoNotHangUp() {
        for (s in listOf("dis à Paul de couper la communication", "coupe la communication avec Paul", "stop", "coupe le son", "coupe la musique", "j'ai une conversation demain",
            "annule", "arrête", "il a dit au revoir à sa mère", "coupe la")) assertFalse(s, HangUp.matches(s))
    }

    @Test fun toolIsDeclaredAndAllowedEvenAfterAReading() {
        val g = GeminiToolGuard(); g.ran(GeminiTools.ALERT_DO)
        assertTrue(g.allows(GeminiTools.END_CONVERSATION))
        assertFalse(GeminiTools.END_CONVERSATION in GeminiWatchTurn.allowed)
        assertTrue(GeminiTools.instruction(java.time.ZonedDateTime.now()).contains("end_conversation"))
    }
}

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

    @Test fun geminiCannotHangUpOnItsOwn() {
        for (s in listOf("bon, coupe", "merci, à plus tard", "c'est tout pour ce soir, au revoir", "arrête-toi là", "va dormir")) assertTrue(s, HangUp.asksEnd(s))
        for (s in listOf("", "merci", "ok", "quel temps fait-il demain", "ne raccroche pas", "reste avec moi", "ne coupe pas la conversation")) assertFalse(s, HangUp.asksEnd(s))
        for (s in listOf("Yanis, va dormir", "endors-toi")) assertTrue(s, HangUp.matches(s))
    }

    @Test fun stayPhrases() {
        for (s in listOf("ne raccroche pas", "Yanis, reste avec moi", "reste en ligne", "ne coupe pas la conversation")) { assertTrue(s, HangUp.wantsStay(s)); assertFalse(s, HangUp.matches(s)) }
        for (s in listOf("raccroche", "reste avec ma sœur", "ne raccroche pas le tableau")) assertFalse(s, HangUp.wantsStay(s))
    }

    @Test fun anAdviceThatKillsTheLineIsTheLast() {
        SideNotes.mute = false
        val n = SideNotes(); assertFalse(n.blame(0L))
        n.advise("plus court"); n.whisper(true, 1_000L); assertFalse(n.blame(9_000L)); assertTrue(n.blame(2_000L))
        n.advise("encore"); assertNull(n.whisper(true, 90_000L)); SideNotes.mute = false
    }
}

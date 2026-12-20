package com.yanis.arc.voice.gemini

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiScreenRulesTest {
    @Test fun protectedAppsAreBlocked() {
        for (p in listOf("com.bitpay.wallet", "com.google.android.apps.walletnfcrel", "com.google.android.apps.authenticator2",
            "com.android.settings", "com.samsung.android.knox.securefolder", "com.yanis.arc", "com.android.vending", "", "com.paypal.android.p2pmobile"))
            assertTrue(p, GeminiScreenRules.isBlockedPackage(p))
        for (p in listOf("com.whatsapp", "com.spotify.music", "com.netflix.mediaclient", "app.yanis.fitness.evolution"))
            assertFalse(p, GeminiScreenRules.isBlockedPackage(p))
    }

    @Test fun riskyLabelsNeedASpokenYes() {
        for (l in listOf("Envoyer", "Send", "Payer maintenant", "Supprimer", "OK", "Oui", "Se connecter", "Confirmer", "S'inscrire", "Acheter", "Continuer", ""))
            assertTrue(l, GeminiScreenRules.needsConfirmation(l))
        for (l in listOf("Accueil", "Rechercher", "Profil", "Messages", "Lecture", "Pause"))
            assertFalse(l, GeminiScreenRules.needsConfirmation(l))
    }

    @Test fun labelsAreCleaned() {
        assertEquals("a b", GeminiScreenRules.clean("  a\n  b "))
        assertEquals(10, GeminiScreenRules.clean("x".repeat(100), 10).length)
    }

    @Test fun newToolsAreDeclaredAndGuarded() {
        assertTrue(GeminiTools.isAction(GeminiTools.SCREEN_CLICK))
        assertTrue(GeminiTools.isAction(GeminiTools.SCREEN_TYPE))
        assertFalse(GeminiTools.isAction(GeminiTools.SCREEN_READ))
        assertTrue(GeminiTools.readsUntrustedContent(GeminiTools.LOOK_CAMERA))
        assertTrue(GeminiTools.readsUntrustedContent(GeminiTools.LOOK_SCREEN))
        val e = org.json.JSONObject(GeminiLiveProtocol.image(byteArrayOf(1, 2, 3))).getJSONObject("realtimeInput").getJSONObject("video")
        assertEquals("image/jpeg", e.getString("mimeType"))
    }
}

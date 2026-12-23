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

    @Test fun aWaitingRequestIsReadOnce() {
        val a = "Projet pour YANIS : « Change la couleur en bleu et ajoute des liens cliquables »"
        assertTrue(SayOnce.same(a, "Projet pour YANIS : « change la couleur en bleu, et ajoute des liens cliquables. »"))
        assertFalse(SayOnce.same(a, "Projet pour YANIS : « Change la couleur en vert et enlève des liens »"))
        assertFalse(SayOnce.same("SMS à Paul : rendez-vous à 14 heures demain", "SMS à Paul : rendez-vous à 15 heures demain"))
        assertFalse(SayOnce.same("SMS à Paul : on se retrouve devant le grand restaurant près de la gare avec toute la famille", "SMS à Marc : on se retrouve devant le grand restaurant près de la gare avec toute la famille"))
        assertTrue(SayOnce.covers("Très bien. Projet pour Yanis : change la couleur en bleu et ajoute des liens cliquables.", a))
        assertFalse(SayOnce.covers("Je prépare le projet pour Yanis.", a))
    }

    @Test fun aFalseSentIsNoticed() {
        assertTrue(SayOnce.claimsSent("C'est parfaitement transmis à l'atelier, Monsieur."))
        assertTrue(SayOnce.claimsSent("Votre accord a été envoyé à l'atelier."))
        assertFalse(SayOnce.claimsSent("Dès que c'est envoyé à l'atelier, je vous préviens."))
        assertFalse(SayOnce.claimsSent("Rien n'est parti à l'atelier."))
        assertFalse(SayOnce.claimsSent("C'est transmis à Claude."))
    }
}

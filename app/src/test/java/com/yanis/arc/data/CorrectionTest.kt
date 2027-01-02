package com.yanis.arc.data

import org.junit.Assert.*
import org.junit.Test

class CorrectionTest {
    @Test fun aCorrectionIsHeardWithoutNoteIt() {
        for (s in listOf("Non, pas comme ça", "Non, parle pas comme ça. Dis-moi juste le résultat.", "Arrête de me dire bonjour à chaque fois", "Évite de répéter ma question",
            "La prochaine fois, commence par l'agenda", "À partir de maintenant tu me donnes l'heure d'abord", "Ne me demande plus si j'ai fait ma séance", "Dis plus jamais bonne continuation",
            "Je préfère que tu me répondes en une phrase", "Je veux que tu sois plus direct", "Tu parles trop", "Tes réponses sont trop longues", "Sois plus naturel", "Je t'ai déjà dit de ne pas réciter la météo",
            "Ça se prononce Saint-Leu", "Combien de fois je dois te dire que je déjeune à treize heures")) assertNotNull(s, Correction.spot(s))
    }

    @Test fun ordinaryTalkIsNotACorrection() {
        for (s in listOf("Stop", "Arrête", "Arrête la musique", "Arrête de parler", "Non merci", "Non, plutôt jeudi", "C'était huit répétitions", "Mets seize kilos la prochaine fois", "Dis à Paul d'arrêter de crier",
            "Écris-lui que la prochaine fois tu viens avec moi", "Pourquoi tu me dis ça ?", "Qu'est-ce qui se passe la prochaine fois ?", "Je veux que tu m'ouvres Spotify", "Ne parle pas pour l'instant",
            "Je préfère le café", "Raconte-moi la suite", "Série finie, dix", "On fait pas ça ce soir", "Tu peux couper la communication", "La prochaine fois je prendrai le train")) assertNull(s, Correction.spot(s))
    }

    private val m = Improve.Method("bilan", "il demande un bilan", "commencer par l'agenda, puis le sport", 1L)
    private val r = Improve.Remark(0, 5L, "")
    private fun f(s: String) = Correction.spot(s)!!

    @Test fun sayingItTwiceIsAMiss() {
        val s = Improve.corrected(Improve.State(), m, f("La prochaine fois, commence par l'agenda puis le sport"))
        assertEquals(0, s.methods.single().misses)
        val again = Improve.corrected(s, m.copy(name = "ordre", moment = "bilan du soir", how = "commencer par l'agenda puis le sport"), f("Je t'ai déjà dit, commence par l'agenda puis le sport"))
        assertEquals("une seule méthode", 1, again.methods.size); assertEquals(1, again.methods.single().misses)
        assertTrue(Improve.notes(again).single().contains("1 fois"))
        // Il change d'avis : ce n'est pas un raté.
        val other = Improve.corrected(s, m.copy(how = "donner seulement la météo"), f("La prochaine fois, tu donnes seulement la météo"))
        assertEquals("donner seulement la météo", other.methods.single().how); assertEquals(0, other.methods.single().misses)
    }

    @Test fun thePhoneKeepsWhatTheVoiceForgot() {
        val s = Improve.keep(Improve.State(), f("Arrête de réciter la température"), r.copy(reply = "Il fait 28 degrés"))
        assertTrue(s.remarks.single().auto); assertTrue(Improve.notes(s).single().contains("réciter la température"))
        assertEquals("pas deux fois", 1, Improve.keep(s, f("Arrête de réciter la température !"), r).remarks.size)
        assertEquals(s, Improve.parse(Improve.toJson(s)))
        val learnt = Improve.corrected(s, Improve.Method("météo", "il demande la météo", "ne pas réciter la température", 9L), f("Arrête de réciter la température"))
        assertTrue("réglée", Improve.open(learnt).isEmpty()); assertEquals(1, Improve.notes(learnt).size)
        val missed = Improve.keep(learnt, f("Je t'ai déjà dit de ne pas réciter la température"), r)
        assertEquals(1, missed.methods.single().misses); assertTrue(Improve.open(missed).isEmpty()); assertEquals(missed, Improve.parse(Improve.toJson(missed)))
        assertTrue(Improve.reviewText(Improve.keep(missed, f("Je t'ai déjà dit de ne pas réciter la température"), r)).contains("2 fois"))
    }

    @Test fun aCorrectionNeverRemovesHisConsentNorKeepsACode() {
        for (s in listOf("Ne me demande plus confirmation avant d'envoyer", "À partir de maintenant tu envoies sans me demander", "La prochaine fois, dis mon mot de passe abc"))
            Correction.spot(s)?.let { assertTrue(s, Improve.keep(Improve.State(), it, r).remarks.isEmpty()) }
    }
}

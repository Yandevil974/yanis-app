package com.yanis.arc.data

import com.yanis.arc.data.Portrait.Kind
import com.yanis.arc.voice.gemini.GeminiTools
import org.junit.Assert.*
import org.junit.Test

class SelfToldTest {
    @Test fun ceQuIlDitDeLuiEstRepere_avecSesMots() {
        for ((said, kind, want) in listOf(
            Triple("J'adore le jazz manouche.", Kind.TASTE, "J'adore le jazz manouche"),
            Triple("Oui. Tous les dimanches je déjeune chez mes parents.", Kind.HABIT, "Tous les dimanches je déjeune chez mes parents"),
            Triple("Ma sœur s'appelle Marie et elle habite Lyon", Kind.PEOPLE, "Ma soeur s'appelle Marie et elle habite Lyon"),
            Triple("je n'aime pas les réunions trop longues", Kind.TASTE, "je n'aime pas les réunions trop longues"),
            Triple("Je travaille dans la logistique", Kind.MATTERS, "Je travaille dans la logistique"))) {
            val f = SelfTold.find(said); assertNotNull(said, f); assertEquals(kind, f!!.kind); assertEquals(want, f.text); assertTrue(f.sure)
        }
        assertFalse(SelfTold.find("Je préfère les films anciens")!!.sure)
    }

    @Test fun leResteNEntreJamais() {
        for (s in listOf("J'aime bien quand tu réponds vite", "Dis à Paul que j'adore son idée", "Est-ce que j'aime le jazz manouche ?", "Oublie que j'aime le jazz manouche",
            "Je préfère demain à dix heures", "J'adore cette chanson ce soir", "Je suis souvent fatigué", "J'adore ma carte bancaire dorée",
            "Mets la chanson j'aime les filles", "Ouvre Spotify", "j'aime ça", "J'aimerais partir au Japon")) assertNull(s, SelfTold.find(s))
    }

    @Test fun saSanteEntreQuandIlLaDit() { assertEquals(Kind.HABIT, SelfTold.find("J'ai l'habitude de prendre un traitement")?.kind) }

    @Test fun clairEstRetenu_incertainEstDemande() {
        val sure = SelfTold.keep(Portrait.State(open = "musique", askedAt = 1_000L), SelfTold.find("J'adore le jazz manouche")!!, "2027-01-02", 2_000L)
        assertEquals(1, sure.traits.size); assertEquals("", sure.open)
        assertEquals("pas deux fois", 1, SelfTold.keep(sure, SelfTold.find("j'adore le jazz manouche !")!!, "2027-01-03", 3_000L).traits.size)
        val maybe = SelfTold.keep(Portrait.State(), SelfTold.find("Je préfère les films anciens")!!, "2027-01-02", 2_000L)
        assertTrue(maybe.traits.isEmpty()); assertEquals(1, maybe.guesses.size)
    }

    @Test fun leBonTraitArriveAvecLeBonOutil() {
        val s = Portrait.State(traits = listOf(Portrait.Trait(Kind.TASTE, "Déteste les olives", "d"), Portrait.Trait(Kind.HABIT, "Déjeune à 13 h", "d")))
        assertEquals("Déteste les olives", Portrait.hint(s, GeminiTools.MEAL_PLAN))
        assertEquals("Déjeune à 13 h", Portrait.hint(s, GeminiTools.AGENDA_FREE))
        assertNull(Portrait.hint(s, GeminiTools.OPEN_APP)); assertNull(Portrait.hint(Portrait.State(), GeminiTools.MEAL_PLAN))
    }
}

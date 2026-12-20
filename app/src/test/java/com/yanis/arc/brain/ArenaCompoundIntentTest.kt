package com.yanis.arc.brain

import org.junit.Assert.*
import org.junit.Test

class ArenaCompoundIntentTest {
    @Test fun recognizesRequestsToOpenAndSearchInArena() {
        for (text in listOf(
            "Ouvre Arena et fais une recherche",
            "Yanis, ouvre Arena et cherche le prochain match des Spurs",
            "Lance le site Arena puis recherche la météo",
            "Peux-tu ouvrir Arena pour faire une recherche ?",
            "Ouvre Arena et trouve les règles du foot",
            "Ouvre Arena pour trouver des idées"
        )) assertTrue(text, ArenaCompoundIntent.matches(text))
    }

    @Test fun recognizesOnlyExplicitSiteOpening() {
        for (text in listOf("ouvre Arena", "Yanis, ouvre le site Arena", "ouvre arena.ai", "ouvre la page Arena s'il te plaît")) {
            assertTrue(text, ArenaCompoundIntent.isOpenRequest(text))
        }
        for (text in listOf("ouvre l'application Arena", "cherche Arena sur internet", "ouvre YouTube", "ouvre Arena et fais une recherche")) {
            assertFalse(text, ArenaCompoundIntent.isOpenRequest(text))
        }
    }

    @Test fun leavesUnrelatedRequestsAlone() {
        for (text in listOf(
            "ouvre Arena", "ouvre YouTube et cherche du jazz",
            "cherche Arena sur internet", "ouvre Arena et monte le volume",
            "quand est le prochain match des Spurs"
        )) assertFalse(text, ArenaCompoundIntent.matches(text))
    }
}

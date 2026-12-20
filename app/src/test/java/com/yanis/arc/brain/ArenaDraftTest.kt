package com.yanis.arc.brain

import org.junit.Assert.*
import org.junit.Test

class ArenaDraftTest {
    @Test fun extractsOnlyExplicitQueriesAndPreservesText() {
        assertEquals("le prochain match des Spurs ?", ArenaDraft.query("Yanis, ouvre Arena et cherche le prochain match des Spurs ?"))
        assertEquals("Météo à La Réunion", ArenaDraft.query("Ouvre arena.ai puis fais une recherche sur Météo à La Réunion"))
        assertEquals("le basket", ArenaDraft.query("ouvre Arena et recherche sur le basket"))
        assertEquals("la météo", ArenaDraft.query("ouvre Arena et lance une recherche sur la météo"))
        assertEquals("la musique", ArenaDraft.query("ouvre Arena et cherche la musique"))
        assertEquals("les règles du foot", ArenaDraft.query("ouvre Arena et trouve les règles du foot"))
        assertEquals("des idées pour le sport", ArenaDraft.query("ouvre Arena pour trouver des idées pour le sport"))
        assertNull(ArenaDraft.query("ouvre Arena et trouve"))
        assertNull(ArenaDraft.query("ouvre YouTube et trouve du jazz"))
        assertNull(ArenaDraft.query("ouvre Arena et fais une recherche"))
        assertNull(ArenaDraft.query("ouvre YouTube et cherche du jazz"))
        assertNull(ArenaDraft.query("ouvre Arena"))
        assertNull(ArenaDraft.query("ouvre Arena et cherche " + "a".repeat(2001)))
    }

    @Test fun onlyUnambiguousAnswersConfirm() {
        assertEquals(true, ArenaDraft.answer("Oui !"))
        assertEquals(false, ArenaDraft.answer("non"))
        assertNull(ArenaDraft.answer("oui mais ne copie pas"))
        assertNull(ArenaDraft.answer("ouvre YouTube"))
    }
}

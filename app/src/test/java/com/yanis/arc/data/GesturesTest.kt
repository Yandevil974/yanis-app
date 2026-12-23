package com.yanis.arc.data

import com.yanis.arc.data.Gestures.Kind
import com.yanis.arc.data.Gestures.Step
import org.junit.Assert.*
import org.junit.Test

class GesturesTest {
    private fun click(label: String, id: String = "") = Step("app", Kind.CLICK, label, id)

    @Test fun neverPressesTheFinalButton() {
        listOf("Payer 12,90 €", "Passer la commande", "Envoyer", "Supprimer", "Confirmer", "S'abonner", "Pay now").forEach { assertTrue(it, Gestures.isFinal(it, "")) }
        assertTrue(Gestures.isFinal("", "com.app:id/btnSend")); assertTrue(Gestures.isFinal("", "com.app:id/checkout_button"))
        listOf("Mes commandes", "Suivant", "Ajouter au panier", "Menu du jour", "Continuer").forEach { assertFalse(it, Gestures.isFinal(it, "com.app:id/item")) }
    }
    @Test fun learningStopsAtTheFinalButton() {
        var s = emptyList<Step>()
        listOf(click("Favoris"), click("Menu habituel"), click("Commander"), click("Merci")).forEach { s = Gestures.add(s, it) }
        assertEquals(listOf(Kind.CLICK, Kind.CLICK, Kind.STOP), s.map { it.kind })
    }
    @Test fun typingKeepsOnlyTheLastText() {
        var s = emptyList<Step>()
        listOf("p", "pi", "pizza").forEach { s = Gestures.add(s, Step("app", Kind.TYPE, "", "search", it)) }
        assertEquals("pizza", s.single().text); assertTrue(Gestures.add(emptyList(), click("")).isEmpty())
    }
    @Test fun savedAndFoundByName() {
        val g = Gestures.Gesture("Commande habituelle", listOf(click("Favoris", "id/x").copy(index = 2, count = 5)))
        assertEquals(listOf(g), Gestures.parse(Gestures.toJson(listOf(g))))
        assertEquals(g, Gestures.find("ma commande habituelle", listOf(g))); assertNull(Gestures.find("la météo", listOf(g)))
    }
}

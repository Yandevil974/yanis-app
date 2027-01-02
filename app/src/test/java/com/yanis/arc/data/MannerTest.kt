package com.yanis.arc.data

import com.yanis.arc.data.Portrait.Kind
import org.junit.Assert.*
import org.junit.Test

class MannerTest {
    private val long = "Voici une réponse vraiment longue. " + "encore un mot de plus ".repeat(12)
    private fun talk(n: Int, said: String, before: String = "D'accord.") = (1..n).fold(Manner.State()) { s, _ -> Manner.hear(s, said, before) }

    @Test fun rienAvantAssezDEchanges() {
        assertNull(Manner.note(talk(14, "ouais nickel"))); assertNotNull(Manner.note(talk(15, "ouais nickel")))
        assertEquals(Manner.State(), Manner.hear(Manner.State(), "  ", "x"))
    }

    @Test fun leLangageSuitLeSien() {
        val a = Manner.advice(talk(20, "ouais c'est cool")).joinToString()
        assertTrue(a, "phrases courtes" in a && "familièrement" in a && "vouvoyer" in a && "humour" !in a)
        val b = Manner.advice(talk(20, "Je réfléchissais à notre organisation de la semaine prochaine et je me disais que nous pourrions commencer par les documents avant de passer aux appels importants")).joinToString()
        assertTrue(b, "voix haute" in b && "familièrement" !in b)
        assertTrue("humour" in Manner.advice(talk(20, "haha tu es drôle")).joinToString())
        assertTrue("raison" in Manner.advice(talk(20, "et pourquoi ce jour-là")).joinToString())
    }

    @Test fun ilReagitALaReponseDAvant() {
        var s = talk(20, "mets la lumière du salon")
        repeat(2) { s = Manner.hear(s, "c'est trop long", long) }
        assertTrue("trop longues" in Manner.advice(s).joinToString())
        repeat(2) { s = Manner.hear(s, "arrête avec ça", "Je vous prépare autre chose ?") }
        assertTrue("questions en fin" in Manner.advice(s).joinToString())
    }

    @Test fun sIlChange_yanisSuit() {
        var s = talk(400, "ouais")
        repeat(900) { s = Manner.hear(s, "Je souhaite organiser ma semaine", "") }
        assertFalse(Manner.advice(s).joinToString(), "familièrement" in Manner.advice(s).joinToString())
        assertTrue(s.turns <= 401)
    }

    @Test fun seulsDesCompteursSontGardes() {
        val s = talk(3, "haha mon voisin Gérard est cool"); val json = Manner.toJson(s)
        assertFalse("Gérard" in json || "voisin" in json); assertEquals(s, Manner.parse(json)); assertEquals(Manner.State(), Manner.parse("cassé"))
        assertTrue(Manner.about("ma façon de parler")); assertFalse(Manner.about("mes parents"))
    }

    @Test fun sonCaractereEntreDansLePortrait() {
        for (t in listOf("Ce qui me motive c'est un vrai défi chaque semaine", "Je suis quelqu'un de très direct avec les autres", "Je suis assez impatient quand ça traîne"))
            assertEquals(t, Kind.CHARACTER, SelfTold.find(t)?.kind)
        assertNull(SelfTold.find("Je suis calme aujourd'hui avec tout ce bruit"))
        assertEquals(Kind.CHARACTER, Portrait.kind("caractère"))
        val s = Portrait.add(Portrait.State(), Portrait.Trait(Kind.CHARACTER, "Aime les défis concrets", "d"))
        assertEquals(s, Portrait.parse(Portrait.toJson(s))); assertTrue("caractère" in Portrait.notes(s).single())
    }
}

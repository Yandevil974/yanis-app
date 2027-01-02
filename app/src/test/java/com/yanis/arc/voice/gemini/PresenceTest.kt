package com.yanis.arc.voice.gemini

import com.yanis.arc.voice.gemini.Presence.Mood
import org.junit.Assert.*
import org.junit.Test

class PresenceTest {
    private fun p() = Presence()

    @Test fun uneOuvertureOuUneFinQuiRevientEstSignaleeToutDeSuite() {
        val a = p()
        assertNull(a.turn("et demain", "Avec plaisir, demain il pleut toute la journée. Autre chose pour vous ?", 0L))
        val r = a.turn("et lundi", "Avec plaisir, lundi ce sera plus sec. Autre chose pour vous ?", 1L)!!
        assertTrue(r, "commencer par « avec plaisir »" in r && "finir par « autre chose pour vous »" in r)
        assertNull("phrases neuves", a.turn("et mardi", "Grand soleil mardi.", 2L))
    }
    @Test fun redireUneChoseDejaDite_saufSIlLeDemande() {
        val line = "Votre rendez-vous chez le dentiste tombe pendant la séance de jambes."
        val a = p(); a.turn("mon agenda", line, 0L)
        assertTrue(a.turn("et sinon", "Je regarde. $line", 1L)!!.contains("déjà dite"))
        val b = p(); b.turn("mon agenda", line, 0L)
        assertNull(b.turn("tu peux répéter", "Je regarde. $line", 1L))
    }
    @Test fun sonEtatSeLitDansSesMots_sansSurinterpreter() {
        assertEquals(Mood.RUSHED, Presence.read("fais vite je suis en retard"))
        assertEquals(Mood.RUSHED, Presence.read("j'ai pas le temps là"))
        assertEquals(Mood.LOW, Presence.read("pff, dure journée"))
        assertEquals(Mood.LOW, Presence.read("j'en peux plus"))
        assertEquals(Mood.ANNOYED, Presence.read("tu te répètes encore"))
        assertEquals(Mood.GLAD, Presence.read("ça y est, j'ai réussi !"))
        for (s in listOf("", "quel temps fait-il demain", "je ne suis pas pressé", "mets un rappel à huit heures", "ouvre Spotify")) assertNull(s, Presence.read(s))
    }
    @Test fun lEtatNEstSoufleQuUneFois() {
        val a = p()
        assertTrue(a.turn("fais vite", "", 0L)!!.contains("pressé"))
        assertNull(a.turn("fais vite", "", 1_000L))
        assertNotNull(a.turn("fais vite", "", 11 * 60_000L).let { a.turn("génial", "", 11 * 60_000L + 1) })
    }
    @Test fun coupe_ilSaitOuIlEnEtait() {
        val a = p(); val long = (1..40).joinToString(" ") { "mot$it" }
        assertNull("une réponse courte", a.cut("Il est huit heures."))
        val r = a.cut(long, 5_000L)!!
        assertFalse("la fin n'a pas été entendue", "mot40" in r)
        assertTrue(r, "bien plus court" in r)
    }
    @Test fun lesNotesPerdentLeurFormule_pasLeurContenu() {
        assertEquals("fait : Dentiste le 12.", PlainNotes.of("C'est noté : Dentiste le 12."))
        assertEquals("rappel posé, lundi 4 janvier à 08:00 : pain.", PlainNotes.of("Rappel posé pour lundi 4 janvier à 08:00 : pain."))
        assertEquals("il a quitté la voiture à 9 h.", PlainNotes.of("Vous avez quitté la voiture à 9 h."))
        val msg = "Marc : « C'est noté. J'ouvre demain. »"
        assertEquals(msg, PlainNotes.of(msg))
    }
    @Test fun unConseilNeRendPasGeminiMuet() {
        SideNotes.mute = false
        val n = SideNotes(); n.advise("plus court")
        assertNull("pas pendant qu'il parle", n.whisper(false, 0L))
        assertTrue(n.whisper(true, 0L)!!.contains("plus court")); n.answered()
        n.advise("sans question"); assertNull("espacés", n.whisper(true, 1_000L))
        assertEquals("mais joint à un outil", "sans question", n.takeAdvice())
        n.advise("x"); assertNotNull(n.whisper(true, 60_000L)); assertTrue(n.silent())
        n.advise("y"); assertNull("il s'est tu : plus aucun", n.whisper(true, 120_000L))
        SideNotes.mute = false
    }
}

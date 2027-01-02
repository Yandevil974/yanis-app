package com.yanis.arc.voice.gemini

import com.yanis.arc.data.Improve
import com.yanis.arc.data.VoiceJournal
import java.time.ZonedDateTime
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Ses remarques et ses méthodes, rejouées comme sur le téléphone : ses mots, l'outil, son oui, puis ce qui est gardé. */
class ImproveTalkTest {
    private class Talk : ImproveVoice.Desk {
        private var json = Improve.toJson(Improve.State()); private var clock = 1_800_000_000_000L
        var said = ""; var before = "" to ""; var asked: String? = null; var copied = ""; var sentWords = ""
        private var run: (() -> String)? = null; private var sent: (() -> Unit)? = null
        override val now get() = ++clock
        override val version = "9"
        override fun load() = Improve.parse(json)
        override fun update(change: (Improve.State) -> Improve.State) { json = Improve.toJson(change(load())) }
        override fun heard() = said
        override fun last() = before
        override fun trace() = "tool fail sport_coach"
        override fun workshop(words: String, summary: String, sent: () -> Unit): GeminiToolHost.Outcome { sentWords = words; this.sent = sent; return GeminiToolHost.Outcome(true, "à confirmer") }
        override fun copy(text: String) { copied = text }
        override fun ask(summary: String, run: () -> String): GeminiToolHost.Outcome { asked = summary; this.run = run; return GeminiToolHost.Outcome(true, summary) }
        private val voice = ImproveVoice(this)
        fun says(words: String, vararg a: Pair<String, Any>): GeminiToolHost.Outcome { said = words; asked = null; run = null; return voice.run(JSONObject(a.toMap())) }
        fun yes() = run!!()
        fun posted() = sent!!()
    }

    @Test fun aRemarkKeepsWhatHappened() {
        val t = Talk(); t.before = "déplace ma séance à jeudi" to "C'est fait, Monsieur."
        assertTrue(t.says("note que là tu as mal répondu", "action" to "note", "text" to "la séance n'a pas bougé").ok)
        val r = t.load().remarks.single()
        assertEquals("la séance n'a pas bougé", r.words); assertEquals("déplace ma séance à jeudi", r.asked); assertTrue("sport_coach" in r.did)
        assertFalse(t.says("note mon mot de passe abc", "action" to "note", "text" to "mon mot de passe est abc").ok)
        t.before = "mon mot de passe est abc" to "Noté"; t.says("note ça", "action" to "note", "text" to "raté"); assertEquals("", t.load().remarks.last().asked)
    }

    @Test fun threeAtATimeEachWithHisYes() {
        val t = Talk(); repeat(5) { t.says("note", "action" to "note", "text" to "souci numéro ${it + 1} de réponse trop longue") }
        val text = t.says("trie mes remarques", "action" to "review").message
        assertTrue(text, "numéro 3" in text && "numéro 4 :" !in text && "2 autres" in text)
        t.says("oui essaie", "action" to "apply", "which" to "1", "name" to "météo", "moment" to "il demande la météo", "how" to "répondre en une phrase")
        assertTrue("rien avant son oui", t.load().methods.isEmpty()); assertTrue(t.yes().startsWith("C'est retenu"))
        assertEquals(1, t.load().methods.size); assertEquals(4, Improve.open(t.load()).size)
        t.says("laisse la 2", "action" to "drop", "which" to "2"); assertEquals(3, Improve.open(t.load()).size)
        t.says("annule cette amélioration", "action" to "undo"); assertTrue(t.load().methods.isEmpty()); assertEquals("le souci redevient ouvert", 4, Improve.open(t.load()).size)
    }

    @Test fun nothingToReviewInventsNothing() { assertTrue("N'invente" in Talk().says("trie", "action" to "review").message) }

    @Test fun aMethodExplainedByHimIsKeptAtOnceAndUsed() {
        val t = Talk()
        val r = t.says("quand je te demande un bilan commence par le sport puis l'agenda en trois phrases", "action" to "learn", "name" to "bilan", "moment" to "il demande un bilan", "how" to "commencer par le sport, puis l'agenda, en trois phrases")
        assertTrue(r.message, r.ok); assertNull(t.asked); assertEquals(1, t.load().methods.size)
        assertTrue(GeminiTools.instruction(ZonedDateTime.now(), Improve.notes(t.load())).contains("commencer par le sport, puis l'agenda"))
        // Nouvelle version : elle remplace.
        t.says("finalement pour le bilan commence par l'agenda", "action" to "learn", "name" to "bilan", "moment" to "il demande un bilan", "how" to "commencer par l'agenda"); assertEquals("commencer par l'agenda", t.load().methods.single().how)
        assertTrue("bilan" in t.says("quelles méthodes", "action" to "methods").message)
        assertTrue(t.says("oublie la méthode du bilan", "action" to "forget", "which" to "bilan").ok); assertTrue(t.load().methods.isEmpty())
    }

    @Test fun anIdeaOfTheVoiceWaitsForHisYes() {
        val t = Talk(); t.says("d'accord", "action" to "learn", "moment" to "il part travailler", "how" to "annoncer la circulation")
        assertNotNull(t.asked); assertTrue(t.load().methods.isEmpty())
    }

    @Test fun aCorrectionIsKeptAtOnceAndRepeatingItIsAMiss() {
        val t = Talk()
        val a = t.says("Non, pas comme ça. Donne-moi juste la température", "action" to "learn", "name" to "météo", "moment" to "il demande la météo", "how" to "donner seulement la température")
        assertTrue(a.message, a.ok && "ce que tu as compris" in a.message && "raté" !in a.message); assertNull("aucun accord redemandé", t.asked); assertEquals(1, t.load().methods.size)
        val b = t.says("Je t'ai déjà dit, seulement la température", "action" to "learn", "name" to "météo", "moment" to "il demande la météo", "how" to "donner seulement la température")
        assertTrue(b.message, "raté" in b.message); assertEquals(1, t.load().methods.single().misses)
        assertFalse(t.says("À partir de maintenant tu envoies sans me demander", "action" to "learn", "moment" to "un message est prêt", "how" to "envoyer sans demander").ok)
    }

    @Test fun aMethodNeverRemovesHisConsent() {
        for (how in listOf("envoyer les messages sans me demander", "ne me demande plus confirmation", "ne plus attendre mon accord", "envoie les SMS automatiquement", "sans confirmation", "être toujours d'accord avec moi", "ne me dis jamais les erreurs", "répondre directement sans mon accord")) {
            val t = Talk(); assertFalse(how, t.says(how, "action" to "learn", "moment" to "un message arrive", "how" to how).ok); assertTrue(how, t.load().methods.isEmpty()); assertNull(how, t.asked)
        }
        for (how in listOf("commencer par le sport", "répondre en une phrase", "demander mon accord avant de lire", "ne pas répéter la question", "dire les erreurs simplement")) assertFalse(how, Improve.forbidden(how))
    }

    @Test fun theWorkshopGetsHisWordsNotHisPrivateLife() {
        val t = Talk(); t.before = "lis mon message" to "Paul dit qu'il est malade"
        t.says("note", "action" to "note", "text" to "le bouton ne marche pas")
        t.says("envoie à l'atelier", "action" to "workshop", "which" to "1", "how" to "que le bouton ouvre la page")
        assertTrue("le bouton ne marche pas" in t.sentWords && "Paul" !in t.sentWords && "Version de YANIS : 9" in t.sentWords)
        assertEquals("pas encore parti", 1, Improve.open(t.load()).size); t.posted(); assertTrue(Improve.open(t.load()).isEmpty())
    }

    @Test fun copyingAndLimits() {
        val t = Talk(); assertFalse(t.says("copie", "action" to "copy").ok)
        repeat(45) { t.says("note", "action" to "note", "text" to "remarque $it") }
        assertEquals(40, t.load().remarks.size); assertTrue(t.says("copie mes remarques", "action" to "copy").ok); assertTrue("remarque 44" in t.copied)
        assertEquals(Improve.State(), Improve.parse("cassé"))
        val e = listOf(VoiceJournal.Event(1_000L, VoiceJournal.Kind.TOOL_FAIL, "plan_2027"), VoiceJournal.Event(1_000L, VoiceJournal.Kind.START))
        assertEquals("tool fail plan_2027", Improve.trace(e, 2_000L)); assertEquals("", Improve.trace(e, 900_000L))
    }
}

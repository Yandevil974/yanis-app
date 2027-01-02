package com.yanis.arc.voice.gemini

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.Base64

/** La chaîne entière d'une séance, avec de la musique tout du long : Fitness -> chrono -> ligne de la séance -> haut-parleur. */
class SportAnnouncerTest {
    /** Temps simulé : les attentes sont rejouées dans l'ordre. */
    private class World {
        var now = 1_000_000L
        private val todo = ArrayList<Triple<Long, Int, () -> Unit>>(); private var n = 0
        val played = ArrayList<String>(); var completes = 0; val notes = ArrayList<String>(); val told = ArrayList<String>()
        val sent = ArrayList<Pair<Long, String>>(); var dials = 0; var listener: GeminiLiveConnection.Listener? = null
        var answers = true; var refuses = false
        fun later(ms: Long, f: () -> Unit) { todo.add(Triple(now + ms, n++, f)) }
        fun run(until: Long) { while (true) { val t = todo.filter { it.first <= until }.minWithOrNull(compareBy({ it.first }, { it.second })) ?: break; todo.remove(t); now = maxOf(now, t.first); t.third() }; now = until }
        val lane = VoiceLane({ played.add(String(it)) }, { completes++ })
        fun audio(s: String) = GeminiLiveProtocol.parse("""{"serverContent":{"modelTurn":{"parts":[{"inlineData":{"mimeType":"audio/pcm;rate=24000","data":"${Base64.getEncoder().encodeToString(s.toByteArray())}"}}]}}}""")
        val done = GeminiLiveProtocol.parse("""{"serverContent":{"turnComplete":true}}""")
        val voice = SportAnnouncer({ l -> dials++; listener = l; later(400L) { if (refuses) l.onClosed("quota") else l.onReady() }
            object : SportAnnouncer.Link {
                override fun say(text: String): Boolean { sent.add(now to text); if (answers) { later(600L) { l.onEvent(audio("A${sent.size}")) }; later(3_000L) { l.onEvent(done) } }; return true }
                override fun note(text: String): Boolean = told.add(text)
                override fun stop() {}
            } }, { ms, f -> later(ms, f) }, { now }, lane, { t, _ -> notes.add(t) })
    }

    private fun drill(t0: Long, vararg s: Pair<String, Int>): JSONObject {
        var end = t0; val a = JSONArray()
        s.forEach { (n, sec) -> end += sec * 1000L; a.put(JSONObject().put("name", n).put("instruction", "Geste de $n").put("seconds", sec).put("endsAt", end)) }
        return JSONObject().put("id", "w").put("title", "Échauffement").put("steps", a)
    }

    @Test fun echauffementEtRepos_avecMusiqueSansFin() {
        val w = World(); val v = SportVoice(); val t0 = w.now + 5_000L
        val d = drill(t0, "Marche" to 40, "Bras" to 40, "Buste" to 40)
        val rest = t0 + 260_000L
        var misses = 0
        while (w.now < rest + 15_000L) {
            // Le bruit ne laisse jamais de calme ; Fitness est pourtant regardée.
            assertTrue(SportVoice.looks(calm = false, training = false, fitness = true))
            w.voice.keep()
            val resting = w.now >= rest - 120_000L && w.now < rest
            v.update(if (resting) rest else 0L, "Squat, série 2 sur 4.", if (w.now in t0 until t0 + 120_000L) d else null, w.now)
            v.due(w.now)?.let { if (!w.voice.say(it) {}) misses++ }
            w.run(w.now + 1_000L)
        }
        val said = w.sent.map { it.second }
        assertEquals(0, misses)
        listOf("Marche", "Bras", "Buste").forEachIndexed { i, n ->
            val at = w.sent.first { "Geste de $n" in it.second }.first
            assertTrue("$n à l'heure : ${at - t0 - i * 40_000L}", at - t0 - i * 40_000L in 0L..1_500L)
        }
        assertEquals(1, said.count { "échauffement : terminé" in it })
        assertTrue(said.toString(), said.any { "repos restant : une minute." in it } && said.any { "trente secondes" in it } && said.any { "15 secondes" in it })
        assertTrue("le départ, même si Fitness efface le repos à la seconde zéro", said.any { "repos : fini" in it })
        assertEquals("tout a été entendu", said.size, w.played.size)
        assertEquals(1, w.dials)
    }

    @Test fun ligneMuette_laConversationPrendLeRelais() {
        val w = World(); w.voice.keep(); w.run(w.now + 500L); w.answers = false
        var lost = 0
        assertTrue(w.voice.say("x") { lost++ }); assertFalse("une seule annonce à la fois", w.voice.say("y") {})
        w.run(w.now + 4_000L); assertEquals(1, lost); assertFalse(w.voice.busy); assertFalse(w.lane.busy)
        w.run(w.now + 3_000L); w.voice.keep(); w.run(w.now + 500L); w.answers = true; assertEquals(2, w.dials); assertTrue(w.voice.say("z") { lost++ })
        w.run(w.now + 30_000L); assertEquals(1, lost); assertFalse(w.voice.busy)
    }

    @Test fun coupureEnPleineAnnonce_etRefusRepetes() {
        val w = World(); w.voice.keep(); w.run(w.now + 500L); w.answers = false; var lost = 0
        w.voice.say("x") { lost++ }; w.listener!!.onClosed("réseau"); w.run(w.now + 10_000L); assertEquals(1, lost)
        w.refuses = true; repeat(600) { w.voice.keep(); w.run(w.now + 2_000L) }
        assertTrue("n'insiste pas sans fin : ${w.dials}", w.dials in 5..11); assertFalse(w.voice.open); assertFalse(w.voice.say("y") { lost++ }); assertEquals(1, lost)
    }

    @Test fun reponsePendantAnnonce_attendEntiere() {
        val w = World(); val l = w.lane
        assertFalse(l.hold("avant".toByteArray())); l.begin(); l.announce("A".toByteArray())
        assertTrue(l.hold("r1".toByteArray())); assertTrue(l.hold("r2".toByteArray())); assertTrue(l.holdDone()); l.announce("B".toByteArray())
        assertEquals(listOf("A", "B"), w.played); l.end(); assertEquals(listOf("A", "B", "r1", "r2"), w.played); assertEquals(2, w.completes)
        l.begin(); l.hold("vieux".toByteArray()); assertTrue(l.holdCut()); l.end(); assertEquals(4, w.played.size); assertFalse(l.holdCut())
    }

    @Test fun laVoixDeSeanceLeConnait_etRetientCeQuElleDit() {
        val about = "Portrait, ses goûts : aime les phrases directes"
        assertTrue(SportAnnouncer.instruction("", about).contains("phrases directes"))
        val w = World(); val heard = ArrayList<String>(); w.voice.spoke = { heard += it }
        w.voice.keep(); w.run(w.now + 500L); w.answers = false; w.voice.say("x") {}
        w.listener!!.onEvent(GeminiLiveProtocol.parse("""{"serverContent":{"outputTranscription":{"text":"Allez, c'est reparti."},"modelTurn":{"parts":[{"inlineData":{"mimeType":"audio/pcm;rate=24000","data":"QUI="}}]}}}"""))
        w.listener!!.onEvent(GeminiLiveProtocol.parse("""{"serverContent":{"turnComplete":true}}""")); w.run(w.now + 100L)
        assertEquals(listOf("Allez, c'est reparti."), heard)
    }

    @Test fun lesDeuxVoixSeTiennentAuCourant() {
        val n = SideNotes(); n.add("Trente secondes [x], Monsieur."); assertNull("pas pendant qu'il parle", n.take(false))
        val t = n.take(true)!!; assertTrue(t.contains("Trente secondes") && t.contains("ne réponds pas") && !t.contains("[x]")); assertNull(n.take(true))
        n.answered(); assertFalse(n.silent()); n.add("A"); n.take(true); assertTrue("muet après une note", n.silent()); n.add("B"); assertNull(n.take(true))
        assertFalse(JSONObject(GeminiLiveProtocol.clientText("x", false)).getJSONObject("clientContent").getBoolean("turnComplete"))
        assertTrue(JSONObject(GeminiLiveProtocol.clientText("x")).getJSONObject("clientContent").getBoolean("turnComplete"))

        val w = World(); w.voice.know("avant", "ouverture"); w.voice.keep(); w.run(w.now + 500L)
        w.voice.say("x") {}; w.voice.know("j'ai mal dormi", "On y va doucement"); assertTrue("rien pendant l'annonce", w.told.isEmpty())
        w.run(w.now + 4_000L); assertEquals(1, w.told.size); assertTrue("On y va doucement" in w.told[0] && "avant" !in w.told[0])
    }

    @Test fun essaiDUneMinute() {
        val v = SportVoice(); val t0 = 50_000L; val said = ArrayList<String>()
        for (s in 0..60) { val now = t0 + s * 1000L; v.update(0L, "", SportVoice.rehearsal(t0), now); v.due(now)?.let { said += it } }
        assertEquals(4, said.size); assertTrue("Marche sur place" in said[0] && "Rotations" in said[2] && "terminé" in said[3])
        assertTrue(said.all { SportVoice.announces(it) }); assertFalse(SportVoice.announces("[SYSTÈME] Moment calme."))
        assertFalse(SportAnnouncer.instruction("").contains("valide"))
    }
}

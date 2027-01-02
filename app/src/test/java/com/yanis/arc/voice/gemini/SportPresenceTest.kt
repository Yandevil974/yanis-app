package com.yanis.arc.voice.gemini

import com.yanis.arc.control.SportCoach
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SportPresenceTest {
    private val base = SportPresence.live(JSONObject("""{"live":{"id":"w1","name":"Bilan 1RM","rmTest":false,"index":0,"exercise":"Squat","cue":"","set":1,"sets":4,"kg":100,"unit":"","reps":"6 à 8","seconds":null,"made":0,"finished":false,"restUntil":null,"restPaused":false,"best":130,"last":null,"next":"Couché","tip":"Gaine","suspended":false}}"""))!!
    private val t = 1_000_000L

    @Test fun annonceDebut_puisSeTait() {
        val p = SportPresence()
        val first = p.step(base, t, 0L, "motivant")
        assertTrue(first!!.contains("Bilan 1RM") && first.contains("100 kilos") && first.contains("6 à 8 répétitions"))
        assertNull(p.step(base, t + 3_000, 0L, "motivant"))
    }
    @Test fun serieAEcran_encourage_mais_pas_apres_la_voix() {
        val done = base.copy(made = 1, set = 2, lastKg = 100.0, lastReps = 6, restUntil = t + 100_000)
        val p = SportPresence(); p.step(base, t, 0L, "dur")
        val cue = p.step(done, t + 40_000, 0L, "dur")
        assertTrue(cue!!.contains("série notée") && cue.contains("ton dur") && cue.contains("1 min 0 s"))
        val q = SportPresence(); q.step(base, t, 0L, "dur")
        assertNull(q.step(done, t + 40_000, t + 39_000, "dur"))
    }
    @Test fun record_et_finDeRepos_une_seule_fois() {
        val p = SportPresence(); p.step(base, t, 0L, "calme")
        val done = base.copy(made = 1, set = 2, lastKg = 120.0, lastReps = 6, restUntil = t + 100_000)
        assertTrue(p.step(done, t + 40_000, t + 39_000, "calme")!!.contains("RECORD"))
        assertNull(p.step(done, t + 60_000, 0L, "calme"))
        assertNull(p.step(done, t + 75_000, 0L, "calme"))
        assertNull(p.step(done, t + 95_000, 0L, "calme"))
    }
    @Test fun pasDeRecordCompareAuMauvaisExercice() {
        val p = SportPresence(); p.step(base, t, 0L, "calme")
        val moved = base.copy(made = 1, index = 1, exercise = "Curl", best = 40.0, lastKg = 100.0, lastReps = 6)
        assertFalse(p.step(moved, t + 40_000, 0L, "calme")!!.contains("RECORD"))
    }
    @Test fun fin_et_suspension() {
        val p = SportPresence(); p.step(base, t, 0L, "calme")
        assertNull(p.step(base.copy(suspended = true, made = 1), t + 5_000, 0L, "calme"))
        val end = base.copy(made = 4, finished = true)
        assertTrue(p.step(end, t + 9_000, 0L, "calme")!!.contains("terminer la séance"))
        assertNull(p.step(end, t + 12_000, 0L, "calme"))
        assertNull(SportPresence.live(JSONObject("{}")))
    }
    @Test fun lesActionsDeGeminiSontLuesOuRefusees() {
        val one = """[{"do":"delete","date":"aujourd'hui"}]"""
        assertEquals(1, SportCoach.edits(one)!!.length())
        assertEquals(1, SportCoach.edits("```json\n$one\n```")!!.length())
        assertEquals(1, SportCoach.edits("""{"do":"delete","date":"demain"}""")!!.length())
        assertEquals(1, SportCoach.edits("""{"changes":$one}""")!!.length())
        for (bad in listOf("", "efface", "[]", """[{"date":"x"}]""", "[1]")) assertNull(bad, SportCoach.edits(bad))
        assertTrue(SportCoach.url("edit", "y1", mapOf("json" to one, "dry" to "1", "autre" to "x"))!!.let { "do=edit" in it && "dry=1" in it && "autre" !in it })
    }
    @Test fun motDuMatin() {
        val r = JSONObject("""{"active":true,"date":"2026-12-27","weekPoint":"Semaine : 3 séances.","insights":[{"key":"record","text":"Un record est à portée, sa meilleure marque est 100.","ask":""}],"shopping":[]}""")
        assertTrue(SportCoach.morning(r, "2026-12-27", true).let { "votre meilleure" in it && "3 séances" in it && it.endsWith("?") })
        assertEquals("", SportCoach.morning(r, "2026-12-28", true))
    }
    @Test fun ressentiDemande_seulementQuandFitnessLAttend() {
        val p = SportPresence(); p.step(base, t, 0L, "calme")
        val done = base.copy(made = 4, index = 1, exercise = "Curl", ask = "Squat", lastKg = 90.0, lastReps = 6)
        val cue = p.step(done, t + 20_000, 0L, "calme")!!
        assertTrue(cue.contains("son ressenti sur Squat") && !cue.contains("comment ?") && cue.contains("feel"))
        val q = SportPresence(); q.step(base, t, 0L, "calme")
        assertNull("la dernière question passe avant les félicitations", q.step(base.copy(finished = true, ask = "Squat"), t + 4_000, 0L, "calme"))
    }
    @Test fun chargeProposee_attendUnOui() {
        val cue = SportPresence().step(base.copy(offer = "Je te propose 102,5 kilos au lieu de 100."), t, 0L, "calme")!!
        assertTrue(cue.contains("pas encore acceptée") && cue.contains("load"))
    }
    @Test fun chrono_yanisSeTaitPendantLesAnnonces() {
        val end = t + 90_000
        fun at(left: Double) = end - (left * 1000).toLong()
        for (x in listOf(60.0, 59.0, 30.0, 29.0, 15.0, 13.5, 5.0, 3.0, 0.0, -1.0)) assertTrue("$x", SportClock.speaking(at(x), end))
        for (x in listOf(80.0, 57.0, 45.0, 25.0, 10.0, -3.0)) assertFalse("$x", SportClock.speaking(at(x), end))
        for (x in listOf(66.0, 36.0, 21.0, 11.0, 2.0)) assertTrue("trop près : $x", SportClock.near(at(x), end))
        for (x in listOf(80.0, 50.0, 25.0, -5.0)) assertFalse("$x", SportClock.near(at(x), end))
        assertFalse(SportClock.speaking(t, 0L)); assertFalse(SportClock.near(t, 0L))
    }
    @Test fun uneSerieDemandeUnVraiOui() {
        for (x in listOf("oui", "Ouais", "oui valide", "c'est bon", "je confirme")) assertTrue(x, GeminiConfirmation.isClearYes(x))
        for (x in listOf("ok", "go", "parfait", "vas-y", "dix", "allez", "")) assertFalse(x, GeminiConfirmation.isClearYes(x))
        var now = 0L; var ran = 0
        val c = GeminiConfirmation(now = { now })
        c.create("Curl, série 2 sur 4 : 10 répétitions à 14 kilos", clearYes = true) { ran++; "ok" }
        c.hear("oui"); assertEquals("dit avant la relecture", GeminiConfirmation.Status.WAITING, c.confirm().status)
        c.arm(); now += 1_000; c.hear("ok go"); assertEquals(GeminiConfirmation.Status.WAITING, c.confirm().status)
        assertEquals("jamais deviné", GeminiConfirmation.Status.WAITING, c.forceConfirm(0L).status)
        c.hear("oui"); assertEquals(GeminiConfirmation.Status.CONFIRMED, c.confirm().status); assertEquals(1, ran)
        c.create("x", clearYes = true) { ran++; "ok" }; c.arm(); now += 1_000; c.hear("non, onze"); assertEquals(GeminiConfirmation.Status.CANCELLED, c.confirm().status); assertEquals(1, ran)
    }
    @Test fun commandesDeSerie() {
        assertEquals("yanisfit://cmd/coach?do=set&id=abcd&reps=10&dry=1", SportCoach.url("set", "abcd", mapOf("reps" to "10", "dry" to "1")))
        assertEquals("yanisfit://cmd/coach?do=feel&id=abcd&feel=right", SportCoach.url("feel", "abcd", mapOf("feel" to "right")))
        val rules = GeminiTools.instruction(java.time.ZonedDateTime.now())
        assertTrue("Je note" in rules && "Je valide" !in rules && "Monsieur" in rules && "vouvoies" in rules && "RPE" in rules && "vaut accord" !in rules && "sport_do say" !in rules)
    }

    @Test fun chronoDit_uneFoisChacun() {
        val v = SportVoice(); v.update(t + 120_000, "Leg curl, série 2 sur 4.", null, t)
        assertNull(v.due(t + 10_000))
        assertTrue(v.due(t + 30_000)!!.contains("une minute trente"))
        assertNull(v.due(t + 31_000))
        assertTrue(v.due(t + 60_000)!!.contains("repos restant : une minute."))
        assertTrue(v.due(t + 90_000)!!.contains("trente secondes"))
        assertTrue(v.due(t + 105_000)!!.let { "15 secondes" in it && "prépare" in it })
        assertTrue(v.due(t + 120_000)!!.contains("Leg curl, série 2"))
        assertNull(v.due(t + 121_000))
        val short = SportVoice(); short.update(t + 45_000, "", null, t)
        assertNull("repos court : pas d'annonce impossible", short.due(t + 1_000))
    }
    @Test fun echauffement_decrit_puis_suivant() {
        val d = JSONObject("""{"id":"d1","title":"Échauffement","steps":[{"name":"Vélo","instruction":"Facile","seconds":60,"endsAt":${t + 60_000}},{"name":"Cercles","instruction":"Lents","seconds":30,"endsAt":${t + 90_000}}]}""")
        val v = SportVoice(); v.update(0L, "", d, t)
        assertTrue(v.due(t + 1_000)!!.contains("Vélo"))
        assertNull(v.due(t + 2_000))
        v.update(0L, "", d, t + 30_000) // même déroulé relu : on continue
        assertTrue(v.due(t + 61_000)!!.let { "exercice suivant" in it && "Cercles" in it })
        assertTrue(v.due(t + 91_000)!!.contains("terminé"))
        assertNull(v.due(t + 92_000))
        val stopped = SportVoice(); stopped.update(0L, "", d, t); stopped.due(t + 1_000); stopped.update(0L, "", null, t + 10_000)
        assertNull("arrêté dans Fitness", stopped.due(t + 61_000))
    }
    @Test fun uneQuestionNEstPasUneSerie() {
        for (q in listOf("combien de répétitions je dois faire ?", "combien de séries", "quelle charge ?")) assertTrue(q, SportVoice.isQuestion(q))
        for (q in listOf("fini, dix", "c'est fait, 8 répétitions", "dix à quatorze")) assertFalse(q, SportVoice.isQuestion(q))
        assertFalse("sa propre question n'est pas un oui", GeminiConfirmation.isClearYes("8 répétitions je valide ?"))
    }

    @Test fun unOuiCoupeEnDeuxEstEntendu_etLaSerieAttendPlusLongtemps() {
        var now = 0L; var ran = 0
        val c = GeminiConfirmation(now = { now })
        c.create("Squat : 8 répétitions à 100 kilos", clearYes = true, ttl = 240_000L) { ran++; "ok" }
        c.arm(); now += 150_000; c.hear("ou"); c.hear("i")
        assertEquals(GeminiConfirmation.Status.CONFIRMED, c.confirm().status); assertEquals(1, ran)
        assertTrue(com.yanis.arc.control.SportCoach.url("complete", "abcd", mapOf("name" to "bilan", "dry" to "1"))!!.contains("do=complete"))
    }

    @Test fun unOuiSeulNAnnoncePasDeSerie() {
        for (no in listOf("", "oui", "oui je valide", "juste", "tout à fait", "pas encore fait")) assertFalse(no, SportVoice.claimsSet(no))
        for (ok in listOf("fini", "c'est fait", "10 répétitions", "dix", "c'est bon", "raté")) assertTrue(ok, SportVoice.claimsSet(ok))
    }

    @Test fun apresSonOui_leRessentiEstImpose() {
        val said = SportVoice.afterYes("Série 3 sur 3 notée. Leg curl, c'était comment ? Facile, juste ou dur ?")
        assertTrue(said.contains("OBLIGATOIREMENT") && said.contains("Série 3 sur 3"))
    }

    @Test fun apresUneCoupure_ilRepritLExerciceGuide() {
        val d = JSONObject("""{"id":"d2","title":"Étirements guidés","steps":[{"name":"Mollets","instruction":"Doux","seconds":60,"endsAt":${t + 60_000}}]}""")
        val v = SportVoice(); v.update(0L, "", d, t)
        assertTrue(v.due(t + 1_000)!!.contains("les étirements commencent, premier exercice : Mollets, 1 minute"))
        v.resume()
        assertTrue(v.due(t + 20_000)!!.contains("le chrono reprend sur Mollets"))
    }

    @Test fun nouvelleConversation_laSeanceEnCoursEstRappelee() {
        val p = SportPresence()
        val live = SportPresence.Live("w", 2, 0, "Leg curl", "", 3, 4, 35.0, "", "8", 0L, false, false, false, "", null, null, 0, 0L, "", "Jambes")
        p.step(live, t, 0L, "calme"); p.resume(t + 1_000)
        val said = p.step(live, t + 2_000, 0L, "calme")!!
        assertTrue(said, said.contains("Leg curl, série 3 sur 4"))
        assertNull(p.step(live, t + 5_000, 0L, "calme"))
    }
}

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
        assertTrue(p.step(done, t + 90_000, 0L, "calme")!!.contains("repos presque fini"))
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
        assertTrue(p.step(end, t + 9_000, 0L, "calme")!!.contains("effort de 1 à 10"))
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
        assertTrue(SportCoach.morning(r, "2026-12-27", true).let { "ta meilleure" in it && "3 séances" in it && it.endsWith("?") })
        assertEquals("", SportCoach.morning(r, "2026-12-28", true))
    }
}

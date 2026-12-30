package com.yanis.arc.voice.gemini

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SportFlowTest {
    private val t = 10_000_000L
    private fun live(extra: String) = JSONObject("""{"live":{"id":"w1","name":"Dos","exercise":"Tirage","set":1,"sets":4,"kg":40,"reps":"8 à 10","seconds":null,"all":8,$extra}}""")

    @Test fun ouverture_puis_echauffement() {
        val f = SportFlow()
        val r = JSONObject("""{"live":null,"openedAt":${t - 5_000},"todo":{"id":"s1","name":"Dos","resume":false}}""")
        val a = f.ask(r, t)!!
        assertEquals(SportFlow.Kind.START, a.kind); assertTrue(a.say.contains("échauffement"))
        assertNull("une seule fois", f.ask(r, t + 10_000))
        assertNull("ouverte depuis longtemps", SportFlow().ask(r, t + 600_000))
        assertNull(f.ask(JSONObject("""{"live":null,"openedAt":$t,"todo":null}"""), t))
    }
    @Test fun seanceOuverte_echauffementPasFait() {
        val f = SportFlow()
        val r = live(""""made":0,"warm":false,"fresh":true,"finished":false,"stretched":false""")
        val a = f.ask(r, t)!!
        assertEquals(SportFlow.Kind.WARMUP, a.kind); assertTrue(a.no.contains("Tirage") && a.no.contains("40 kilos"))
        assertNull(f.ask(r, t + 5_000))
        assertNull(SportFlow().ask(live(""""made":0,"warm":true,"fresh":true,"finished":false"""), t))
        assertNull("ancienne version de Fitness", SportFlow().ask(live(""""made":0,"finished":false"""), t))
        assertNull(SportFlow().ask(r.put("drill", JSONObject("{}")), t))
    }
    @Test fun finDesSeries_ressentiPuisEtirements_puisEnregistree() {
        val f = SportFlow()
        val waiting = live(""""made":8,"warm":true,"finished":true,"stretched":false,"ask":"Tirage"""")
        assertNull("ressenti d'abord", f.ask(waiting, t))
        val ready = live(""""made":8,"warm":true,"finished":true,"stretched":false,"ask":null""")
        assertEquals(SportFlow.Kind.STRETCH, f.ask(ready, t + 5_000)!!.kind)
        assertNull(f.ask(ready, t + 9_000))
        val end = JSONObject("""{"live":null,"history":[{"id":"w1","name":"Dos","status":"completed"}]}""")
        assertTrue(f.news(end, t + 400_000, t)!!.contains("enregistrée"))
        assertNull(f.news(end, t + 401_000, t))
        val g = SportFlow(); g.ask(ready, t)
        assertNull("terminée à la voix : déjà dit", g.news(end, t + 60_000, t + 50_000))
    }
    @Test fun etirementsFinis_seriesManquantes() {
        val f = SportFlow()
        val r = live(""""made":6,"warm":true,"finished":false,"stretched":true""")
        assertTrue(f.news(r, t, 0L)!!.contains("2 séries"))
        assertNull(f.news(r, t + 3_000, 0L))
    }
    @Test fun annonceCoupee_redite_deuxFoisAuPlus() {
        val d = SportDelivery()
        d.sent("A", t); d.voice(); d.ended(t + 3_000); assertNull(d.lost(t + 20_000))
        d.sent("A", t); d.cut(0, t + 300)
        assertNull(d.lost(t + 500)); assertEquals("A", d.lost(t + 2_000)); assertNull(d.lost(t + 9_000))
        d.sent("A", t, true); d.voice(); d.cut(2_500, t + 900); d.voice()
        assertEquals("coupée au milieu", "A", d.lost(t + 3_000))
        d.sent("A", t, true); assertNull("trois fois, ça suffit", d.lost(t + 6_000))
        d.sent("A", t); d.voice(); d.cut(200, t + 900); assertNull("presque finie", d.lost(t + 9_000))
        d.sent("A", t); assertEquals("muet", "A", d.lost(t + 6_000))
    }
    @Test fun reponseAuBruit_nEstPasLannonce() {
        val say = "[SYSTÈME] Chrono de séance : il reste 30 secondes de repos."
        val d = SportDelivery()
        d.sent(say, t); d.cut(0, t + 200); d.voice(); d.ended(t + 2_000, "Oui, Monsieur ?")
        assertEquals(say, d.lost(t + 4_000))
        d.sent(say, t); d.cut(0, t + 200); d.voice(); d.ended(t + 2_000, "Plus que trente secondes.")
        assertNull(d.lost(t + 9_000))
        val drill = "[SYSTÈME] Séance guidée, exercice 2 sur 5 : on passe au suivant : Rotations d'épaules, 30 secondes. Annonce-le"
        assertFalse(SportDelivery.covers(drill, "Oui, je vous écoute.")); assertTrue(SportDelivery.covers(drill, "Au tour des rotations !"))
    }
    @Test fun tempsExactAuMomentDeParler() {
        val v = SportVoice(); v.update(t + 60_000, "Squat, série 2 sur 4.", null, t)
        val a = v.due(t)!!
        assertEquals(a, v.fresh(a, t + 1_000))
        val b = v.fresh(a, t + 15_000)!!
        assertTrue(b, b.contains("45 secondes"))
        assertNull("la suivante arrive", v.fresh(b, t + 57_000))
        val c = v.due(t + 60_100)!!
        assertTrue(c.contains("Squat")); assertNull(v.fresh(b, t + 61_000)); assertTrue(v.fresh(c, t + 66_000)!!.contains("fini"))
        assertEquals("autre", v.fresh("autre", t))
    }
    @Test fun etapeGuidee_redite_saufDepassee_puisMusculation() {
        val v = SportVoice()
        v.update(0L, "Tirage, série 1 sur 4.", JSONObject("""{"id":"d","title":"Échauffement","steps":[{"name":"Vélo","instruction":"","seconds":60,"endsAt":${t + 60_000}},{"name":"Bras","instruction":"","seconds":30,"endsAt":${t + 90_000}}]}"""), t)
        val a = v.due(t)!!
        assertEquals(a, v.fresh(a, t + 8_000)); assertNull(v.fresh(a, t + 61_000))
        v.due(t + 60_100)
        assertTrue(v.due(t + 90_100)!!.let { it.contains("terminé") && it.contains("Tirage") })
    }
    @Test fun filtre_enAttente_bruitCoupe_voixPasse() {
        val g = GeminiNoiseGate()
        fun chunk(level: Int) = ByteArray(1280).also { for (i in it.indices step 2) { it[i] = (level and 0xff).toByte(); it[i + 1] = (level shr 8).toByte() } }
        repeat(50) { g.process(chunk(200), false) }
        assertTrue(g.process(chunk(400), false, true).all { b -> b.all { it.toInt() == 0 } })
        g.process(chunk(4000), false, true); g.process(chunk(400), false, true)
        repeat(3) { assertTrue(g.process(chunk(4000), false, true).isEmpty()) }
        assertEquals(4, g.process(chunk(4000), false, true).size)
        assertEquals(1, g.process(chunk(300), false).size)
    }
}

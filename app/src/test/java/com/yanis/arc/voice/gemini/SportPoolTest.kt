package com.yanis.arc.voice.gemini

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SportPoolTest {
    private val t0 = 10_000_000L
    private fun drill(vararg s: Pair<String, Int>): JSONObject {
        var end = t0; val a = JSONArray()
        s.forEach { (n, sec) -> end += sec * 1000L; a.put(JSONObject().put("name", n).put("instruction", "").put("seconds", sec).put("endsAt", end)) }
        return JSONObject().put("id", "p1").put("title", "Aqua Tabata").put("steps", a)
    }
    /** Toute la séance, un regard par seconde : chaque étape est annoncée ou lancée, et la fin n'arrive qu'à la fin. */
    @Test fun tabata_entier() {
        val steps = arrayListOf("Échauffement — marche aquatique" to 120)
        repeat(4) { c -> steps += "Tabata ${c + 1}/4 — en place" to 5; repeat(8) { i -> steps += "Mouvement $i — EFFORT" to 20; steps += "Repos" to 10 } }
        val d = drill(*steps.toTypedArray()); val v = SportVoice(); val said = ArrayList<Pair<Long, String>>()
        val total = steps.sumOf { it.second }
        for (s in 0..total + 5) { val now = t0 + s * 1000L; v.update(0L, "", d, now); v.due(now)?.let { said += s.toLong() to it } }
        assertEquals(1, said.count { ": terminé." in it.second }); assertTrue(said.last().second.contains("terminé") && said.last().first >= total)
        val guided = said.filter { "Séance guidée" in it.second }
        assertEquals(steps.size, guided.size)
        assertTrue(guided.filter { "20 sur" !in it.second && "EFFORT, 20" in it.second.substringBefore("Ensuite") }.isEmpty())
        assertTrue("départs brefs", guided.count { "départ maintenant" in it.second } >= 32)
        assertTrue(guided.first { "Repos, 10" in it.second }.second.let { "Ensuite : Mouvement 1" in it && "Sept mots" in it })
    }
    @Test fun nageLongue_moitie_puisSuite() {
        val d = drill("Nage statique Z2" to 600, "Retour au calme" to 120); val v = SportVoice(); val said = ArrayList<Pair<Int, String>>()
        for (s in 0..725) { val now = t0 + s * 1000L; v.update(0L, "", d, now); v.due(now)?.let { said += s to it } }
        assertTrue(said[0].second.contains("le geste ou l'allure"))
        assertTrue(said.toString(), said[1].first in 300..302 && "moitié" in said[1].second)
        assertTrue(said[2].first in 584..586 && "Ensuite : Retour au calme" in said[2].second)
        assertTrue(said[3].first == 600 && "départ maintenant" in said[3].second)
        assertTrue(v.nextIn(t0 + 800_000) == null)
    }
    @Test fun echauffement_expliqueEtChronometre() {
        val d = drill("Vélo" to 60, "Bras" to 30).put("title", "Échauffement guidé"); val v = SportVoice()
        v.update(0L, "", d, t0); assertTrue(v.due(t0)!!.contains("comment faire le geste")); assertNull(v.due(t0 + 30_000)); assertTrue("le chrono est dit", v.due(t0 + 46_000)!!.let { "14 secondes" in it && "Ensuite : Bras" in it })
        v.update(0L, "", d, t0 + 60_100); assertTrue(v.due(t0 + 60_100)!!.contains("exercice suivant : Bras"))
    }
    @Test fun proposeePuisEnregistree() {
        val f = SportFlow()
        val a = f.ask(JSONObject("""{"live":null,"openedAt":${t0 - 1000},"todo":{"id":"m","name":"METCON + piscine","resume":false,"cardio":true}}"""), t0)!!
        assertTrue(a.cardio && a.kind == SportFlow.Kind.START && "échauffement" !in a.say)
        val end = JSONObject("""{"live":null,"cardioDone":{"id":"t","name":"Aqua Tabata","minutes":20}}""")
        assertEquals(SportFlow.Kind.SAVE, f.ask(end, t0 + 5_000)!!.kind); assertNull(f.ask(end, t0 + 9_000))
    }
}

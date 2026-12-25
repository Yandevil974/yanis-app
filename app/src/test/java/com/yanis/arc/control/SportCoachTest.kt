package com.yanis.arc.control

import com.yanis.arc.voice.gemini.GeminiTools
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SportCoachTest {
    private val day = "2027-02-15"
    private fun report(extra: String = "") = JSONObject("""{"v":1,"ready":true,"active":true,"date":"$day","profile":"Yanis","id":"elite",
        "phase":{"kind":"build","name":"Construction","week":6,"weeks":10},"nextReview":"2027-03-07",
        "upcoming":[{"name":"Semaine légère et bilan","from":"2027-03-22","weeks":1,"needsYes":false},{"name":"Sèche douce","from":"2027-04-26","weeks":8,"needsYes":true}],
        "muscles":[{"key":"bras","name":"Biceps","own":false,"status":"flat","verdict":"Ça stagne","exercise":"Curl haltères","conditions":"en enchaînement","now":"14 kg par haltère, 10 fois","forecast":"14 à 15 kg par haltère","measures":8,"extraSets":2,"weeklySets":6},
          {"key":"epaules","name":"Épaules","own":false,"status":"up","verdict":"Ça progresse","exercise":"Développé","now":"22 kg, 9 fois","measures":9,"extraSets":0},
          {"key":"jambes","name":"Jambes","own":true,"status":"up","verdict":"C'est toi qui gères","exercise":"Presse","now":"120 kg, 10 fois","forecast":null,"measures":5}],
        "measures":{"weight":{"value":82.5,"date":"$day","delta":0.5},"waist":null},"today":{"choice":"planned","session":"Haut du corps"}$extra}""")
    private fun say(what: String, r: JSONObject? = report()) = SportCoach.spoken(r, what, day).text

    @Test fun commandsAreAClosedList() {
        assertEquals("yanisfit://cmd/coach?do=set&id=abcd&reps=10&feel=easy", SportCoach.url("set", "abcd", linkedMapOf("reps" to "10", "kg" to "", "feel" to "easy", "json" to "x")))
        assertNull(SportCoach.url("delete", "abcd"))
        assertTrue(SportCoach.url("claude", "abcd", mapOf("json" to "{\"a\":\"b c+d\"}"))!!.endsWith("json=%7B%22a%22%3A%22b%20c%2Bd%22%7D"))
    }

    @Test fun feelingsAreUnderstoodOrLeftOut() {
        for (s in listOf("facile", "trop simple", "c'était léger")) assertEquals(s, "easy", SportCoach.feel(s))
        for (s in listOf("juste", "bien", "pas trop dur")) assertEquals(s, "right", SportCoach.feel(s))
        for (s in listOf("dur", "trop lourd", "pas facile", "j'ai raté la fin")) assertEquals(s, "hard", SportCoach.feel(s))
        assertEquals("", SportCoach.feel("")); assertEquals("", SportCoach.feel("je ne sais pas"))
    }

    @Test fun answersAboutOneMuscle() {
        val t = say("où en sont mes biceps ?")
        assertTrue(t, t.contains("en enchaînement") && t.contains("Ça stagne") && t.contains("14 à 15 kg"))
        assertTrue(say("épaules").startsWith("Épaules"))
        assertTrue(say("jambes").contains("c'est l'utilisateur qui gère")); assertFalse(say("jambes").contains("Prévision"))
    }

    @Test fun overviewPlanSessionAndMeasures() {
        val t = say("")
        assertTrue(t, t.contains("Construction, semaine 6 sur 10") && t.contains("En progrès : épaules") && t.contains("À surveiller : biceps") && !t.contains("jambes"))
        assertTrue(say("plan").contains("seulement avec son accord"))
        assertTrue(say("séance").contains("Haut du corps, comme prévu"))
        assertTrue(say("mesures").contains("82,5 kilos, plus 0,5"))
        assertTrue(say("bilan").contains("Pas de bilan en attente"))
    }

    @Test fun nothingIsInventedWithoutFitness() {
        assertFalse(SportCoach.spoken(null, "", day).ok); assertFalse(SportCoach.spoken(JSONObject("""{"ready":true,"active":false}"""), "", day).ok)
        assertTrue(SportCoach.spoken(report(), "", "2027-02-20").text.startsWith("Ces informations datent"))
    }

    @Test fun aWaitingProposalIsReadInFull() {
        val r = report(""","claude":{"title":"Priorité épaules","why":"Elles avancent.","changes":["Épaules : 2 séries de plus par semaine."]}""")
        val t = say("bilan", r)
        assertTrue(t, t.contains("Proposition de Claude : Priorité épaules.") && t.contains("2 séries de plus") && t.contains("s'il accepte"))
        assertTrue(SportCoach.note(r)!!.contains("Priorité épaules")); assertNull(SportCoach.note(report()))
        assertTrue(SportCoach.note(report(""","due":"$day"""")).orEmpty().contains("bilan"))
    }

    @Test fun onlyKnownChangesLeaveClaude() {
        val detail = "```json\n{\"title\":\"T\",\"why\":\"W\",\"changes\":[{\"type\":\"muscle\",\"key\":\"dos\",\"sets\":2,\"cmd\":\"x\"},{\"type\":\"delete\"},{\"type\":\"phase\",\"kind\":\"cut\",\"weeks\":6}]}\n```"
        val j = JSONObject(SportCoach.proposal(detail, "elite")!!)
        assertEquals("elite", j.getString("profile")); assertEquals(2, j.getJSONArray("changes").length()); assertFalse(j.toString().contains("cmd"))
        assertNull(SportCoach.proposal("Tes épaules avancent moins vite.", "elite")); assertNull(SportCoach.proposal("{pas du json}", "elite"))
        assertEquals(0, JSONObject(SportCoach.proposal("{\"title\":\"Rien\",\"changes\":[]}", "elite")!!).getJSONArray("changes").length())
    }

    @Test fun claudeHasNoToolAndKnowsTheRules() {
        val a = ClaudeTermux.coachArguments(false).toList()
        assertEquals("", a[a.indexOf("--tools") + 1]); assertEquals("dontAsk", a[a.indexOf("--permission-mode") + 1])
        assertFalse(a.any { "WebSearch" in it || "bypass" in it || "Bash" in it })
        val role = a[a.indexOf("--append-system-prompt") + 1]
        for (w in listOf("own", "sommeil", "Pas de sèche pour Émilie", "À DIRE", "DÉTAIL")) assertTrue(w, w in role)
        assertTrue(SportCoach.brief(report(), "").contains("Fais mon bilan"))
    }

    @Test fun theVoiceToolIsAnActionAndIsNeverLeftToTheWatch() {
        assertTrue(GeminiTools.isAction(GeminiTools.SPORT_COACH))
        assertFalse(GeminiTools.SPORT_COACH in com.yanis.arc.voice.gemini.GeminiWatchTurn.allowed)
        val t = GeminiTools.instruction(java.time.ZonedDateTime.now())
        assertTrue(t.contains("ne décide rien et ne commente pas son sommeil"))
    }
}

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

    /** Compte rendu réel de Fitness 1.37 pour un programme type, le 26 décembre 2026. */
    private val full = JSONObject("""{"v": 1, "ready": true, "active": true, "date": "2026-12-26", "profile": "Yanis", "id": "elite", "goal": "Plus musclé et dessiné, abdos et biceps en priorité, avec des changements visibles fin juin 2027.", "phase": {"kind": "before", "name": "Pas encore commencé", "starts": "2026-12-28"}, "nextReview": "2027-01-24", "upcoming": [{"name": "Construction", "from": "2026-12-28", "weeks": 12, "needsYes": false}, {"name": "Semaine légère et bilan", "from": "2027-03-22", "weeks": 1, "needsYes": false}, {"name": "Bras, épaules, abdos", "from": "2027-03-29", "weeks": 4, "needsYes": true}], "program": {"goalDate": "2027-06-27", "weeksLeft": 27, "steps": [{"name": "Construction", "what": "Prendre du muscle, haut du corps en priorité.", "from": "2026-12-28", "to": "2027-03-21", "weeks": 12, "needsYes": false, "refused": false}, {"name": "Semaine légère et bilan", "what": "Moitié moins de séries, puis on mesure.", "from": "2027-03-22", "to": "2027-03-28", "weeks": 1, "needsYes": false, "refused": false}, {"name": "Bras, épaules, abdos", "what": "Plus de travail ici, le reste est entretenu.", "from": "2027-03-29", "to": "2027-04-25", "weeks": 4, "needsYes": true, "refused": false}, {"name": "Sèche douce", "what": "Mêmes charges, un peu moins de séries. 1 % du poids par semaine au maximum.", "from": "2027-04-26", "to": "2027-06-20", "weeks": 8, "needsYes": true, "refused": false}, {"name": "Bilan", "what": "Photos et mesures, avant et après.", "from": "2027-06-21", "to": "2027-06-27", "weeks": 1, "needsYes": false, "refused": false}], "reviews": ["2027-01-24", "2027-02-21", "2027-03-28", "2027-04-25", "2027-05-23", "2027-06-27"], "weeks": [{"from": "2026-12-21", "light": false, "days": [{"date": "2026-12-26", "name": "METCON elliptique + piscine"}]}, {"from": "2026-12-28", "light": true, "days": [{"date": "2026-12-28", "name": "Jambes"}, {"date": "2026-12-29", "name": "Pectoraux & dos"}, {"date": "2026-12-31", "name": "Bras & épaules"}]}], "adds": {"from": "2027-01-04", "muscles": [{"name": "Biceps", "before": 8, "after": 10}, {"name": "Triceps", "before": 8, "after": 13}, {"name": "Épaules", "before": 0, "after": 3}, {"name": "Abdos", "before": 4, "after": 5}], "exercises": ["Élévations latérales haltères", "Extensions triceps poulie"]}}, "muscles": []}""")

    @Test fun theGoalAndTheWholeProgramAreSpoken() {
        fun ask(what: String) = SportCoach.spoken(full, what, "2026-12-26").text.also { println("[$what] $it") }
        for (q in listOf("objectif", "mon objectif pour fin juin", "objectif abdos et biceps")) assertTrue(q, ask(q).let { "abdos et biceps en priorité" in it && "27 semaines" in it })
        for (q in listOf("programme", "programme jusqu'à fin juin", "plan", "phases", "planification du travail et échéances")) {
            val t = ask(q)
            for (w in listOf("construction, du 28 décembre au 21 mars, 12 semaines", "sèche douce, du 26 avril au 20 juin", "Seulement si vous dites oui", "Vos bilans : le 24 janvier", "27 juin")) assertTrue("$q / $w : $t", w in t)
            assertFalse(t, "null" in t || ".." in t)
        }
        assertTrue(ask("échéances").let { "le 21 février" in it && "votre accord avant : bras, épaules, abdos, le 29 mars et sèche douce" in it })
        assertTrue(ask("ajouts").let { "triceps, 13 au lieu de 8" in it && "Exercices ajoutés" in it })
        assertTrue(ask("semaine").let { "déjà légère" in it && "lundi, Jambes" in it })
        // Une ancienne version de Fitness n'envoie pas le programme : on lit l'essentiel, sans rien inventer.
        assertTrue(say("programme").contains("Construction, semaine 6 sur 10"))
        assertEquals("yanisfit://cmd/coach?do=build&id=abcd&week=next", SportCoach.url("build", "abcd", mapOf("week" to "next", "kg" to "3")))
    }

    @Test fun claudeMakesTheWholeProgramme() {
        for ((said, key) in listOf("développé couché" to "bench", "squat bulgare" to "bulgarian", "Back squat" to "squat", "soulevé de terre roumain" to "rdl", "soulevé de terre" to "", "curl barre" to "curl", "tractions" to "pullup", "natation" to ""))
            assertEquals(said, key, SportCoach.lift(said))
        val request = JSONObject("""{"today":"2026-12-26","exercises":{},"goal":"g"}""")
        assertTrue(SportCoach.programBrief(request, "plus de biceps").contains("plus de biceps"))
        assertTrue(SportCoach.programBrief(request, "", "Trop peu de jambes.").contains("refusée par l'appli : Trop peu de jambes."))
        val detail = "```json\n{\"title\":\"T\",\"why\":\"W\",\"cmd\":\"x\",\"phases\":[{\"name\":\"A\"}],\"menus\":[]}\n```"
        val j = JSONObject(SportCoach.programJson(detail, "elite")!!)
        assertEquals("elite", j.getString("profile")); assertFalse(j.has("cmd")); assertEquals(1, j.getJSONArray("phases").length())
        assertNull(SportCoach.programJson("{\"title\":\"T\"}", "elite")); assertNull(SportCoach.programJson("{coupé", "elite"))
        val a = ClaudeTermux.programArguments().toList()
        assertEquals("", a[a.indexOf("--tools") + 1]); assertFalse(a.any { "bypass" in it })
        for (w in listOf("GB Performance", "collation", "jambes comprises", "lightWeeks", "Pas de sèche pour Émilie", "À DIRE")) assertTrue(w, w in SportCoach.PROGRAM_ROLE)
    }

    @Test fun theWaitingProgrammeAndTheOldOneAreSpoken() {
        val r = report(""","draft":{"title":"T","text":"26 semaines, dès lundi 28 décembre.","notes":["J'ai retiré une semaine légère."]},"missing":[{"key":"rm","text":"Tes 1RM."}],"planName":"Programme d'origine",
            "strength":[{"lift":"Développé couché barre","kg":100}],"keptPlans":[{"name":"Mon programme d'origine","week":20,"weeks":52}]""")
        for (q in listOf("programme", "lis la proposition")) assertTrue(q, say(q, r).let { "26 semaines" in it && "semaine légère" in it && "s'il l'accepte" in it })
        assertTrue(say("ce qui manque pour le programme", r).contains("Tes 1RM.")); assertTrue(say("mes 1RM", r).contains("développé couché barre, 100 kilos"))
        assertTrue(say("mon ancien programme", r).contains("semaine 20 sur 52")); assertTrue(SportCoach.note(r)!!.contains("attend sa réponse"))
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

    @Test fun leaPrescritEtLeRealiseSeRetrouventDesJoursApres() {
        val r = JSONObject("""{"ready":true,"active":true,"date":"2027-01-01","history":[
            {"date":"2026-12-30","startedOn":"2026-12-29","name":"Jambes","status":"completed","ex":[{"name":"Goblet squat","planned":"3 × 8 à 10 à 40 kg","done":"3 × 9 à 40 kg"},{"name":"Leg curl","planned":"3 × 12 à 35 kg","done":"3 × 12 à 35 kg","auto":3}]},
            {"date":"2026-12-28","name":"Pectoraux","status":"partial","ex":[{"name":"Développé couché","planned":"4 × 8 à 70 kg","done":"2 × 8 à 70 kg"}]}]}""")
        fun say(w: String) = SportCoach.spoken(r, w, "2027-01-01").text
        for (w in listOf("séance de mardi", "charges prescrites il y a trois jours", "séance du 2026-12-30")) assertTrue(w + say(w), say(w).contains("Jambes") && say(w).contains("prescrit 3 × 8 à 10 à 40 kg") && !say(w).contains("Pectoraux"))
        assertTrue(say("squat dernière fois").let { "Goblet squat" in it && "Leg curl" !in it })
        assertTrue(say("charges prescrites pour les pectoraux").contains("réalisé 2 × 8 à 70 kg"))
        assertTrue(say("séance jambes faite").contains("validées d'office"))
        assertTrue(say("séance d'hier").contains("Aucune séance notée"))
        assertFalse(SportCoach.asksPast("agenda de demain"))
    }
}

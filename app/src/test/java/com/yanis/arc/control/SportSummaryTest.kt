package com.yanis.arc.control

import org.junit.Assert.*
import org.junit.Test

class SportSummaryTest {
    private val day = "2026-12-20"

    private fun json(extra: String = "", today: String = "[]", workout: String = """{"active":false}""") =
        """{"v":1,"ready":true,"date":"$day","profile":"Yanis","today":$today,"next":null,"workout":$workout,
            "checkInToday":true,"painToday":false,"nutritionToday":true,"daysSinceWeighIn":2,"daysSincePhoto":10,
            "reminders":[],"findings":[]$extra}"""

    @Test fun notReadyIsReportedHonestly() {
        val s = SportSummary.parse("""{"v":1,"ready":false}""")!!
        assertFalse(s.ready)
        assertTrue(s.spoken(day).contains("rien partagé"))
        assertNull(s.nudge(day))
    }

    @Test fun invalidJsonGivesNull() {
        assertNull(SportSummary.parse(null)); assertNull(SportSummary.parse("")); assertNull(SportSummary.parse("pas du json"))
    }

    @Test fun plannedSessionIsAnnouncedAndCanBeStarted() {
        val s = SportSummary.parse(json(today = """[{"name":"Haut du corps","status":"planned","time":"18:00"}]"""))!!
        assertEquals("Au programme aujourd'hui : Haut du corps à 18:00.", s.spoken(day))
        val n = s.nudge(day)!!
        assertTrue(n.canStart)
        assertEquals("YANIS — séance du jour", n.title)
        assertTrue(n.text.contains("Haut du corps à 18:00"))
    }

    @Test fun doneSessionIsNotProposedAgain() {
        val s = SportSummary.parse(json(today = """[{"name":"Jambes","status":"completed","time":null}]"""))!!
        assertTrue(s.spoken(day).contains("déjà faite"))
        assertNull(s.nudge(day))
    }

    @Test fun activeWorkoutReportsProgressAndIsNotRestarted() {
        val w = """{"active":true,"name":"Dos","exercisesTotal":5,"exercisesDone":2,"setsDone":7,"setsTotal":15,"stopped":false}"""
        val s = SportSummary.parse(json(today = """[{"name":"Dos","status":"planned","time":null}]""", workout = w))!!
        assertTrue(s.spoken(day).contains("2 exercices terminés sur 5, 7 séries sur 15"))
        val n = s.nudge(day)!!
        assertFalse(n.canStart)
    }

    @Test fun painBlocksAnySessionProposal() {
        val s = SportSummary.parse(json(extra = "", today = """[{"name":"Jambes","status":"planned","time":null}]""").replace("\"painToday\":false", "\"painToday\":true"))!!
        assertTrue(s.spoken(day).contains("douleur"))
        assertFalse(s.nudge(day)!!.canStart)
    }

    @Test fun lateWeighInPhotosAndMissingCheckInAreNudged() {
        val s = SportSummary.parse(json().replace("\"daysSinceWeighIn\":2", "\"daysSinceWeighIn\":9").replace("\"daysSincePhoto\":10", "\"daysSincePhoto\":30").replace("\"checkInToday\":true", "\"checkInToday\":false"))!!
        val t = s.nudge(day)!!.text
        assertTrue(t.contains("Bilan du jour")); assertTrue(t.contains("9 jours")); assertTrue(t.contains("30 jours"))
    }

    @Test fun nothingToSayMeansNoNotification() {
        assertNull(SportSummary.parse(json())!!.nudge(day))
    }

    @Test fun staleSummaryIsFlaggedAndNeverNudged() {
        val s = SportSummary.parse(json(today = """[{"name":"Jambes","status":"planned","time":null}]"""))!!
        assertTrue(s.isStale("2026-12-22"))
        assertTrue(s.spoken("2026-12-22").startsWith("Attention : le résumé de l'appli de sport date"))
        assertNull(s.nudge("2026-12-22"))
    }

    @Test fun commandLinksAreClosedAndEncoded() {
        assertEquals("yanisfit://cmd/start", SportBridge.commandUrl("start"))
        assertEquals("yanisfit://cmd/open?page=progress", SportBridge.commandUrl("open", "progress"))
        assertEquals("yanisfit://cmd/say?text=12+r%C3%A9p%C3%A9titions+%C3%A0+40", SportBridge.commandUrl("say", text = "12 répétitions à 40"))
        assertNull(SportBridge.commandUrl("say", text = "   "))
        assertNull(SportBridge.commandUrl("delete"))
    }

    @Test fun spokenPagesMapToKnownPages() {
        assertEquals("progress", SportBridge.pageId("Photos"))
        assertEquals("nutrition", SportBridge.pageId("régime"))
        assertEquals("training", SportBridge.pageId("séance"))
        assertEquals("dashboard", SportBridge.pageId("n'importe quoi"))
        assertEquals("force", SportBridge.pageId("force"))
    }

    private val plans = ""","mealPlans":[
        {"date":"2026-12-20","kcal":2800,"meals":[{"name":"Petit-déjeuner","kcal":800,"items":[["Flocons d'avoine",100]]}]},
        {"date":"2026-12-21","kcal":2935,"meals":[
          {"name":"Petit-déjeuner","kcal":898,"items":[["Œufs entiers",275],["Banane",120]]},
          {"name":"Dîner","kcal":700,"items":[["Saumon",180]]}]}]"""

    @Test fun eveningReadsTomorrowsMealSheetWithQuantities() {
        val s = SportSummary.parse(json(extra = plans))!!
        val t = s.mealsEvening(day)
        assertTrue(t.startsWith("Fiche de repas de demain."))
        assertTrue(t.contains("Petit-déjeuner, 898 calories : œufs entiers 275 grammes, banane 120 grammes."))
        assertTrue(t.contains("Dîner, 700 calories : saumon 180 grammes."))
        assertTrue(t.endsWith("Au total 2935 calories."))
        assertTrue(t.length < 1400)
    }

    @Test fun missingTomorrowPlanIsSaidHonestlyNotInvented() {
        val s = SportSummary.parse(json())!!
        assertTrue(s.mealsEvening(day).contains("Je n'ai pas la fiche de repas de demain"))
        assertNull(s.mealsToday(day))
    }

    @Test fun morningBriefGivesTodaysMealsWithoutQuantities() {
        val s = SportSummary.parse(json(extra = plans))!!
        assertEquals("Petit-déjeuner 800. Total 2800 calories.", s.mealsToday(day))
    }

    @Test fun oldSummaryStillServesTomorrowIfPlanCoversIt() {
        val s = SportSummary.parse(json(extra = plans).replace("2026-12-20\",\"profile", "2026-12-19\",\"profile"))!!
        assertTrue(s.isStale(day))
        assertTrue(s.mealsEvening(day).contains("898 calories"))
    }
}

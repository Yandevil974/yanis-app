package com.yanis.arc.data

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Plan2027Test {
    private val monday = LocalDate.of(2027, 1, 4)

    @Test fun joursEtHeuresDits() {
        assertEquals(6, Plan2027.day("Samedi", monday))
        assertEquals(2, Plan2027.day("demain", monday))
        assertNull(Plan2027.day("bientôt", monday))
        assertEquals(1170, Plan2027.minutes("19 h 30"))
        assertEquals(1140, Plan2027.minutes("19h"))
        assertEquals(600, Plan2027.minutes("le matin"))
        assertEquals(900, Plan2027.minutes("après-midi"))
        assertNull(Plan2027.minutes("plus tard"))
    }

    @Test fun planLuEtRelu() {
        val goals = Plan2027.goals("""[{"title":"Sport","why":"tenir","steps":["a","b"]},{"title":""},{"title":"Voyage"}]""")
        assertEquals(listOf("Sport", "Voyage"), goals.map { it.title })
        val blocks = Plan2027.blocks("""[{"day":"lundi","time":"18h","title":"Sport"},{"day":"?","time":"9h","title":"x"}]""", monday)
        assertEquals(listOf(Plan2027.Block(1, "18:00", "Sport")), blocks)
        val s = Plan2027.note(Plan2027.State(goals, blocks), monday, "Préfère le samedi")
        assertEquals(s, Plan2027.fromJson(Plan2027.toJson(s)))
        assertEquals(1 to 0, Plan2027.forget(s, "samedi").let { it.second to it.first.notes.size })
    }

    @Test fun progressionEtRappel() {
        val s = Plan2027.State(goals = listOf(Plan2027.Goal("Sport")), blocks = listOf(Plan2027.Block(1, "18:00", "Sport")))
        assertTrue(Plan2027.reminderDue(s, monday))
        val done = Plan2027.edit(s, monday) { it.copy(water = 4, meals = 3, sleep = "7 h", prep = true, sport = true) }
        assertEquals(66, done.log(monday).percent)
        assertEquals(1 to 1, Plan2027.sport(done, monday))
        assertTrue(Plan2027.reminderDue(done, monday)) // chaque jour, pour compléter
        assertFalse(Plan2027.reminderDue(s.copy(reminder = s.reminder.copy(skip = monday.toString())), monday))
        assertFalse(Plan2027.reminderDue(Plan2027.State(), monday))
    }

    @Test fun blocRetrouve() {
        val s = Plan2027.State(blocks = listOf(Plan2027.Block(1, "18:00", "Sport"), Plan2027.Block(3, "18:00", "Sport"), Plan2027.Block(2, "19:00", "Projet")))
        assertEquals(2, Plan2027.find(s, "projet", null)?.day)
        assertNull(Plan2027.find(s, "sport", null))
        assertEquals(3, Plan2027.find(s, "sport", 3)?.day)
    }

    @Test fun ancienEnregistrementGardeEtCheckPasseA17h30() {
        val old = """{"goals":[{"title":"Sport","why":"tenir","steps":[{"text":"a","done":true}]}],"blocks":[{"day":1,"time":"18:00","title":"Sport"}],""" +
            """"logs":{"2027-01-04":{"water":3,"pages":10,"sleep":"7 h","prep":true,"sport":false}},"reminder":{"on":true,"minutes":1140,"days":[1,2],"skip":""}}"""
        val s = Plan2027.fromJson(old)
        assertEquals(17 * 60 + 30, s.reminder.minutes)
        assertEquals(setOf(1, 2), s.reminder.days)
        assertEquals("Sport", s.goals.single().title)
        assertTrue(s.goals.single().steps.single().done)
        assertEquals(3, s.log(monday).water)
        // une heure choisie ensuite à 19 h reste à 19 h
        assertEquals(1140, Plan2027.fromJson(Plan2027.toJson(s.copy(reminder = s.reminder.copy(minutes = 1140)))).reminder.minutes)
    }

    @Test fun sousObjectifsDansLaSemaineEtEcran() {
        val goals = Plan2027.goals("""[{"title":"Muscle","plan_b":"deux séances","due":"juin","tips":["x"],"steps":[{"text":"Force","actions":["a"],"per_week":3,"time":"18h"},"Protéines"]}]""")
        var s = Plan2027.schedule(Plan2027.State(goals), goals[0].steps[0])
        assertEquals(listOf(1, 3, 5), s.blocks.map { it.day })
        assertEquals(s, Plan2027.schedule(s, goals[0].steps[0])) // pas de doublon
        s = Plan2027.move(s, 0, monday.plusDays(1), 19 * 60)
        assertEquals(Plan2027.Block(2, "19:00", "Force"), s.blocks[0])
        assertEquals(s, Plan2027.fromJson(Plan2027.toJson(s)))
        assertEquals(listOf("Protéines"), Plan2027Screen.possible(s, monday.plusDays(2)).map { it.second.text })
        val week = Plan2027Screen.model(s, "week:0", monday, emptyList()).getJSONObject("week")
        assertEquals(1, week.getJSONArray("days").getJSONObject(1).getJSONArray("events").length())
        val today = Plan2027Screen.model(s, "today", monday.plusDays(2), listOf(AgendaBook.Rdv(monday.plusDays(2), 600, 60, "Dentiste", ""))).getJSONObject("today")
        assertEquals(2, today.getJSONArray("events").length())
        assertEquals(-1, Plan2027Screen.model(s, "goal:7", monday, emptyList()).getInt("goal"))
    }

    @Test fun serieEtPlanB() {
        var s = Plan2027.State(listOf(Plan2027.Goal("Muscle", why = "moi", planB = "deux séances")), listOf(Plan2027.Block(1, "18:00", "Force")))
        s = Plan2027.edit(s, monday.minusDays(1)) { it.copy(water = 1) }
        assertEquals(1, Plan2027Screen.streak(s, monday))
        assertFalse(Plan2027.missedWeek(s, monday))
        val next = monday.plusDays(7)
        assertTrue(Plan2027.missedWeek(s, next))
        assertTrue(Plan2027.checkText(s, next).contains("plan B : deux séances"))
        assertTrue(Plan2027.checkText(s, monday).contains("Rappel, Muscle : moi"))
    }

    @Test fun unObjectifSportifSuitFitness_dansLesDeuxSens() {
        val today = LocalDate.parse("2026-12-29")
        val g = Plan2027.goals("""[{"title":"Prendre du muscle","sport":true,"due":"juin"},{"title":"Vendre mes applis"}]""")
        assertTrue(g[0].sport); assertFalse(g[1].sport)
        assertEquals("2027-06-30", Plan2027.dueDate("juin", today).toString()); assertEquals("2027-05-15", Plan2027.dueDate("15 mai 2027", today).toString()); assertNull(Plan2027.dueDate("bientôt", today))
        val fit = listOf(Plan2027.Fit("2026-12-28", "17:00", "Pectoraux", "completed"), Plan2027.Fit("2026-12-30", "17:00", "Jambes", "planned"))
        val first = Plan2027.State(goals = g, blocks = listOf(Plan2027.Block(3, "18:00", "Sport"), Plan2027.Block(3, "20:00", "Lire mon plan")))
        val s = Plan2027.withFitness(first, fit, "1RM : squat 120 kg.", "Prendre du muscle", null, today)
        assertTrue("la séance faite coche sa journée", s.log(LocalDate.parse("2026-12-28")).sport)
        assertEquals(1 to 2, Plan2027.sport(s, today))
        assertEquals("pas de doublon avec Fitness", listOf("Lire mon plan"), s.blocksOn(LocalDate.parse("2026-12-30")).map { it.title })
        assertTrue(Plan2027Screen.fitLine(s, today).contains("1 séance sur 2"))
        assertEquals(s, Plan2027.fromJson(Plan2027.toJson(s)))
        val moved = Plan2027.withFitness(s, fit, "", "Squat à 140 kilos", LocalDate.parse("2027-06-30"), today)
        assertEquals("Squat à 140 kilos", moved.goals[0].title); assertEquals("30 juin 2027", moved.goals[0].due); assertEquals(g[1], moved.goals[1])
        val events = Plan2027Screen.model(s, "today", LocalDate.parse("2026-12-30"), emptyList()).getJSONObject("today").getJSONArray("events")
        assertEquals("Jambes", events.getJSONObject(0).getString("title"))
    }
}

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
        val done = Plan2027.edit(s, monday) { it.copy(water = 4, pages = 20, sleep = "7 h", prep = true, sport = true) }
        assertEquals(83, done.log(monday).percent)
        assertEquals(1 to 1, Plan2027.sport(done, monday))
        assertFalse(Plan2027.reminderDue(done, monday))
        assertTrue(Plan2027.reminderDue(done, monday.plusDays(6))) // le dimanche : bilan
        assertFalse(Plan2027.reminderDue(s.copy(reminder = s.reminder.copy(skip = monday.toString())), monday))
        assertFalse(Plan2027.reminderDue(Plan2027.State(), monday))
    }

    @Test fun blocRetrouve() {
        val s = Plan2027.State(blocks = listOf(Plan2027.Block(1, "18:00", "Sport"), Plan2027.Block(3, "18:00", "Sport"), Plan2027.Block(2, "19:00", "Projet")))
        assertEquals(2, Plan2027.find(s, "projet", null)?.day)
        assertNull(Plan2027.find(s, "sport", null))
        assertEquals(3, Plan2027.find(s, "sport", 3)?.day)
    }
}

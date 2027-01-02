package com.yanis.arc.briefing

import org.junit.Assert.*
import org.junit.Test

class SportPlanTest {
    @Test fun findsSportByTitle() {
        assertTrue(SportPlan.isSport("Séance de muscu"))
        assertTrue(SportPlan.isSport("ENTRAÎNEMENT handisport"))
        assertFalse(SportPlan.isSport("Réunion de projet"))
    }

    @Test fun picksTheNextSessionNotAlreadyStarted() {
        val ev = listOf(SportPlan.Ev("Sport matin", 1_000), SportPlan.Ev("Réunion", 5_000), SportPlan.Ev("Salle 18 h", 9_000), SportPlan.Ev("Course", 12_000))
        assertEquals("Salle 18 h", SportPlan.pick(ev, 2_000)?.title)
        assertNull(SportPlan.pick(ev, 20_000))
    }

    @Test fun speaksWithOrWithoutSession() {
        assertEquals("Séance de sport : Salle 18 h, à 18:00.", SportPlan.spoken(SportPlan.Ev("Salle 18 h", 0), "18:00"))
        assertEquals("Pas de séance de sport dans votre agenda aujourd'hui.", SportPlan.spoken(null, null))
    }

    @Test fun arrivalNotificationsAreSpacedByFourHours() {
        assertFalse(ProactiveHome.allowedAgain(0L, 3_600_000L))
        assertTrue(ProactiveHome.allowedAgain(0L, 4L * 3_600_000L))
    }
}

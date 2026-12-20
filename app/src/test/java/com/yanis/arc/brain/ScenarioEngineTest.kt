package com.yanis.arc.brain

import org.junit.Assert.*
import org.junit.Test

class ScenarioEngineTest {
    @Test fun proposalAlwaysListsTheActualStepsBeforeConfirmation() {
        assertEquals(5, ScenarioEngine.all.size)
        for (scenario in ScenarioEngine.all) {
            assertTrue(scenario.id, scenario.steps.isNotEmpty())
            assertTrue(scenario.id, scenario.sensitive)
            assertEquals(
                scenario.id,
                "Je propose : " + scenario.steps.joinToString(", ") { it.label } + ". Je le fais ?",
                scenario.proposal
            )
        }
    }

    @Test fun proposalsIncludePreviouslyUnannouncedActions() {
        assertTrue(ScenarioEngine.get("focus")!!.proposal.contains("Mettre la musique en pause"))
        assertTrue(ScenarioEngine.get("sleep")!!.proposal.contains("Couper la musique"))
        val evening = ScenarioEngine.get("evening")!!.proposal
        assertTrue(evening.contains("Ouvrir Spotify"))
        assertTrue(evening.contains("Luminosité à 60 %"))
    }
}

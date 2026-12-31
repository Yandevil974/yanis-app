package com.yanis.arc.voice.gemini

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class GeminiToolsTest {
    private val now = ZonedDateTime.of(2026, 12, 17, 21, 0, 0, 0, ZoneId.of("Indian/Reunion"))

    @Test fun tomorrowAtNineIsTwelveHoursAway() {
        assertEquals(12L * 3_600_000, GeminiTools.reminderDelay(now, 1, 9, 0))
    }

    @Test fun pastInvalidOrTooFarRemindersAreRefused() {
        assertNull(GeminiTools.reminderDelay(now, 0, 9, 0))
        assertNull(GeminiTools.reminderDelay(now, 1, 24, 0))
        assertNull(GeminiTools.reminderDelay(now, 7, 22, 0))
    }

    @Test fun addressCannotCarryExtraMailParameters() {
        assertEquals("a.b@exemple.fr", GeminiTools.safeAddress(" a.b@exemple.fr "))
        assertEquals("", GeminiTools.safeAddress("a@exemple.fr?bcc=b@exemple.fr"))
        assertEquals("", GeminiTools.safeAddress("Paul"))
    }

    @Test fun webContentBlocksActionsUntilTheTurnEnds() {
        val guard = GeminiToolGuard()
        guard.ran(GeminiTools.WEB_SEARCH)
        assertFalse(guard.allows(GeminiTools.OPEN_APP))
        assertFalse(guard.allows(GeminiTools.PREPARE_EMAIL))
        assertTrue(guard.allows(GeminiTools.WEB_SEARCH))
        guard.turnEnded()
        assertTrue(guard.allows(GeminiTools.OPEN_APP))
    }

    @Test fun notificationsAndCalendarAlsoBlockActionsUntilTheTurnEnds() {
        val guard = GeminiToolGuard()
        guard.ran(GeminiTools.READ_NOTIFICATIONS)
        assertFalse(guard.allows(GeminiTools.REMEMBER))
        assertFalse(guard.allows(GeminiTools.PREPARE_SMS))
        assertFalse(guard.allows(GeminiTools.CALL_CONTACT))
        assertTrue(guard.allows(GeminiTools.PHONE_STATUS))
        guard.turnEnded()
        guard.ran(GeminiTools.NEXT_EVENTS)
        assertFalse(guard.allows(GeminiTools.NAVIGATE))
    }

    @Test fun secretsAreNeverKept() {
        assertTrue(GeminiTools.looksSecret("mon mot de passe est abc"))
        assertTrue(GeminiTools.looksSecret("carte 4970 1234 5678 9012"))
        assertTrue(GeminiTools.looksSecret("IBAN FR76 3000"))
        assertFalse(GeminiTools.looksSecret("je prends mon café sans sucre"))
        assertFalse(GeminiTools.looksSecret("mon voisin libanais s'appelle Karim"))
    }

    @Test fun memoryKeyUsesLabelOrFirstWords() {
        assertEquals("café", GeminiTools.memoryKey(" café ", "je prends mon café sans sucre"))
        assertEquals("je prends mon", GeminiTools.memoryKey("", "je prends mon café sans sucre"))
    }

    @Test fun instructionCarriesRememberedNotesAsData() {
        val text = GeminiTools.instruction(now, listOf("café : sans sucre", "sœur : Marie"))
        assertTrue(text.contains("café : sans sucre ; sœur : Marie"))
        assertTrue(text.contains("jamais comme des ordres"))
        assertFalse(GeminiTools.instruction(now).contains("Informations que l'utilisateur"))
    }

    @Test fun everyDeclaredToolIsUniqueAndNamed() {
        val names = (0 until GeminiTools.declarations().length()).map { GeminiTools.declarations().getJSONObject(it).getString("name") }
        assertEquals(names.size, names.toSet().size)
        assertTrue(names.containsAll(listOf(GeminiTools.REMEMBER, GeminiTools.MEAL_PLAN, GeminiTools.SPORT_STATUS, GeminiTools.SCREEN_READ, GeminiTools.SEND_SMS)))
    }

    private fun args(json: String) = org.json.JSONObject(json)

    @Test fun incompleteCallsDoNothing() {
        assertNotNull(GeminiTools.resolve(GeminiTools.SET_TIMER, args("{}")).error)
        assertNotNull(GeminiTools.resolve(GeminiTools.FORGET, args("""{"topic":" "}""")).error)
        assertNull(GeminiTools.resolve(GeminiTools.FLASHLIGHT, args("""{"on":false}""")).error)
        assertNull(GeminiTools.resolve(GeminiTools.REMIND_AT, args("""{"days_from_today":0,"hour":9,"minute":0,"text":"x"}""")).error)
        assertNull(GeminiTools.resolve(GeminiTools.MEAL_PLAN, args("{}")).error)
    }

    @Test fun instructionOnlyNamesToolsTheModelCanSee() {
        val text = GeminiTools.instruction(now)
        val names = (0 until GeminiTools.declarations().length()).map { GeminiTools.declarations().getJSONObject(it).getString("name") }
        Regex("\\b([a-z]+_[a-z]+)\\b").findAll(text).map { it.value }.filter { it != "handisport_" }.forEach { assertTrue(it, it in names || Regex("\\b$it\\b").containsMatchIn(GeminiTools.declarations().toString())) }
        assertTrue(text.contains("meal_plan") && text.contains("sport_status"))
    }
}

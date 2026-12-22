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
        assertTrue(names.containsAll(listOf(GeminiTools.MEMORY_DO, GeminiTools.DRAFT_DO, GeminiTools.SCREEN_DO, GeminiTools.SEND_SMS)))
    }

    private fun args(json: String) = org.json.JSONObject(json)

    @Test fun familiesLeadToThePreciseTool() {
        assertEquals(GeminiTools.SCREEN_CLICK, GeminiTools.resolve(GeminiTools.SCREEN_DO, args("""{"action":"click","label":"OK"}""")).name)
        val nav = GeminiTools.resolve(GeminiTools.SCREEN_DO, args("""{"action":" Back "}"""))
        assertEquals(GeminiTools.SCREEN_NAV, nav.name); assertEquals("back", nav.args.getString("action")); assertNull(nav.error)
        assertEquals(GeminiTools.MEDIA_CONTROL, GeminiTools.resolve(GeminiTools.PHONE_DO, args("""{"action":"pause"}""")).name)
        assertEquals(GeminiTools.SPORT_STATUS, GeminiTools.resolve(GeminiTools.SPORT_DO, args("""{"action":"status"}""")).name)
        assertEquals(GeminiTools.SPORT_DO, GeminiTools.resolve(GeminiTools.SPORT_DO, args("""{"action":"start"}""")).name)
        assertEquals(GeminiTools.SEND_SMS, GeminiTools.resolve(GeminiTools.SEND_SMS, args("{}")).name)
    }

    @Test fun unknownOrIncompleteCallsDoNothing() {
        assertNotNull(GeminiTools.resolve(GeminiTools.PHONE_DO, args("{}")).error)
        assertNotNull(GeminiTools.resolve(GeminiTools.PHONE_DO, args("""{"action":"explode"}""")).error)
        assertNotNull(GeminiTools.resolve(GeminiTools.PHONE_DO, args("""{"action":"timer"}""")).error)
        assertNotNull(GeminiTools.resolve(GeminiTools.MEMORY_DO, args("""{"action":"forget"}""")).error)
        assertNull(GeminiTools.resolve(GeminiTools.PHONE_DO, args("""{"action":"flashlight","on":false}""")).error)
        assertNull(GeminiTools.resolve(GeminiTools.REMINDER_DO, args("""{"action":"at","days_from_today":0,"hour":9,"minute":0,"text":"x"}""")).error)
    }

    @Test fun groupingDoesNotOpenAHoleInTheGuard() {
        val guard = GeminiToolGuard()
        guard.ran(GeminiTools.resolve(GeminiTools.AGENDA_DO, args("""{"action":"free"}""")).name)
        for (call in listOf(GeminiTools.SCREEN_DO to """{"action":"click","label":"Envoyer"}""", GeminiTools.DRAFT_DO to """{"action":"sms","target":"a","text":"b"}""",
            GeminiTools.MEMORY_DO to """{"action":"remember","fact":"x"}""", GeminiTools.PHONE_DO to """{"action":"volume","percent":5}"""))
            assertFalse(call.first, guard.allows(GeminiTools.resolve(call.first, args(call.second)).name))
    }

    @Test fun instructionOnlyNamesToolsTheModelCanSee() {
        val text = GeminiTools.instruction(now)
        for (old in listOf("screen_read", "look_camera", "remind_at", "sport_status", "agenda_free", "meal_plan", "prepare_sms", "handisport_record"))
            assertFalse(old, Regex("\\b$old\\b").containsMatchIn(text))
        val names = (0 until GeminiTools.declarations().length()).map { GeminiTools.declarations().getJSONObject(it).getString("name") }
        Regex("\\b([a-z]+_do)\\b").findAll(text).forEach { assertTrue(it.value, it.value in names) }
    }
}

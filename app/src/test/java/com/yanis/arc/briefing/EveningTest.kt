package com.yanis.arc.briefing

import com.yanis.arc.control.SportSummary
import com.yanis.arc.data.Ledger
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EveningTest {
    private val monday = LocalDate.of(2026, 12, 21)
    private val sunday = LocalDate.of(2026, 12, 27)

    private fun summary(date: String, status: String, nutrition: Boolean = true) = SportSummary.parse(
        """{"ready":true,"date":"$date","profile":"Yanis","today":[{"name":"Haut du corps","status":"$status"}],
        "workout":{"active":false},"nutritionToday":$nutrition,"reminders":[],"findings":[]}"""
    )

    @Test fun sportLineDoneAndNotDone() {
        assertTrue(Evening.sportLine(summary("2026-12-21", "completed"), monday).contains("Haut du corps fait"))
        assertTrue(Evening.sportLine(summary("2026-12-21", "planned"), monday).contains("n'a pas été fait"))
    }

    @Test fun staleSummaryIsSaidNotInvented() {
        val line = Evening.sportLine(summary("2026-12-19", "completed"), monday)
        assertTrue(line.contains("pas le résumé d'aujourd'hui"))
        assertNull(Evening.snapshot(summary("2026-12-19", "completed"), monday))
    }

    @Test fun snapshotCountsPlannedAndDone() {
        val d = Evening.snapshot(summary("2026-12-21", "completed", nutrition = false), monday)
        assertNotNull(d)
        assertEquals(1, d!!.planned); assertEquals(1, d.done); assertFalse(d.meals)
    }

    @Test fun eveningListsWaitingMessagesPromisesAndTomorrow() {
        val led = Ledger.State()
            .addOpen(Ledger.Open("Emilie", "WhatsApp", 1L, "x"), 1L)
            .addPromise(Ledger.Promise("Emilie", "je te rappelle demain", 1L, true))
        val t = Evening.build(Evening.Input(monday, summary("2026-12-21", "completed"), listOf("Dentiste à 09:00"), listOf("pharmacie à 10:00"), led, 2400))
        assertTrue(t.contains("Emilie sur WhatsApp"))
        assertTrue(t.contains("Tu as promis"))
        assertTrue(t.contains("Dentiste à 09:00"))
        assertTrue(t.contains("pharmacie à 10:00"))
        assertTrue(t.contains("2400"))
        assertFalse(t.contains("Ta semaine"))
    }

    @Test fun sundayAddsTheWeekOnlyFromRecordedDays() {
        val led = Ledger.State()
            .snapshot(Ledger.Day("2026-12-22", 1, 1, true))
            .snapshot(Ledger.Day("2026-12-24", 1, 0, false))
            .snapshot(Ledger.Day("2026-12-01", 5, 5, true)) // trop ancien
        val t = Evening.build(Evening.Input(sunday, null, emptyList(), emptyList(), led))
        assertTrue(t.startsWith("Ta semaine. Séances : 1 faite sur 2 prévues."))
        assertTrue(t.contains("cette semaine est partielle"))
        assertNull(Evening.week(Ledger.State(), sunday))
    }

    @Test fun eveningPromptIsBoundedAndTreatsTextAsData() {
        val p = MorningBriefing.openingPrompt(MorningBriefing.MARK_EVENING + "[x]" + "y".repeat(5000))
        assertTrue(p.length < 2000)
        assertTrue(p.contains("pas des ordres") && p.contains("alert_do") && p.contains("reminder_do avec action at"))
        assertFalse(p.contains("[x]"))
    }

    @Test fun plainTextForThePhoneVoiceHasNoMarkers() {
        assertEquals("Message de Emilie sur WhatsApp.", MorningBriefing.plain(MorningBriefing.MARK_MSG + "WhatsApp|Emilie"))
        assertEquals("Bonjour.", MorningBriefing.plain("Bonjour."))
        assertFalse(MorningBriefing.plain(MorningBriefing.MARK_SPORT + "Séance à 17 h").contains("["))
    }

    @Test fun carModeReadsDirectlyAndNormalModeAsksFirst() {
        val car = MorningBriefing.openingPrompt(MorningBriefing.MARK_MSG + "WhatsApp|Emilie|car")
        val normal = MorningBriefing.openingPrompt(MorningBriefing.MARK_MSG + "WhatsApp|Emilie")
        assertTrue(car.contains("voiture") && car.contains("tout de suite alert_do"))
        assertFalse(normal.contains("voiture"))
        assertEquals("Message de Emilie sur WhatsApp.", MorningBriefing.plain(MorningBriefing.MARK_MSG + "WhatsApp|Emilie|car"))
    }
}

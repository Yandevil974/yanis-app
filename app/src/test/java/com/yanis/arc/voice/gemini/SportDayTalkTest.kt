package com.yanis.arc.voice.gemini

import com.yanis.arc.control.SportCoach
import com.yanis.arc.data.Plan2027
import com.yanis.arc.data.SportDay
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** La séance validée dans Fitness ne se redemande pas dans Mon 2027. */
class SportDayTalkTest {
    private val day = LocalDate.parse("2027-01-01")

    private inner class Phone(status: String, private val answers: Boolean = true) : PlanDesk {
        var s = Plan2027.State(goals = listOf(Plan2027.Goal("Muscle", sport = true, fit = true)), fitGoal = "Muscle",
            fit = listOf(Plan2027.Fit("2027-01-01", "10:00", "Dos", status)))
        val sent = ArrayList<String>()
        override val today = day
        override var view: String? = null
        override fun load() = s
        override fun update(change: (Plan2027.State) -> Plan2027.State): Plan2027.State { s = change(s); return s }
        override fun sync() = answers
        override fun completeSession(name: String, date: String): SportCoach.Reply {
            sent += name
            s = s.copy(fit = s.fit.map { it.copy(status = "completed") })
            return SportCoach.Reply(true, "Enregistrée.")
        }
        fun says(words: String) = Plan2027Voice(this, { words }, { null }) { q, _, _ -> GeminiToolHost.Outcome(true, q) }
            .run(JSONObject(mapOf("action" to "log", "sport" to "oui")))
    }

    @Test fun alreadyValidatedIsTickedWithoutASecondValidation() {
        val p = Phone("completed"); val r = p.says("pour le sport c'est fait")
        assertTrue(r.message.contains("déjà validée")); assertTrue(p.sent.isEmpty()); assertTrue(p.s.log(day).sport)
    }

    @Test fun saidDoneValidatesInFitnessAtOnce() {
        val p = Phone("planned"); val r = p.says("Pour le sport c'est fait")
        assertEquals(listOf("Dos"), p.sent); assertTrue(r.message.contains("Vérifié")); assertTrue(p.s.log(day).sport)
    }

    @Test fun notDoneOrUnreadableChangesNothing() {
        val no = Phone("planned"); no.says("le sport c'est pas fait")
        assertTrue(no.sent.isEmpty()); assertFalse(no.s.log(day).sport)
        val mute = Phone("planned", answers = false); mute.says("ma séance est faite")
        assertTrue(mute.sent.isEmpty()); assertFalse(mute.s.log(day).sport)
    }

    @Test fun words() {
        assertTrue(SportDay.saysDone("j'ai terminé ma séance"))
        assertTrue(SportDay.saysDone("c'est fait"))
        assertFalse(SportDay.saysDone("oui"))
        assertFalse(SportDay.saysDone("je vais faire ma séance"))
        assertFalse(SportDay.saysDone("ma séance n'est pas terminée"))
    }
}

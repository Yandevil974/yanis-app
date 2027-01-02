package com.yanis.arc.data

import com.yanis.arc.data.Portrait.Guess
import com.yanis.arc.data.Portrait.Kind
import com.yanis.arc.data.Portrait.State
import com.yanis.arc.data.Portrait.Trait
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class PortraitTest {
    private val today = LocalDate.of(2027, 1, 29) // vendredi
    private fun said(t: String) = Trait(Kind.HABIT, t, "2027-01-29")

    @Test fun onlyWhatHeReallySaidIsSure() {
        assertTrue(Portrait.grounded("Préfère s'entraîner le matin", "moi tu sais c'est le matin que j'aime m'entraîner"))
        assertFalse(Portrait.grounded("Déteste les réunions longues", "mets un minuteur de dix minutes"))
        assertFalse(Portrait.grounded("Déteste les réunions", ""))
    }

    /** Son choix du 2 janvier 2027 : « tout, sauf banque et codes ». L'intime est retenu s'il le dit, jamais deviné. */
    @Test fun everythingHeSaysMayEnterExceptBankAndCodes() {
        for (t in listOf("Son mot de passe est abc", "Son compte bancaire est à la poste", "Le code de la porte est 1234", "Sa carte bleue finit par 12", "Son numéro de compte est 123")) {
            assertTrue(t, Portrait.offLimits(t)); assertTrue(Portrait.add(State(), said(t)).traits.isEmpty())
            assertTrue(Portrait.suppose(State(), Guess("k", Kind.HABIT, t, "")).guesses.isEmpty())
        }
        for (t in listOf("A mal aux genoux", "Son sommeil est court", "Est allergique aux noix", "Trouve son salaire trop bas")) {
            assertEquals(t, 1, Portrait.add(State(), said(t)).traits.size)
            assertTrue(t, Portrait.suppose(State(), Guess("k", Kind.HABIT, t, "")).guesses.isEmpty())
        }
        assertEquals(1, Portrait.add(State(), said("Entraîne des jeunes en handisport")).traits.size)
        assertFalse(Portrait.offLimits("Séance dorsaux le lundi"))
    }

    @Test fun aGuessNeedsItsQuestionThenHisYes() {
        val s = Portrait.suppose(State(), Guess("miss-4", Kind.HABIT, "Le jeudi n'est pas un bon jour pour s'entraîner", "3 sur 4"))
        assertNull(Portrait.confirm(s, "miss-4", "d").second) // jamais posée : un oui ne compte pas
        assertTrue(Portrait.notes(s).single().contains("SUPPOSÉ"))
        val asked = Portrait.question(s, 1_800_000_000_000L)!!
        assertTrue(asked.say, asked.say.contains("jeudi") && asked.say.contains("miss-4"))
        val (yes, text) = Portrait.confirm(asked.state, "miss-4", "d")
        assertNotNull(text); assertEquals("miss-4", yes.traits.single().key); assertTrue(yes.guesses.isEmpty())
        val no = Portrait.refuse(asked.state, "miss-4").first
        assertTrue(Portrait.suppose(no, s.guesses.single()).guesses.isEmpty()) // refusée : ne revient pas
    }

    @Test fun oneQuestionADayAndHeCanStopThem() {
        val t = 1_800_000_000_000L
        val q = Portrait.question(State(), t)!!
        assertNull(Portrait.question(q.state, t + 3_600_000L))
        val q2 = Portrait.question(q.state, t + 24 * 3_600_000L)!!
        assertNotEquals(q.say, q2.say)
        assertNull(Portrait.question(State(quiet = true), t))
        var s = State(); var n = 0
        while (n < 200) { s = Portrait.question(s, t + n * 24 * 3_600_000L)?.state ?: break; n++ }
        assertEquals(Portrait.THEMES.size * 3, n) // trois essais par sujet, puis il se tait
    }

    @Test fun anAnsweredThemeIsNotAskedAgain() {
        val t = 1_800_000_000_000L
        val q = Portrait.question(State(), t)!!
        var s = Portrait.answered(q.state, t + 60_000L)
        assertEquals(q.state, Portrait.answered(q.state, t + 3_600_000L))
        var n = 0
        while (n < 200) { s = Portrait.question(s, t + (n + 1) * 24 * 3_600_000L)?.state ?: break; n++ }
        assertEquals((Portrait.THEMES.size - 1) * 3, n)
    }

    @Test fun forgettingAndCorrecting() {
        var s = Portrait.add(Portrait.add(State(), said("Aime courir le dimanche")), said("Boit son café sans sucre"))
        s = s.copy(traits = s.traits + Trait(Kind.HABIT, "Le mardi est son jour d'entraînement le plus sûr", "d", "good-2"))
        val (a, gone) = Portrait.forget(s, "café")
        assertEquals(1, gone.size); assertEquals(2, a.traits.size)
        assertTrue("good-2" in Portrait.forget(a, "mardi").first.refused)
        assertEquals(1, Portrait.add(Portrait.add(State(), said("Aime courir le dimanche")), said("Aime courir le dimanche")).traits.size)
    }

    @Test fun habitsComeFromEnoughDaysOnly() {
        val missed = (0..3).associate { today.minusDays(1 + 7L * it).toString() to "missed|Dos" }
        assertTrue(Portrait.remarks(State(seen = missed), emptyMap(), emptyMap(), today).any { it.key == "miss-4" })
        assertTrue(Portrait.remarks(State(seen = missed.entries.take(2).associate { it.key to it.value }), emptyMap(), emptyMap(), today).isEmpty())
        val asks = mapOf("ouvrir Spotify" to (1..5).map { "2027-01-0$it" to 18 * 60 + it * 5 }, "ouvrir Maps" to (1..5).map { "2027-01-0$it" to it * 200 })
        val r = Portrait.remarks(State(), asks, mapOf("payer la facture" to 4, "x" to 2), today)
        assertEquals(setOf("hour-ouvrir Spotify", "again-payer la facture"), r.map { it.key }.toSet())
        assertTrue(r.first().text, r.first().text.contains("entre 18 h et 19 h"))
    }

    @Test fun aMovedSessionIsSeenButANewProgrammeIsNot() {
        fun fit(vararg d: String) = d.map { Plan2027.Fit(it, "18:00", "Dos", "planned") }
        val s = Portrait.watch(State(), fit("2027-01-29", "2027-02-02", "2027-02-10"), today)
        assertEquals(listOf("2027-02-02"), Portrait.watch(s, fit("2027-01-29", "2027-02-04", "2027-02-10", "2027-02-12"), today).moved)
        assertTrue(Portrait.watch(s, fit("2027-01-30", "2027-02-04", "2027-02-10"), today).moved.isEmpty())
        assertTrue(Portrait.watch(s, fit("2027-01-29", "2027-02-02", "2027-02-10"), today).moved.isEmpty())
    }

    @Test fun theNewestTraitsAreNeverCutOff() {
        val s = State((1..60).map { Trait(Kind.TASTE, "Trait numéro $it avec une longue explication sur ses goûts personnels", "d") })
        val n = Portrait.notes(s).single()
        assertTrue("numéro 60" in n); assertTrue(n.length < 1_900)
    }

    @Test fun onlyWhatFitsTheSubjectComesBack() {
        val s = State(listOf(Trait(Kind.TASTE, "Déteste les olives", "d"), Trait(Kind.TASTE, "Adore le jazz", "d"), Trait(Kind.TASTE, "Aime le poisson grillé", "d")))
        assertEquals(listOf("Adore le jazz"), Portrait.relevant(s, "mets-moi un peu de musique").map { it.text })
        assertEquals(listOf("Aime le poisson grillé"), Portrait.relevant(s, "je cherche un restaurant").map { it.text })
        assertTrue(Portrait.relevant(s, "quelle heure est-il").isEmpty())
    }

    @Test fun aChangeOfMindReplacesTheOldTaste() {
        val s = Portrait.add(Portrait.add(State(), said("Aime le café")), said("Déteste le café"))
        assertEquals(listOf("Déteste le café"), s.traits.map { it.text })
        assertFalse("un mot sur quatre ne suffit pas", Portrait.grounded("Préfère travailler seul le matin sans musique", "ce matin il pleut"))
    }

    @Test fun survivesSaving() {
        val s = State(listOf(said("Aime courir")), listOf(Guess("k", Kind.WAY, "t", "p", 1)), setOf("z"), mapOf("moment" to 1), 5L, true, mapOf("2027-01-01" to "missed|Dos"), listOf("2027-01-02"))
        assertEquals(s, Portrait.parse(Portrait.toJson(s)))
        assertEquals(State(), Portrait.parse("cassé"))
    }
}

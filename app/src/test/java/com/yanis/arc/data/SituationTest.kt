package com.yanis.arc.data

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class SituationTest {
    private val today = LocalDate.parse("2026-12-30") // mercredi
    private val fit = listOf(Plan2027.Fit("2026-12-28", "17:00", "Dos", "missed"), Plan2027.Fit("2026-12-31", "18:00", "Jambes", "planned"), Plan2027.Fit("2027-01-02", "10:00", "Pectoraux", "planned"))
    private val phases = listOf(Plan2027.Phase("Construction", "Plus de séries sur le dos", "2026-12-28", "2027-02-07"), Plan2027.Phase("Force", "Charges lourdes", "2027-02-08", "2027-03-14", true))
    private fun sync(s: Plan2027.State, goal: String, p: List<Plan2027.Phase> = phases, d: LocalDate = today) = Plan2027.withFitness(s, fit, "", goal, LocalDate.parse("2027-06-30"), d, p)

    @Test fun objectifDeFitness_reprisMemeAuDepart() {
        val s = sync(Plan2027.State(), "Squat à 140 kilos.")
        assertEquals("Squat à 140 kilos", s.goals.single().title); assertTrue(s.goals[0].sport); assertEquals("30 juin 2027", s.goals[0].due)
        assertEquals(listOf("Construction, du 28/12 au 7/2", "Force, du 8/2 au 14/3"), s.goals[0].steps.map { it.text })
        assertTrue(s.goals[0].steps[1].actions.any { "accord" in it })
        assertEquals("rien ne bouge à la lecture suivante", s, sync(s, "Squat à 140 kilos."))
        assertEquals(s, Plan2027.fromJson(Plan2027.toJson(s)))
        assertTrue("une phase ne se programme pas comme une tâche", Plan2027Screen.possible(s, today).isEmpty())
        assertEquals(s, Plan2027.schedule(s, s.goals[0].steps[0]))
    }
    @Test fun ancienObjectif_remplace_maisRienDePerdu() {
        val old = Plan2027.State(goals = listOf(Plan2027.Goal("Prendre du muscle", why = "moi", sport = true, steps = listOf(Plan2027.Step("Courir le dimanche"))), Plan2027.Goal("Vendre mes applis")))
        val s = sync(old, "Squat à 140 kilos")
        assertEquals(listOf("Squat à 140 kilos", "Vendre mes applis"), s.goals.map { it.title }); assertEquals("moi", s.goals[0].why)
        assertEquals("Courir le dimanche", s.goals[0].steps.last().text)
        assertTrue(s.notes.single().text.contains("Prendre du muscle"))
        val auto = "Plus musclé et dessiné, abdos et biceps en priorité, avec des changements visibles."
        assertEquals("le texte d'office ne remplace pas ses mots", "Prendre du muscle", sync(old, auto).goals[0].title)
        assertEquals("Plus musclé et dessiné, abdos et biceps en priorité", sync(Plan2027.State(), auto).goals[0].title)
    }
    @Test fun phasePassee_estFaite_etObjectifRetire_neRevientPas() {
        val s = sync(Plan2027.State(), "Squat à 140 kilos")
        val later = sync(s, "Squat à 140 kilos", phases.drop(1), LocalDate.parse("2027-02-10"))
        assertEquals(listOf(true, false), later.goals[0].steps.map { it.done })
        val gone = s.copy(goals = emptyList(), fitHidden = "Squat à 140 kilos")
        assertTrue(sync(gone, "Squat à 140 kilos").goals.isEmpty())
        assertEquals("Courir 10 km", sync(gone, "Courir 10 km").goals.single().title)
    }
    @Test fun sesMots_ouUneInvention() {
        assertTrue(Plan2027.saidByHim("Courir le dimanche", "ajoute que je veux courir chaque dimanche matin"))
        assertFalse(Plan2027.saidByHim("Boire deux litres d'eau", "ajoute un objectif de sport"))
        assertTrue(Plan2027.isSession("Séance dos")); assertFalse(Plan2027.isSession("Entraînement des jeunes handisport"))
    }
    @Test fun toutEstReuni_avecLesChevauchements() {
        val plan = sync(Plan2027.State(goals = listOf(Plan2027.Goal("Squat à 140 kilos", sport = true, steps = listOf(Plan2027.Step("Boire plus d'eau")))), blocks = listOf(Plan2027.Block(3, "08:00", "Lire"))), "Squat à 140 kilos")
        val rdv = listOf(AgendaBook.Rdv(today.plusDays(1), 18 * 60 + 30, 60, "Dentiste"))
        val trip = listOf(Situation.AllDay(LocalDate.parse("2027-01-01"), LocalDate.parse("2027-01-03"), "Voyage à Maurice"), Situation.AllDay(today, today, "Anniversaire de Paul"))
        val facts = Situation.Facts(rdv, trip, plan, listOf(Ledger.Promise("Marc", "je t'envoie le devis", 0L, true)), Situation.Fresh.NOW)
        val t = Situation.text(facts, today, 12 * 60)
        assertTrue(t, "« Jambes »" in t && "« Dentiste »" in t && "se chevauchent" in t)
        assertTrue(t, "pendant « Voyage à Maurice » : Pectoraux" in t && "pendant « Anniversaire" !in t)
        assertTrue(t, "Étapes de Fitness : Construction" in t && "ne viennent PAS de Fitness : Boire plus d'eau" in t)
        assertTrue(t, "Dos lundi 28/12" in t && "Marc" in t && "Lire" !in t.substringAfter("mercredi 30").substringBefore("jeudi"))
        val blind = Situation.text(facts.copy(rdv = null, fitness = Situation.Fresh.KEPT), today, 0)
        assertTrue(blind, "ILLISIBLE" in blind && "pas relue" in blind)
        val empty = Situation.text(Situation.Facts(emptyList(), emptyList(), Plan2027.State(), emptyList(), Situation.Fresh.ABSENT), today, 0)
        assertTrue(empty, "rien d'écrit" in empty && "Aucun chevauchement" in empty && "sans données" in empty)
    }
}

class SituationGuardTest {
    @Test fun apresLePoint_ilPeutProposer_maisPasEnvoyer() {
        val g = com.yanis.arc.voice.gemini.GeminiToolGuard()
        g.ran("situation_read")
        assertTrue(g.allows("sport_coach") && g.allows("plan_2027") && g.allows("agenda_free")); assertFalse(g.allows("send_sms") || g.allows("open_app"))
        g.turnEnded(); assertTrue(g.allows("open_app"))
    }
}

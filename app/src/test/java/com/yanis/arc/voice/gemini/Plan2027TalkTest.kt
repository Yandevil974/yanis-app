package com.yanis.arc.voice.gemini

import com.yanis.arc.data.AgendaBook
import com.yanis.arc.data.Plan2027
import com.yanis.arc.data.Plan2027.Block
import com.yanis.arc.data.Plan2027.Goal
import com.yanis.arc.data.Plan2027.Step
import com.yanis.arc.data.Plan2027Say
import com.yanis.arc.data.Plan2027Screen
import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** De vraies demandes, rejouées en entier : ce qu'il dit, l'outil appelé, son oui, puis ce qui est vraiment enregistré et montré. */
class Plan2027TalkTest {
    private val day = LocalDate.parse("2026-12-31") // jeudi
    private inner class Phone(var s: Plan2027.State) : PlanDesk {
        override val today = day
        override var view: String? = null
        val agenda = ArrayList<AgendaBook.Rdv>()
        var held = listOf(Plan2027.Routine("Check du jour", 17 * 60 + 30, (1..7).toSet()), Plan2027.Routine("Bilan du soir", 21 * 60, (1..7).toSet()))
        // Comme sur le téléphone : tout passe par le texte enregistré.
        override fun load() = Plan2027.fromJson(Plan2027.toJson(s))
        override fun update(change: (Plan2027.State) -> Plan2027.State): Plan2027.State { s = change(load()); return s }
        override fun rdv(days: Int) = agenda
        override fun routines() = held
    }
    private inner class Talk(state: Plan2027.State) {
        val phone = Phone(state); var said = ""; var asked: String? = null; private var run: (() -> String)? = null
        private val voice = Plan2027Voice(phone, { said }, { asked }) { q, _, r -> asked = q; run = r; GeminiToolHost.Outcome(true, "À confirmer : $q", recap = q) }
        fun says(words: String, vararg args: Pair<String, Any>): GeminiToolHost.Outcome { said = words; asked = null; run = null; return voice.run(JSONObject(args.toMap())) }
        fun yes(): String { val r = run!!; run = null; return r() }
        val steps get() = phone.load().goals[0].steps
        val blocks get() = phone.load().blocks
    }
    private fun english() = Plan2027.State(goals = listOf(Goal("Parler anglais", steps = listOf(Step("Vocabulaire", actions = listOf("10 mots par jour")), Step("Écouter des podcasts"))), Goal("Voyager plus")))
    private val fit = listOf(Plan2027.Fit("2026-12-28", "18:00", "Dos", "completed"), Plan2027.Fit("2027-01-02", "10:00", "Jambes", "planned"), Plan2027.Fit("2027-01-31", "10:00", "Bras", "planned"))

    // ---- les bulles

    @Test fun anActionGoesInsideTheExistingStep() {
        val t = Talk(english())
        val r = t.says("ajoute une action dans vocabulaire, réviser le soir", "action" to "add_action", "step" to "vocabulaire", "actions" to """["Réviser le soir"]""")
        assertTrue(r.message, r.ok); assertEquals(2, t.steps.size)
        assertEquals(listOf("10 mots par jour", "Réviser le soir"), t.steps[0].actions); assertEquals("sub:0:0", t.phone.view)
        val shown = Plan2027Screen.model(t.phone.load(), t.phone.view!!, day, emptyList()).getJSONArray("goals").getJSONObject(0).getJSONArray("steps").getJSONObject(0).getJSONArray("actions")
        assertEquals(2, shown.length())
    }

    @Test fun theWrongCommandNoLongerMakesADouble() {
        val t = Talk(english())
        // La voix se trompe de commande : le téléphone range quand même au bon endroit.
        assertTrue(t.says("rajoute une action dans le sous-objectif vocabulaire : faire des fiches", "action" to "add_step", "goal" to "anglais", "step" to "Faire des fiches").ok)
        assertEquals(2, t.steps.size); assertTrue("Faire des fiches" in t.steps[0].actions)
        t.phone.view = "sub:0:1"
        assertTrue(t.says("ajoute une bulle, écouter en voiture", "action" to "add_step", "goal" to "anglais", "step" to "Écouter en voiture").ok)
        assertEquals(listOf("Écouter en voiture"), t.steps[1].actions); assertEquals(2, t.steps.size)
        t.phone.view = "map"
        val r = t.says("ajoute une action, lire un livre", "action" to "add_step", "goal" to "anglais", "step" to "Lire un livre")
        assertFalse(r.ok); assertTrue(r.message, "Vocabulaire" in r.message); assertEquals(2, t.steps.size)
    }

    @Test fun completingLaterCompletesTheSameStep() {
        val t = Talk(english())
        t.says("complète vocabulaire avec deux actions", "action" to "add_step", "goal" to "Parler anglais", "step" to """{"text":"Vocabulaire","actions":["10 mots par jour","Faire des cartes"]}""")
        assertEquals(2, t.steps.size); assertEquals(listOf("10 mots par jour", "Faire des cartes"), t.steps[0].actions)
        assertFalse(t.says("ajoute le sous-objectif vocabulaire", "action" to "add_step", "goal" to "Parler anglais", "step" to "Le vocabulaire").ok); assertEquals(2, t.steps.size)
        assertTrue(t.says("ajoute un sous-objectif grammaire avec une action", "action" to "add_step", "goal" to "Parler anglais", "step" to "Grammaire").ok); assertEquals(3, t.steps.size)
    }

    @Test fun existingDoublesCanBeTidied() {
        val t = Talk(english().let { s -> s.copy(goals = listOf(s.goals[0].copy(steps = s.goals[0].steps + Step("Réviser le soir")), s.goals[1])) })
        t.says("range réviser le soir dans vocabulaire", "action" to "step_to_action", "step" to "réviser le soir", "to_step" to "vocabulaire")
        assertEquals("rien avant son oui", 3, t.steps.size); t.yes()
        assertEquals(2, t.steps.size); assertEquals(listOf("10 mots par jour", "Réviser le soir"), t.steps[0].actions)
    }

    @Test fun actionsAreTickedRenamedAndRemoved() {
        val t = Talk(english())
        assertTrue(t.says("j'ai fait mes 10 mots", "action" to "action_done", "title" to "mes 10 mots").ok); assertEquals(listOf("10 mots par jour"), t.steps[0].doneActions)
        t.says("renomme", "action" to "rename_action", "title" to "10 mots", "to_title" to "15 mots par jour"); assertEquals(listOf("15 mots par jour"), t.steps[0].doneActions)
        t.says("enlève", "action" to "remove_action", "title" to "15 mots"); t.yes(); assertTrue(t.steps[0].actions.isEmpty())
    }

    @Test fun theVoiceSeesTheActionsAlreadyThere() {
        val r = Talk(english()).says("où j'en suis", "action" to "status")
        assertTrue(r.message, "10 mots par jour" in r.message)
    }

    // ---- le semainier

    @Test fun anAppointmentIsThatDayOnly() {
        for ((words, args, date) in listOf(
            Triple("mets dentiste demain à 14 h", mapOf("day" to "demain", "time" to "14h"), "2027-01-01"),
            Triple("j'ai dentiste mardi à 14 heures", mapOf("day" to "mardi", "time" to "14 heures"), "2027-01-05"),
            Triple("dentiste lundi prochain 14 h", mapOf("day" to "lundi prochain", "time" to "14:00"), "2027-01-04"),
            Triple("dentiste après-demain", mapOf("day" to "après-demain", "time" to "14h00"), "2027-01-02"),
            Triple("dentiste le 5 janvier", mapOf("date" to "5 janvier", "time" to "à 14 h"), "2027-01-05"),
            Triple("dentiste le 5 janvier", mapOf("date" to "2027-01-05", "day" to "mardi", "time" to "14:00:00".take(5)), "2027-01-05"),
            Triple("dentiste le 5/1", mapOf("date" to "05/01", "time" to "14h"), "2027-01-05"))) {
            val t = Talk(english())
            val r = t.says(words, "action" to "add_block", "title" to "Dentiste", *args.toList().toTypedArray())
            assertTrue("$words : ${r.message}", r.ok); assertTrue("rien avant son oui", t.blocks.isEmpty())
            assertEquals("C'est dans le semainier.", t.yes())
            assertEquals(words, listOf(Block(LocalDate.parse(date).dayOfWeek.value, "14:00", "Dentiste", date)), t.blocks)
            val shown = Plan2027Screen.model(t.phone.load(), t.phone.view!!, day, emptyList()).getJSONObject("week").getJSONArray("days").toString()
            assertTrue("$words : visible", "Dentiste" in shown)
        }
    }

    @Test fun everyDayAndSeveralDaysAtOnce() {
        val t = Talk(english())
        t.says("mets briefing du matin tous les jours à 7 h 30", "action" to "add_block", "title" to "Briefing du matin", "day" to "tous les jours", "time" to "7h30")
        assertTrue(t.asked!!, "tous les jours à 07:30" in t.asked!!); t.yes(); assertEquals(7, t.blocks.size)
        t.says("lecture lundi et jeudi", "action" to "add_block", "title" to "Lecture", "day" to "lundi et jeudi", "time" to "de 20h à 20h30"); t.yes()
        assertEquals(listOf(1, 4), t.blocks.filter { it.title == "Lecture" }.map { it.day }); assertEquals(30, t.blocks.last().minutes)
        t.says("lecture chaque mardi", "action" to "add_block", "title" to "Courses", "day" to "chaque mardi", "time" to "18h"); t.yes()
        assertEquals("", t.blocks.last().date)
        t.says("deux choses", "action" to "add_block", "blocks" to """[{"day":"demain","time":"9h","title":"Garage"},{"date":"2027-01-06","time":"11h","title":"Réunion","duration":"1h30"}]"""); t.yes()
        assertEquals(listOf("2027-01-01", "2027-01-06"), t.blocks.takeLast(2).map { it.date }); assertEquals(90, t.blocks.last().minutes)
    }

    @Test fun yanisMomentsAreShownAtTheirRealTime() {
        val t = Talk(english())
        val r = t.says("mets le briefing du soir et le check de 17 h", "action" to "add_block", "blocks" to """[{"title":"Briefing du soir","day":"tous les jours","time":"21h"},{"title":"Check de 17h","day":"tous les jours","time":"17h"}]""")
        assertTrue(r.message, r.ok && "21:00" in r.message && "17:30" in r.message && "reminder" in r.message); assertTrue(t.blocks.isEmpty())
        fun shown() = Plan2027Screen.model(t.phone.load(), "week:0", day, emptyList(), t.phone.routines()).getJSONObject("week").toString()
        assertEquals(7, Regex("Check du jour").findAll(shown()).count()); assertTrue("Bilan du soir" in shown())
        t.says("cache-les", "action" to "routines", "mode" to "off"); assertFalse("Check du jour" in shown())
    }

    @Test fun aSportSessionCanBeAdded() {
        val t = Talk(english().copy(fit = fit))
        t.says("ajoute une séance de sport demain à 18 h", "action" to "add_block", "title" to "Séance de sport", "day" to "demain", "time" to "18h"); t.yes()
        assertEquals(listOf("Séance de sport"), t.phone.load().blocksOn(day.plusDays(1)).map { it.title })
        t.says("sport tous les samedis et dimanches", "action" to "add_block", "title" to "Sport", "day" to "samedi et dimanche", "time" to "9h"); t.yes()
        assertTrue("Fitness a déjà la sienne", t.phone.load().blocksOn(LocalDate.parse("2027-01-02")).isEmpty())
        assertEquals(listOf("Sport"), t.phone.load().blocksOn(LocalDate.parse("2027-01-03")).map { it.title })
        val r = t.says("séance samedi", "action" to "add_block", "title" to "Séance", "date" to "2027-01-02", "time" to "9h")
        assertTrue(r.message, "Jambes" in r.message)
    }

    @Test fun whatIsMissingIsAskedAndTheRestIsKept() {
        val t = Talk(english())
        assertTrue("quel jour" in t.says("mets dentiste", "action" to "add_block", "title" to "Dentiste", "time" to "14h").message)
        assertTrue("quelle heure" in t.says("dentiste demain", "action" to "add_block", "title" to "Dentiste", "day" to "demain").message)
        assertTrue("passé" in t.says("dentiste hier", "action" to "add_block", "title" to "Dentiste", "date" to "2026-12-30", "time" to "14h").message)
        val r = t.says("deux", "action" to "add_block", "blocks" to """[{"day":"demain","time":"9h","title":"Garage"},{"time":"9h","title":"Banque"}]""")
        assertTrue(r.ok && "Banque" in r.message); t.yes(); assertEquals(1, t.blocks.size)
    }

    @Test fun aClashIsSaidBeforeHisYes() {
        val t = Talk(english().copy(fit = fit)); t.phone.agenda += AgendaBook.Rdv(LocalDate.parse("2027-01-05"), 14 * 60, 60, "Notaire")
        t.says("dentiste mardi", "action" to "add_block", "title" to "Dentiste", "date" to "2027-01-05", "time" to "14h30"); assertTrue(t.asked!!, "Notaire" in t.asked!!)
    }

    @Test fun movingAndRemoving() {
        val t = Talk(english().copy(blocks = (1..7).map { Block(it, "07:30", "Briefing du matin") } + Block(2, "14:00", "Dentiste", "2027-01-05"), fit = fit))
        t.says("déplace le dentiste à jeudi 16 h", "action" to "move_block", "title" to "dentiste", "to_day" to "jeudi", "to_time" to "16h"); t.yes()
        assertEquals(Block(4, "16:00", "Dentiste", "2027-01-07"), t.blocks.last())
        t.says("le briefing à 8 h", "action" to "move_block", "title" to "briefing", "to_time" to "8h"); t.yes(); assertEquals(7, t.blocks.count { it.time == "08:00" })
        t.says("enlève le briefing le dimanche", "action" to "remove_block", "title" to "briefing", "day" to "dimanche"); t.yes(); assertEquals(6, t.blocks.count { it.time == "08:00" })
        t.says("enlève le briefing", "action" to "remove_block", "title" to "briefing"); t.yes(); assertEquals(1, t.blocks.size)
        assertTrue("sport_coach" in t.says("déplace jambes", "action" to "move_block", "title" to "Jambes", "to_day" to "lundi").message)
    }

    // ---- ses mots

    @Test fun hoursAndLengths() {
        fun h(s: String) = Plan2027.minutes(s)
        assertEquals(20 * 60, h("8 heures du soir")); assertEquals(15 * 60, h("3 h de l'après-midi")); assertEquals(9 * 60 + 30, h("9 heures et demie")); assertEquals(750, h("midi et demi"))
        assertEquals(17 * 60, h("vers 17h")); assertEquals(600, h("le matin")); assertNull(h("bientôt"))
        assertEquals(90, Plan2027Say.length("1h30")); assertEquals(45, Plan2027Say.length("45 min")); assertEquals(60, Plan2027Say.length("une heure"))
        assertEquals((1..5).toSet(), Plan2027Say.days("en semaine")); assertEquals((1..6).toSet(), Plan2027Say.days("tous les jours sauf dimanche")); assertEquals(setOf(6, 7), Plan2027Say.days("le week-end")); assertEquals((1..5).toSet(), Plan2027Say.days("du lundi au vendredi"))
    }

    @Test fun oldPlansStillOpenAfterAnUpdate() {
        // Texte enregistré par les versions précédentes, sans les nouveaux champs : rien ne se perd.
        val old = """{"v":3,"color":"bleu","goals":[{"title":"Parler anglais","why":"moi","steps":[{"text":"Vocabulaire","actions":["a","b"],"per_week":2,"time":"18:00"}]}],"blocks":[{"day":2,"time":"14:00","title":"Dentiste","date":"2027-01-05","minutes":60},{"day":1,"time":"18:00","title":"Lire"}],"logs":{},"notes":[]}"""
        val s = Plan2027.fromJson(old)
        assertEquals(2, s.blocks.size); assertTrue(s.routines); assertEquals(listOf("a", "b"), s.goals[0].steps[0].actions); assertEquals(s, Plan2027.fromJson(Plan2027.toJson(s)))
    }

    @Test fun everyDeclaredActionExists() {
        val doc = GeminiTools.declarations().let { a -> (0 until a.length()).map { a.getJSONObject(it) }.single { it.getString("name") == GeminiTools.PLAN_2027 } }.getString("description")
        for (a in listOf("add_action", "rename_action", "remove_action", "step_to_action", "rename_step", "routines", "add_block", "move_block")) {
            assertTrue(a, a in doc); assertFalse(a, "Action inconnue" in Talk(english()).says("x", "action" to a).message)
        }
    }
}

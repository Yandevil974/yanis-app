package com.yanis.arc.voice.gemini

import org.junit.Assert.*
import org.junit.Test

class HeedTest {
    @Test fun demandeDArtefactRestee_sansActe_estReprise() {
        val said = "Fais-moi un artefact pour mon bilan suite à ce que Claude a préconisé"
        val n = Heed.nudge(said, "Un artefact est une page créée par Claude avec ses outils.", acted = false)
        assertNotNull(n); assertTrue(n!!.contains("ask_claude") && n.contains(said))
        assertNull(Heed.nudge(said, "C'est parti, Claude s'en occupe.", acted = true))
        assertNull(Heed.nudge(said, "Pour quel mouvement ?", acted = false))
    }
    @Test fun uneVraieQuestionDeDefinition_neDeclencheRien() {
        assertNull(Heed.nudge("C'est quoi un artefact ?", "C'est une page faite par Claude.", false))
        assertNull(Heed.nudge("Quelle heure est-il ?", "Il est midi.", false))
        assertNull(Heed.nudge("Merci, c'est parfait", "Avec plaisir.", false))
    }
    @Test fun ilRepete_onReprendSesPhrases() {
        val n = Heed.nudge("Non c'est pas ça, écoute ce que je dis", "Les séances durent une heure.", false, listOf("Efface la séance de cet après-midi"))
        assertTrue(n!!.contains("Efface la séance de cet après-midi"))
        for (s in listOf("Je t'ai demandé d'effacer", "tu ne m'écoutes pas", "Tu as rien compris")) assertTrue(s, Heed.complains(s))
        for (s in listOf("On m'a demandé de venir", "Qu'est-ce que je dis à Paul ?", "J'écoute de la musique")) assertFalse(s, Heed.complains(s))
    }
    @Test fun cestFaitSansOutil_estCorrige() {
        assertNotNull(Heed.nudge("Efface la séance de demain", "C'est fait, la séance est effacée.", false))
        assertNull(Heed.nudge("Efface la séance de demain", "C'est fait, la séance est effacée.", false, justDone = true))
        assertNull(Heed.nudge("Efface la séance de demain", "Je peux l'effacer si tu veux.", false))
        assertNull(Heed.nudge("Quelle est la séance de demain ?", "C'est programmé à dix-huit heures.", false))
    }
    @Test fun claudeRecoitSesMotsEtLaReponsePrecedente() {
        val q = Heed.forClaude("Page du bilan 1RM", listOf("fais un artefact suite à ce que Claude a dit"), "Squat puis couché.")
        assertTrue(q.contains("Mots exacts de Yanis") && q.contains("Squat puis couché."))
        assertFalse(Heed.forClaude("Météo de demain", listOf("demande la météo"), "Squat puis couché.").contains("Squat"))
        assertEquals("Météo", Heed.forClaude("Météo", emptyList(), ""))
    }
    @Test fun apresClaude_onPeutEnchainerSansOuvrirLeReste() {
        val g = GeminiToolGuard(); g.ran(GeminiTools.ASK_CLAUDE)
        assertTrue(g.allows(GeminiTools.ASK_CLAUDE)); assertTrue(g.allows(GeminiTools.SPORT_COACH)); assertFalse(g.allows(GeminiTools.SEND_SMS))
        g.ran(GeminiTools.WEB_SEARCH); assertFalse(g.allows(GeminiTools.SPORT_COACH))
        g.turnEnded(); assertTrue(g.allows(GeminiTools.SEND_SMS))
    }
    @Test fun lEcouteEstLaPremiereRegle() =
        assertTrue(GeminiTools.instruction(java.time.ZonedDateTime.now()).indexOf("ÉCOUTE") in 0..400)
    @Test fun unProgrammeVaDansFitness_jamaisDansUnePage() {
        for (x in listOf("Fais-moi un nouveau programme avec l'alimentation", "Demande à Claude de faire mon programme à partir de lundi", "Je veux que tu modifies mon programme", "Intègre mon programme dans l'appli",
            "Prépare un programme de muscu avec les repas", "Je souhaite un nouveau programme")) assertTrue(x, Heed.wantsProgram(x))
        for (x in listOf("Fais le programme de la télé ce soir", "Prépare un programme pour mon voyage à Rome", "Crée un programme handisport pour les jeunes", "Fais-moi une recherche sur les trains",
            "C'est quoi un programme de muscu ?", "Efface la séance de lundi")) assertFalse(x, Heed.wantsProgram(x))
        assertTrue(Heed.saysPage("Fais une page avec mon programme")); assertFalse(Heed.saysPage("Fais mon programme"))
        assertTrue(Heed.showsProgram("Montre-moi mon programme")); assertFalse(Heed.showsProgram("Ouvre la page mon programme"))
    }
}

package com.yanis.arc.voice.gemini

import org.junit.Assert.*
import org.junit.Test

class SpeechStyleTest {
    private val t = 1_000_000_000L

    @Test fun uneTournureRepeteeEstSignalee_puisOubliee() {
        var l = emptyList<SpeechStyle.Phrase>()
        repeat(3) { l = SpeechStyle.hearReply(l, "Très bien Monsieur. Série ${it + 1} sur 4, on continue comme ça !", t + it) }
        val worn = SpeechStyle.worn(l)
        assertTrue(worn.toString(), "Très bien Monsieur" in worn && "on continue comme ça" in worn)
        assertTrue("un chiffre n'est pas un refrain", worn.none { "Série" in it })
        assertTrue(SpeechStyle.worn(SpeechStyle.hearReply(l, "Autre chose maintenant", t + 7 * 86_400_000L)).isEmpty())
        assertEquals(l, SpeechStyle.parse(SpeechStyle.toJson(l)))
    }
    @Test fun sesExpressionsSontApprises_etOubliees() {
        var l = SpeechStyle.learn(emptyList(), "c'est plié, dix", "série finie", t)
        assertTrue(SpeechStyle.known(l, "allez c'est plié douze", "série finie"))
        assertFalse(SpeechStyle.known(l, "attends", "série finie"))
        l = SpeechStyle.learn(l, "c'est plié, huit", "série finie", t + 1)
        assertEquals("même expression, chiffres à part", 1, l.size); assertEquals(2, l[0].count)
        assertEquals("un simple oui n'apprend rien", l, SpeechStyle.learn(l, "oui", "série finie", t))
        assertEquals("ni un secret", l, SpeechStyle.learn(l, "mon mot de passe est chat", "série finie", t))
        assertTrue(SpeechStyle.notes(l, emptyList()).single().contains("série finie = « c'est plié, huit »"))
        assertTrue(SpeechStyle.forget(l, "plié").isEmpty())
    }
    @Test fun lEchoNeValidePas_etSonAccordPasse() {
        fun answer(vararg heard: String): GeminiConfirmation.Status {
            var now = 0L; val c = GeminiConfirmation(now = { now })
            c.create("Squat, 8 répétitions", clearYes = true) { "ok" }; c.arm(); now += 1_000
            heard.forEach { c.hear(it) }
            return c.confirm().status
        }
        assertEquals(GeminiConfirmation.Status.WAITING, answer("Je", " valide", " ?"))
        assertEquals(GeminiConfirmation.Status.WAITING, answer("C'est bon pour vous ?"))
        assertEquals(GeminiConfirmation.Status.CONFIRMED, answer("Je valide."))
        assertEquals(GeminiConfirmation.Status.CONFIRMED, answer("Oui, c'était pas facile"))
        assertEquals(GeminiConfirmation.Status.CANCELLED, answer("non pas ça"))
        assertEquals(GeminiConfirmation.Status.CANCELLED, answer("oui euh pas encore"))
        assertEquals("une correction n'est pas un accord", GeminiConfirmation.Status.WAITING, answer("oui mais huit"))
    }
    @Test fun unSilenceVoulu_nEstPasUnePanne() {
        assertTrue(SportVoice.onlyAnswer("oui merci Monsieur")); assertFalse(SportVoice.onlyAnswer("c'est plié"))
        assertFalse("attendre deux secondes n'est pas une série", SportVoice.claimsSet("attends deux secondes"))
        val w = GeminiStallWatch(); w.toolStarted(); w.toolAnswered(GeminiTools.SPORT_COACH, "x", t); w.letGo()
        assertEquals(GeminiStallWatch.Action.NONE, w.check(t + 60_000))
    }
    @Test fun apresUnePause_leChronoReprendSansRecommencer() {
        val d = org.json.JSONObject("""{"id":"d9","title":"Échauffement guidé","steps":[{"name":"Vélo","seconds":60,"endsAt":${t + 60_000}}]}""")
        val v = SportVoice(); v.update(0L, "", d, t); assertTrue(v.due(t + 100)!!.contains("premier exercice : Vélo"))
        v.update(0L, "", null, t + 10_000); assertNull(v.due(t + 11_000))
        v.update(0L, "", d, t + 20_000); assertTrue(v.due(t + 20_100)!!.contains("le chrono reprend sur Vélo"))
    }

    @Test fun onReprend_neValideJamaisTout() {
        for (x in listOf("oui", "oui on reprend", "ok vas-y", "je n'ai pas tout fait", "j'ai fait seulement les trois premiers", "remets la séance d'hier et on continue", "")) assertFalse(x, SportVoice.saysAllDone(x))
        for (x in listOf("j'ai tout fait", "tout est fait", "toutes les séries sont faites", "j'ai fini tous les exercices", "j'ai terminé la séance", "enregistre tout", "ma séance d'hier est terminée")) assertTrue(x, SportVoice.saysAllDone(x))
        for (x in listOf("oui, on reprend", "on continue", "refais la séance d'hier", "la suite")) assertTrue(x, SportVoice.resumes(x))
        var now = 0L; var ran = 0
        val c = GeminiConfirmation(now = { now })
        c.create("Tout enregistrer", clearYes = true, veto = SportVoice.RESUME) { ran++; "ok" }; c.arm(); now += 1_000
        c.hear("oui, on reprend"); assertEquals(GeminiConfirmation.Status.CANCELLED, c.confirm().status); assertEquals(0, ran)
    }
    @Test fun consignesCourtes() {
        val n = GeminiTools.instruction(java.time.ZonedDateTime.now()).split(' ').size
        assertTrue("$n mots", n < 2_600)
    }
}

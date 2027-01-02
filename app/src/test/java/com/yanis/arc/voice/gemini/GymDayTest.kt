package com.yanis.arc.voice.gemini

import com.yanis.arc.control.OneAtATime
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** La séance entière, rejouée du « je suis à la salle » à l'enregistrement. Si un changement ailleurs la casse, l'APK n'est pas publiée. */
class GymDayTest {
    private val t = 10_000_000L

    /** Une fausse Fitness : elle obéit aux mêmes commandes et rend le même compte rendu que la vraie. */
    private class Fitness(var now: Long) {
        val orders = ArrayList<String>(); var live: JSONObject? = null; var drill: JSONObject? = null; var saved = false; var openedAt = 0L
        fun start(v: Map<String, String>) { orders += "start" + v["name"]?.let { ":$it" }.orEmpty(); openedAt = now
            live = JSONObject().put("id", "w1").put("name", "Dos").put("exercise", "Tirage").put("set", 1).put("sets", 2).put("kg", 40).put("reps", "8").put("seconds", JSONObject.NULL)
                .put("all", 2).put("made", 0).put("warm", false).put("fresh", true).put("finished", false).put("stretched", false).put("ask", JSONObject.NULL) }
        fun go(to: String) { orders += "go:$to"; val title = if (to == "warmup") "Échauffement" else "Étirements"; if (to == "warmup") live!!.put("warm", true)
            drill = JSONObject().put("id", to).put("title", title).put("steps", JSONArray(listOf(JSONObject().put("name", "$to un").put("instruction", "x").put("seconds", 30).put("endsAt", now + 30_000L),
                JSONObject().put("name", "$to deux").put("instruction", "x").put("seconds", 30).put("endsAt", now + 60_000L)))) }
        fun set() { val m = live!!.getInt("made") + 1; live!!.put("made", m).put("fresh", false); if (m == 2) live!!.put("finished", true) }
        fun report(): JSONObject = JSONObject().put("openedAt", openedAt).put("live", live ?: JSONObject.NULL).apply { drill?.let { put("drill", it) }
            if (live == null && !saved) put("todo", JSONObject().put("id", "s1").put("name", "Dos").put("resume", false))
            if (saved) put("history", JSONArray().put(JSONObject().put("id", "w1").put("name", "Dos").put("status", "completed"))) }
    }

    @Test fun jeSuisALaSalle_jusquaLaFin() {
        val fit = Fitness(t); val flow = SportFlow(); val voice = SportVoice()
        // Arrivée : Fitness s'ouvre, l'échauffement part sans aucune question.
        assertTrue(SportVoice.atGym("Yanis, je suis à la salle"))
        val a = SportFlow.arrival(fit.report()); assertNotNull(a.start); fit.start(a.start!!)
        assertTrue(a.warm && SportFlow.toWarm(fit.live!!)); fit.go("warmup")
        assertEquals(listOf("start", "go:warmup"), fit.orders)
        val said = ArrayList<String>()
        fun hear(ms: Long) { val end = fit.now + ms; while (fit.now < end) { voice.update(0L, "Tirage, série 1 sur 2.", fit.drill, fit.now); voice.due(fit.now)?.let { said += it }; fit.now += 500L } }
        hear(63_000L); fit.drill = null
        assertTrue(said.toString(), said.size == 5 && "warmup un" in said[0] && "2 exercices, 1 minute" in said[0] && "10 secondes" in said[1] && "Ensuite : warmup deux" in said[1] && "warmup deux" in said[2] && "Dernière" in said[3] && "terminé" in said[4] && "Tirage" in said[4])
        assertNull("aucune question sur un échauffement déjà fait", flow.ask(fit.report(), fit.now))
        // Musculation, puis étirements après un oui.
        fit.set(); assertNull(flow.ask(fit.report(), fit.now)); fit.set()
        assertEquals(SportFlow.Kind.STRETCH, flow.ask(fit.report(), fit.now)!!.kind)
        said.clear(); fit.go("stretch"); hear(63_000L); fit.drill = null
        assertTrue(said.toString(), said.size == 5 && "stretch un" in said[0] && "terminés" in said[4])
        // Enregistrée : c'est annoncé une fois.
        fit.live = null; fit.saved = true
        assertTrue(flow.news(fit.report(), fit.now, 0L)!!.contains("enregistrée")); assertNull(flow.news(fit.report(), fit.now, 0L))
    }

    @Test fun seanceDejaOuverte_onNeRecommencePas() {
        val fit = Fitness(t); fit.start(emptyMap())
        SportFlow.arrival(fit.report()).let { assertNull(it.start); assertTrue("échauffement refusé plus tôt : il part maintenant", it.warm) }
        fit.set(); SportFlow.arrival(fit.report()).let { assertNull(it.start); assertFalse("jamais au milieu d'une séance", it.warm) }
        assertEquals(mapOf("name" to "reprise"), SportFlow.arrival(JSONObject("""{"live":null,"todo":{"id":"s","resume":true}}""")).start)
        assertEquals(mapOf("name" to "cardio"), SportFlow.arrival(JSONObject("""{"live":null,"todo":{"id":"s","cardio":true}}""")).start)
        assertTrue("Fitness pas encore ouverte aujourd'hui", SportFlow.arrival(null).let { it.start == emptyMap<String, String>() && it.warm })
    }

    @Test fun ilEstALaSalle_ouPas() {
        for (s in listOf("Je suis à la salle", "ça y est, je suis arrivé à la salle de sport", "Yanis je suis à la salle on commence", "on est à la salle", "je viens d'arriver à la salle", "j'ai pas dormi mais je suis à la salle", "je suis dans ma salle de muscu"))
            assertTrue(s, SportVoice.atGym(s))
        for (s in listOf("", "je suis à la salle de bain", "je suis dans la salle d'attente", "je ne suis pas à la salle", "quand je suis à la salle mets de la musique", "dis à Émilie que je suis à la salle", "retiens que je suis à la salle",
            "j'arrive à la salle dans dix minutes", "demain je vais à la salle", "est-ce que je suis à la salle")) assertFalse(s, SportVoice.atGym(s))
        assertTrue(SportVoice.skipsWarm("je suis à la salle, sans échauffement")); assertFalse(SportVoice.skipsWarm("je suis à la salle, commence l'échauffement"))
    }

    @Test fun lesConsignesGardentLaSeance() {
        val rules = GeminiTools.instruction(java.time.ZonedDateTime.now())
        for (s in listOf("je suis à la salle", "séance du jour", "échauffement", "étirements", "jamais l'échauffement", "set quand il dit une série finie")) assertTrue(s, s in rules)
        assertFalse("rien ne s'ajoute aux résultats de Fitness", "usage" in GeminiLiveProtocol.toolResponse("1", "sport_coach", true, "ok"))
    }

    /** Une Fitness bloquée ne doit recevoir qu'une question, pas une de plus toutes les trois secondes. */
    @Test fun fitnessBloquee_uneSeuleQuestion() {
        val asked = java.util.concurrent.atomic.AtomicInteger(); val gate = java.util.concurrent.CountDownLatch(1); var now = 0L
        val one = OneAtATime({ Thread(it).apply { isDaemon = true }.start() }, { now })
        repeat(5) { now += 3_000L; assertNull(one.within("coach", 20L) { asked.incrementAndGet(); gate.await(); "rapport" }) }
        assertEquals(1, asked.get())
        assertEquals("un autre sujet passe", "x", one.within("summary", 2_000L) { "x" })
        now += 31_000L; assertNull(one.within("coach", 20L) { asked.incrementAndGet(); gate.await(); "rapport" }); Thread.sleep(30); assertEquals("on retente après un moment", 2, asked.get())
        gate.countDown(); Thread.sleep(50); assertEquals("frais", one.within("coach", 2_000L) { "frais" })
        assertNull("une erreur n'est pas une panne", one.within<String>("coach", 2_000L) { error("x") }); assertEquals("ok", one.within("coach", 2_000L) { "ok" })
    }

    @Test fun fitnessLaisseeTranquilleQuandRienNeSePasse() {
        assertEquals(2_000L, SportVoice.every(true, true, false)); assertEquals(3_000L, SportVoice.every(false, true, true)); assertEquals(15_000L, SportVoice.every(false, true, false))
    }

    /** Il demande l'exercice au milieu de l'échauffement : la réponse est complète, jamais « regardez l'écran ». */
    @Test fun lEchauffementSeLitEnEntier() {
        val fit = Fitness(t); fit.start(emptyMap()); fit.go("warmup")
        val r = fit.report().put("ready", true).put("active", true).put("date", "2027-01-02")
        for (q in listOf("échauffement", "en cours", "c'est quoi le geste", "combien il reste", "")) {
            val a = com.yanis.arc.control.SportCoach.spoken(r, q, "2027-01-02", t + 10_000L).text
            assertTrue(q + a, "exercice 1 sur 2" in a && "reste 20 secondes" in a && "warmup un (30 s) : x" in a && "warmup deux" in a)
        }
        r.remove("drill"); assertTrue(com.yanis.arc.control.SportCoach.spoken(r, "étirements", "2027-01-02", t).text.contains("to = stretch"))
    }

    /** Une seule voix : aucune deuxième connexion pour la séance, et les annonces passent par la conversation. */
    @Test fun uneSeuleVoix() {
        val dir = listOf("src/main/java/com/yanis/arc/voice/gemini", "app/src/main/java/com/yanis/arc/voice/gemini").map { java.io.File(it) }.first { it.isDirectory }
        val session = java.io.File(dir, "GeminiLiveSession.kt").readText()
        assertEquals(1, Regex("GeminiLiveConnection\\(").findAll(session).count())
        assertFalse(java.io.File(dir, "SportAnnouncer.kt").exists())
        assertTrue("TU GUIDES TOUT" in GeminiTools.instruction(java.time.ZonedDateTime.now()))
    }

    /** Les messages de séance donnent des faits : aucune formule imposée, la même à chaque étape. */
    @Test fun desFaitsPasDesRecettes() {
        val dir = listOf("src/main/java/com/yanis/arc/voice/gemini", "app/src/main/java/com/yanis/arc/voice/gemini").map { java.io.File(it) }.first { it.isDirectory }
        for (f in listOf("SportFlow.kt", "SportPresence.kt", "SportVoice.kt")) {
            val code = java.io.File(dir, f).readText()
            for (bad in listOf("Félicite", "Encourage-le", "Fête-le", "Annonce-le", "tournure nouvelle", "c'était comment ? Facile")) assertFalse("$f : $bad", bad in code)
        }
    }

    /** Une minute d'essai : trois exercices expliqués, chacun à son heure, puis la fin. */
    @Test fun essaiDUneMinute() {
        val v = SportVoice(); val t0 = 50_000L; val said = ArrayList<String>()
        for (s in 0..60) { val now = t0 + s * 1000L; v.update(0L, "", SportVoice.rehearsal(t0), now); v.due(now)?.let { said += it } }
        assertEquals(4, said.size); assertTrue("Marche sur place" in said[0] && "Rotations" in said[2] && "terminé" in said[3])
        assertTrue(said.all { SportVoice.announces(it) }); assertFalse(SportVoice.announces("[SYSTÈME] Moment calme."))
    }
}

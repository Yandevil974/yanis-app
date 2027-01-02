package com.yanis.arc.control

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import java.net.URLEncoder
import java.time.LocalDate

/**
 * Pont avec Yanis Fitness Evolution (app.yanis.fitness.evolution).
 * Lecture : résumé du jour, que l'appli de sport ne donne qu'à YANIS (paquet et signature vérifiés de son côté).
 * Commandes : liens yanisfit://cmd/... en liste fermée. Ne simule jamais une réussite.
 */
object SportBridge {
    const val PKG = "app.yanis.fitness.evolution"
    private val PROVIDER: Uri by lazy { Uri.parse("content://$PKG.bridge") }

    fun isInstalled(ctx: Context): Boolean = try {
        ctx.packageManager.getPackageInfo(PKG, 0); true
    } catch (_: PackageManager.NameNotFoundException) { false } catch (_: Exception) { false }

    sealed class Fetch {
        data class Ok(val summary: SportSummary) : Fetch()
        data class Failed(val spoken: String, val technical: String) : Fetch()
    }

    fun todayKey(): String = LocalDate.now().toString()

    /** Temps laissé à l'appli de sport : en veille profonde, Android peut la faire attendre sans fin. */
    private const val LIMIT_MS = 5_000L
    private val pool by lazy { java.util.concurrent.Executors.newCachedThreadPool { r -> Thread(r, "yanis-sport").apply { isDaemon = true } } }

    /** Une seule question à la fois par sujet : Fitness bloquée ne reçoit pas une question de plus toutes les trois secondes, ce qui finissait par la figer. */
    private val calls = OneAtATime({ run -> pool.execute(run) })
    /** Dernier résumé reçu, avec l'heure. Sert seulement s'il est du jour. */
    @Volatile private var lastOk: Pair<Fetch.Ok, java.time.LocalDateTime>? = null

    /** Lecture limitée dans le temps. Peut renvoyer le dernier résumé du jour si l'appli ne répond pas à temps. */
    fun fetch(ctx: Context): Fetch = fetchWithin(ctx, LIMIT_MS) ?: recent()
        ?: Fetch.Failed("L'appli de sport ne répond pas. Ouvrez-la une fois, puis redemandez-moi.", "délai dépassé")

    private fun fetchWithin(ctx: Context, ms: Long): Fetch? {
        return calls.within("summary", ms) { fetchNow(ctx.applicationContext).also {
            if (it is Fetch.Ok) lastOk = it to java.time.LocalDateTime.now()
        } }
    }

    private fun recent(): Fetch.Ok? = lastOk?.takeIf { it.second.toLocalDate() == LocalDate.now() }?.first

    /**
     * Résumé du jour donné à la voix dès le début de la conversation : « ma séance du jour ? » n'a plus besoin d'attendre un outil.
     * Lecture très courte (la connexion se prépare pendant ce temps) ; null si rien de sûr.
     */
    fun note(ctx: Context): List<String> {
        val moved = listOfNotNull(moved(ctx), runCatching { SportCoach.note(coach(ctx, 400L)) }.getOrNull())
        val s = ((fetchWithin(ctx, 400L) as? Fetch.Ok) ?: recent())?.summary ?: return moved
        if (!s.ready || s.isStale(todayKey())) return moved
        val sport = "Appli de sport au début de cette conversation : ${s.spoken(todayKey()).take(380)} Pour une simple question, réponds à partir de ceci avec tes propres mots ; après un changement ou pendant une séance, relis avec sport_coach read"
        val meals = s.planFor(todayKey())?.let { "Repas du jour, d'après l'appli de sport : " + s.mealsDay(todayKey(), 0).take(1_100) + " Pour une question sur les repas d'aujourd'hui, réponds à partir de ceci, sans outil" }
        return moved + listOfNotNull(sport, meals)
    }

    // ---- Coach

    /** Compte rendu du coach, avec une attente courte. null : Fitness absente, trop ancienne ou muette. */
    fun coach(ctx: Context, ms: Long = LIMIT_MS): org.json.JSONObject? = json(ctx, "coach", ms)?.takeIf { it.optBoolean("ready") }

    /** Le dossier préparé par Fitness pour que Claude fasse le programme. null si l'appli est absente ou trop ancienne. */
    fun program(ctx: Context): org.json.JSONObject? = json(ctx, "program", LIMIT_MS)?.takeIf { it.has("exercises") }

    /** YANIS accompagne la séance : Fitness lui laisse la voix. Sans effet si l'appli n'est pas à l'écran. */
    fun presence(ctx: Context, clear: Boolean = false) {
        val app = ctx.applicationContext
        calls.within(if (clear) "presence-clear" else "presence", 1_000L) { app.contentResolver.call(PROVIDER, "command", SportCoach.url("presence", "p" + java.lang.Long.toString(System.currentTimeMillis(), 36),
            mapOf("on" to "1") + (if (clear) mapOf("clear" to "1") else emptyMap())), null) }
    }

    /** La conversation est finie. [quiet] : il l'a coupée lui-même, Fitness ne doit pas le rappeler. Une autre fin : elle le rappelle au prochain chrono. */
    fun away(ctx: Context, quiet: Boolean) {
        val app = ctx.applicationContext
        pool.execute { runCatching { app.contentResolver.call(PROVIDER, "command", SportCoach.url("presence", "p" + java.lang.Long.toString(System.currentTimeMillis(), 36),
            mapOf("on" to "0") + (if (quiet) mapOf("quiet" to "1") else emptyMap())), null) } }
    }

    /** Retour à l'écran de Fitness, telle qu'elle était. */
    fun show(ctx: Context): Boolean = ctx.packageManager.getLaunchIntentForPackage(PKG)
        ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)?.let { i -> runCatching { ctx.startActivity(i) }.isSuccess } ?: false

    private fun json(ctx: Context, method: String, ms: Long): org.json.JSONObject? {
        val app = ctx.applicationContext
        return calls.within(method, ms) {
            app.contentResolver.call(PROVIDER, method, null, null)?.takeIf { it.getBoolean("ok", false) }?.getString("json")?.let { org.json.JSONObject(it) }
        }
    }

    /**
     * Commande du coach, puis le vrai résultat rendu par Fitness. Bloquant (jamais sur le fil principal).
     * Appli à l'écran : rien ne bouge. Sinon [open] l'ouvre ; sans ouverture, la commande attend la prochaine ouverture.
     */
    fun coachCommand(ctx: Context, op: String, values: Map<String, String> = emptyMap(), open: Boolean = true): SportCoach.Reply {
        if (!isInstalled(ctx)) return SportCoach.Reply(false, "Yanis Fitness n'est pas installée sur cet appareil.")
        val id = "y" + java.lang.Long.toString(System.currentTimeMillis(), 36) + (100..999).random()
        val url = SportCoach.url(op, id, values) ?: return SportCoach.Reply(false, "Commande du coach inconnue.")
        val late = java.util.concurrent.atomic.AtomicBoolean(true)
        val app = ctx.applicationContext
        val sent = calls.within(id, LIMIT_MS) { try { app.contentResolver.call(PROVIDER, "command", url, null) } catch (_: Exception) { null }.also { late.set(false) } }
        // Fitness n'a pas pris la commande à temps : on la montre, et on attend quand même son résultat.
        if (sent == null && late.get()) { if (open) show(ctx) }
        else if (sent == null || !sent.getBoolean("ok", false)) return SportCoach.Reply(false, "Fitness n'accepte pas encore les commandes du coach. Il faut sa version 1.36 ou plus récente.")
        val live = sent?.getBoolean("live", false) == true
        if (!live && sent != null) {
            if (!open) return SportCoach.Reply(true, WAITS)
            val launch = ctx.packageManager.getLaunchIntentForPackage(PKG)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (launch == null || runCatching { ctx.startActivity(launch) }.isFailure) return SportCoach.Reply(false, "Je n'ai pas pu ouvrir Fitness. Ouvrez-la dans les deux minutes et la commande sera faite.")
        }
        val until = android.os.SystemClock.elapsedRealtime() + if (live) 5_000L else 16_000L
        while (android.os.SystemClock.elapsedRealtime() < until) {
            Thread.sleep(150)
            val r = json(ctx, "result", 1_000L) ?: continue
            if (r.optString("id") == id) return SportCoach.Reply(r.optBoolean("ok"), r.optString("text"))
        }
        return SportCoach.Reply(false, "Fitness n'a pas confirmé. Regardez dans l'appli avant de redemander, pour ne pas le faire deux fois.")
    }
    const val WAITS = "La proposition vous attend dans Fitness."

    /** Séance reportée à la voix, gardée par YANIS ; null s'il n'y en a pas. */
    private fun moved(ctx: Context): String? = com.yanis.arc.briefing.SportMove.get(ctx)?.let { m ->
        val zone = java.time.ZoneId.systemDefault()
        val day = m.day(zone)
        val label = when (day) { LocalDate.now() -> "aujourd'hui"; LocalDate.now().plusDays(1) -> "demain"
            else -> day.format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM", java.util.Locale.FRANCE)) }
        "Séance reportée à la voix : ${m.name}, $label à ${m.spokenHour(zone)}"
    }

    private fun fetchNow(ctx: Context): Fetch {
        if (!isInstalled(ctx)) return Fetch.Failed(
            "L'appli de sport Yanis Fitness Evolution n'est pas installée sur ce téléphone, ou pas dans sa version 1.33 ou plus récente.",
            "Paquet absent : $PKG"
        )
        val res = try {
            ctx.contentResolver.call(PROVIDER, "summary", null, null)
        } catch (e: Exception) { null }
            ?: return Fetch.Failed(
                "Je n'arrive pas à joindre l'appli de sport. Il faut sa version 1.33 ou plus récente, installée par-dessus l'ancienne.",
                "provider indisponible"
            )
        if (!res.getBoolean("ok", false)) return Fetch.Failed(
            "L'appli de sport a refusé de me répondre.", res.getString("message").orEmpty()
        )
        val parsed = SportSummary.parse(res.getString("json"))
            ?: return Fetch.Failed("Le résumé de l'appli de sport est illisible.", "json invalide")
        return Fetch.Ok(parsed)
    }

    fun status(ctx: Context): ActionResult = when (val f = fetch(ctx)) {
        is Fetch.Failed -> moved(ctx)?.let { ActionResult(ok = true, spoken = "$it. ${f.spoken}", technical = f.technical) }
            ?: ActionResult.failed(spoken = f.spoken, technical = f.technical)
        is Fetch.Ok -> ActionResult(ok = true, spoken = listOfNotNull(moved(ctx)?.let { "$it." }, f.summary.spoken(todayKey())).joinToString(" "), technical = "sport_status")
    }

    /** Lien de commande, en texte (pur : testable). [text] est transmis au coach comme une phrase saisie par l'utilisateur. */
    fun commandUrl(action: String, page: String = "", text: String = ""): String? = when (action) {
        "start" -> "yanisfit://cmd/start"
        "open" -> "yanisfit://cmd/open?page=" + URLEncoder.encode(page.ifBlank { "dashboard" }, "UTF-8")
        else -> null
    }

    fun commandUri(action: String, page: String = "", text: String = ""): Uri? = commandUrl(action, page, text)?.let { Uri.parse(it) }

    fun intentFor(uri: Uri): Intent = Intent(Intent.ACTION_VIEW, uri).setPackage(PKG)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    /** Pages acceptées par l'appli de sport (liste fermée des deux côtés). */
    private val pages = mapOf(
        "accueil" to "dashboard", "tableau de bord" to "dashboard", "dashboard" to "dashboard",
        "jarvis" to "jarvis", "coach" to "coach", "mon coach" to "coach", "bilan du coach" to "coach",
        "force" to "force", "1rm" to "force", "bilan de force" to "force",
        "entrainement" to "training", "entraînement" to "training", "seance" to "training", "séance" to "training", "training" to "training",
        "programme" to "program", "calendrier" to "program",
        "progression" to "progress", "poids" to "progress", "photos" to "progress", "mensurations" to "progress",
        "cardio" to "cardio", "piscine" to "cardio",
        "recuperation" to "recovery", "récupération" to "recovery", "bilan" to "recovery",
        "equipe" to "team", "équipe" to "team",
        "nutrition" to "nutrition", "repas" to "nutrition", "regime" to "nutrition", "régime" to "nutrition",
        "profil" to "profile"
    )

    fun pageId(spoken: String): String = pages[spoken.trim().lowercase()] ?: spoken.trim().lowercase().takeIf { it in pages.values } ?: "dashboard"

    /** Lance la commande. Appelé au premier plan (après la réponse parlée) ou depuis une notification. */
    fun run(ctx: Context, action: String, page: String = "", text: String = ""): ActionResult {
        if (action == "quiet") {
            com.yanis.arc.briefing.SportReminder.quiet(ctx)
            return ActionResult(ok = true, spoken = "D'accord, plus de rappel sport aujourd'hui.", technical = "quiet=${todayKey()}")
        }
        if (!isInstalled(ctx)) return ActionResult.failed(
            "L'appli de sport Yanis Fitness Evolution n'est pas installée sur ce téléphone.", "Paquet absent : $PKG"
        )
        val uri = commandUri(action, if (action == "open") pageId(page) else page, text)
            ?: return ActionResult.failed("Commande sport inconnue ou vide.", "action=$action")
        return try {
            ctx.startActivity(intentFor(uri))
            val said = when (action) {
                "start" -> "Je lance la séance du jour dans l'appli de sport. Elle vous indiquera si quelque chose l'en empêche."
                "open" -> "J'ouvre l'appli de sport."
                else -> "Je transmets votre phrase au coach de l'appli de sport."
            }
            ActionResult(ok = true, spoken = said, technical = "uri=$uri")
        } catch (e: Exception) {
            ActionResult.failed(
                "L'appli de sport n'accepte pas la commande. Il faut sa version 1.33 ou plus récente.",
                "startActivity: ${e.javaClass.simpleName}"
            )
        }
    }
}

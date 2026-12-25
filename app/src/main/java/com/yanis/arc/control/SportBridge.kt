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

    /** Dernier résumé reçu, avec l'heure. Sert seulement s'il est du jour. */
    @Volatile private var lastOk: Pair<Fetch.Ok, java.time.LocalDateTime>? = null

    /** Lecture limitée dans le temps. Peut renvoyer le dernier résumé du jour si l'appli ne répond pas à temps. */
    fun fetch(ctx: Context): Fetch = fetchWithin(ctx, LIMIT_MS) ?: recent()
        ?: Fetch.Failed("L'appli de sport ne répond pas. Ouvre-la une fois, puis redemande-moi.", "délai dépassé")

    private fun fetchWithin(ctx: Context, ms: Long): Fetch? {
        val job = pool.submit(java.util.concurrent.Callable { fetchNow(ctx.applicationContext).also {
            if (it is Fetch.Ok) lastOk = it to java.time.LocalDateTime.now()
        } })
        return try { job.get(ms, java.util.concurrent.TimeUnit.MILLISECONDS) } catch (_: Exception) { null }
    }

    private fun recent(): Fetch.Ok? = lastOk?.takeIf { it.second.toLocalDate() == LocalDate.now() }?.first

    /**
     * Résumé du jour donné à la voix dès le début de la conversation : « ma séance du jour ? » n'a plus besoin d'attendre un outil.
     * Lecture très courte (la connexion se prépare pendant ce temps) ; null si rien de sûr.
     */
    fun note(ctx: Context): List<String> {
        val moved = listOfNotNull(moved(ctx))
        val s = ((fetchWithin(ctx, 400L) as? Fetch.Ok) ?: recent())?.summary ?: return moved
        if (!s.ready || s.isStale(todayKey())) return moved
        val sport = "Appli de sport au début de cette conversation : ${s.spoken(todayKey()).take(380)} Réponds à partir de ceci avec tes propres mots, sans outil, sauf séance en cours"
        val meals = s.planFor(todayKey())?.let { "Repas du jour, d'après l'appli de sport : " + s.mealsDay(todayKey(), 0).take(1_100) + " Pour une question sur les repas d'aujourd'hui, réponds à partir de ceci, sans outil" }
        return moved + listOfNotNull(sport, meals)
    }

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
        "say" -> text.trim().takeIf { it.isNotEmpty() }?.let { "yanisfit://cmd/say?text=" + URLEncoder.encode(it.take(300), "UTF-8") }
        else -> null
    }

    fun commandUri(action: String, page: String = "", text: String = ""): Uri? = commandUrl(action, page, text)?.let { Uri.parse(it) }

    fun intentFor(uri: Uri): Intent = Intent(Intent.ACTION_VIEW, uri).setPackage(PKG)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    /** Pages acceptées par l'appli de sport (liste fermée des deux côtés). */
    private val pages = mapOf(
        "accueil" to "dashboard", "tableau de bord" to "dashboard", "dashboard" to "dashboard",
        "jarvis" to "jarvis", "coach" to "jarvis",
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
                "start" -> "Je lance la séance du jour dans l'appli de sport. Elle t'indiquera si quelque chose l'en empêche."
                "open" -> "J'ouvre l'appli de sport."
                else -> "Je transmets ta phrase au coach de l'appli de sport."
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

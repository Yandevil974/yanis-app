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

    fun fetch(ctx: Context): Fetch {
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
        is Fetch.Failed -> ActionResult.failed(spoken = f.spoken, technical = f.technical)
        is Fetch.Ok -> ActionResult(ok = true, spoken = f.summary.spoken(todayKey()), technical = "sport_status")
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
            com.yanis.arc.data.ProactivePrefs.setSportQuietDay(ctx, todayKey())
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

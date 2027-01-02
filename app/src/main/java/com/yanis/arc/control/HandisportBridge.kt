package com.yanis.arc.control

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import org.json.JSONObject

/**
 * Pont sécurisé vers l'application Yanis Handisport (com.yanis.handisport).
 * Ne simule jamais une réussite : si l'application Yanis Handisport n'est pas installée
 * ou si une information (homonyme, note JNAH /4, poids, sexe) manque, renvoie la vérité exacte.
 */
object HandisportBridge {

    const val PKG = "com.yanis.handisport"
    private val PROVIDER_URI: Uri = Uri.parse("content://com.yanis.handisport.provider")

    fun isInstalled(ctx: Context): Boolean = try {
        ctx.packageManager.getPackageInfo(PKG, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    } catch (_: Exception) {
        false
    }

    private fun notInstalledResult(): ActionResult = ActionResult.failed(
        spoken = "L'application Yanis Handisport n'est pas encore installée sur ce téléphone. Installez yanis-handisport.apk pour activer le suivi Handisport.",
        technical = "Paquet absent : $PKG"
    )

    private fun callProvider(ctx: Context, method: String, extras: Bundle): Bundle? {
        return try {
            ctx.contentResolver.call(PROVIDER_URI, method, null, extras)
        } catch (_: Exception) {
            null
        }
    }

    fun recordResult(
        ctx: Context,
        athlete: String?,
        discipline: String?,
        values: String?,
        dcChargeKg: String?,
        dcNote: String?,
        poidsKg: String?,
        lieu: String?,
        type: String?,
        comment: String?,
        rawText: String?,
    ): ActionResult {
        if (!isInstalled(ctx)) return notInstalledResult()
        val ex = Bundle().apply {
            athlete?.takeIf { it.isNotBlank() }?.let { putString("athlete", it) }
            discipline?.takeIf { it.isNotBlank() }?.let { putString("discipline", it) }
            values?.takeIf { it.isNotBlank() }?.let { putString("values", it) }
            dcChargeKg?.takeIf { it.isNotBlank() }?.let { putString("dc_charge_kg", it) }
            dcNote?.takeIf { it.isNotBlank() }?.let { putString("dc_note", it) }
            poidsKg?.takeIf { it.isNotBlank() }?.let { putString("poids_kg", it) }
            lieu?.takeIf { it.isNotBlank() }?.let { putString("lieu", it) }
            type?.takeIf { it.isNotBlank() }?.let { putString("type", it) }
            comment?.takeIf { it.isNotBlank() }?.let { putString("comment", it) }
            rawText?.takeIf { it.isNotBlank() }?.let { putString("raw_text", it) }
        }
        val res = callProvider(ctx, "record", ex)
            ?: return ActionResult.failed(
                spoken = "Impossible de communiquer avec Yanis Handisport. Vérifiez que yanis-handisport.apk est bien installé.",
                technical = "ContentProvider null sur record"
            )
        val ok = res.getBoolean("ok", false)
        val msg = res.getString("message").orEmpty().ifBlank {
            if (ok) "Performance enregistrée dans Yanis Handisport." else "Enregistrement refusé par Yanis Handisport."
        }
        return ActionResult(
            ok = ok,
            spoken = msg,
            technical = res.getString("json").orEmpty(),
            verified = ok
        )
    }

    /** Tous les relevés (lecture seule), en JSON, pour l'analyse de données ; null si Yanis Handisport est absente ou muette. */
    fun series(ctx: Context): String? {
        if (!isInstalled(ctx)) return null
        val res = callProvider(ctx, "series", Bundle()) ?: return null
        if (!res.getBoolean("ok", false)) return null
        return res.getString("json")
    }

    fun query(ctx: Context, athlete: String?, discipline: String?): ActionResult {
        if (!isInstalled(ctx)) return notInstalledResult()
        val ex = Bundle().apply {
            athlete?.takeIf { it.isNotBlank() }?.let { putString("athlete", it) }
            discipline?.takeIf { it.isNotBlank() }?.let { putString("discipline", it) }
        }
        val res = callProvider(ctx, "query", ex)
            ?: return ActionResult.failed(
                spoken = "Impossible de lire les données de Yanis Handisport.",
                technical = "ContentProvider null sur query"
            )
        val ok = res.getBoolean("ok", false)
        val msg = res.getString("message").orEmpty().ifBlank { "Aucune donnée trouvée." }
        return ActionResult(
            ok = ok,
            spoken = msg,
            technical = res.getString("json").orEmpty(),
            verified = ok,
            isInfoOnly = ok
        )
    }

    fun createSession(
        ctx: Context,
        nbJeunes: Int?,
        disciplines: String?,
        rawText: String?,
        openPreview: Boolean = true,
    ): ActionResult {
        if (!isInstalled(ctx)) return notInstalledResult()
        val ex = Bundle().apply {
            if (nbJeunes != null && nbJeunes > 0) putInt("nb_jeunes", nbJeunes)
            disciplines?.takeIf { it.isNotBlank() }?.let { putString("disciplines", it) }
            rawText?.takeIf { it.isNotBlank() }?.let { putString("raw_text", it) }
        }
        val res = callProvider(ctx, "create_session", ex)
            ?: return ActionResult.failed(
                spoken = "Impossible de générer la séance dans Yanis Handisport.",
                technical = "ContentProvider null sur create_session"
            )
        val ok = res.getBoolean("ok", false)
        val msg = res.getString("message").orEmpty()
        val json = runCatching { JSONObject(res.getString("json").orEmpty()) }.getOrNull()
        val seanceId = json?.optString("seanceId").orEmpty()
        if (ok && openPreview && seanceId.isNotBlank()) {
            launchHandisport(ctx, seanceId = seanceId)
        }
        return ActionResult(
            ok = ok,
            spoken = msg.ifBlank { "Séance créée dans Yanis Handisport." },
            technical = json?.toString().orEmpty(),
            verified = ok
        )
    }

    fun undoLast(ctx: Context): ActionResult {
        if (!isInstalled(ctx)) return notInstalledResult()
        val res = callProvider(ctx, "undo", Bundle())
            ?: return ActionResult.failed(
                spoken = "Impossible de joindre Yanis Handisport pour annuler.",
                technical = "ContentProvider null sur undo"
            )
        val ok = res.getBoolean("ok", false)
        return ActionResult(
            ok = ok,
            spoken = res.getString("message").orEmpty().ifBlank { "Action traitée." },
            technical = "HandisportProvider.undo",
            verified = ok
        )
    }

    fun openAppOrSheet(ctx: Context, athlete: String?, view: String?): ActionResult {
        if (!isInstalled(ctx)) return notInstalledResult()
        var athleteId = ""
        var athleteLabel = ""
        if (!athlete.isNullOrBlank()) {
            val qRes = callProvider(ctx, "query", Bundle().apply { putString("athlete", athlete) })
            val j = runCatching { JSONObject(qRes?.getString("json").orEmpty()) }.getOrNull()
            athleteId = j?.optString("athleteId").orEmpty()
            if (athleteId.isBlank()) {
                val errMsg = qRes?.getString("message").orEmpty().ifBlank { "Sportif « $athlete » introuvable dans Yanis Handisport." }
                return ActionResult.failed(spoken = errMsg, technical = "athlete introuvable : $athlete")
            }
            athleteLabel = athlete
        }
        val mappedView = when (view?.lowercase()?.trim()) {
            "saisie", "yanis", "dictee", "terrain", "plateau" -> "yanis"
            "prepa", "entrainement", "seance", "seances" -> "prepa"
            "impression", "imprimer", "pdf" -> "impression"
            "sportifs", "jeunes" -> "sportifs"
            "collectif" -> "collectif"
            "bilans", "bilan" -> "bilans"
            "parametres", "sync" -> "parametres"
            else -> if (athleteId.isNotBlank()) "" else "home"
        }
        val launched = launchHandisport(ctx, athleteId = athleteId, view = mappedView)
        if (!launched) return ActionResult.failed("Impossible d'ouvrir Yanis Handisport.", "launchHandisport=false")
        val spoken = if (athleteId.isNotBlank()) {
            "J'ouvre la fiche de $athleteLabel dans Yanis Handisport."
        } else {
            "J'ouvre Yanis Handisport."
        }
        return ActionResult.done(spoken, "launchHandisport($athleteId, $mappedView)", verified = true)
    }

    private fun launchHandisport(
        ctx: Context,
        athleteId: String = "",
        seanceId: String = "",
        view: String = "",
    ): Boolean = try {
        val intent = ctx.packageManager.getLaunchIntentForPackage(PKG)
            ?: Intent().setClassName(PKG, "$PKG.MainActivity")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (athleteId.isNotBlank()) {
            intent.putExtra("open_athlete_id", athleteId)
            intent.putExtra("open_tab", "performances")
        }
        if (seanceId.isNotBlank()) intent.putExtra("open_seance_id", seanceId)
        if (view.isNotBlank()) intent.putExtra("open_view", view)
        ctx.startActivity(intent)
        true
    } catch (_: Exception) {
        false
    }
}

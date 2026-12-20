package com.yanis.handisport

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle

/**
 * Pont sécurisé par signature (com.yanis.handisport.permission.BRIDGE) permettant à YANIS (com.yanis.arc)
 * d'enregistrer un résultat, consulter les records/objectifs d'un jeune, créer une séance illustrée
 * en 5 étapes ou annuler le dernier enregistrement, même si Yanis Handisport est fermée.
 */
class HandisportProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val ctx = context ?: return Bundle().apply {
            putBoolean("ok", false)
            putString("message", "Contexte Handisport indisponible.")
        }
        val ex = extras ?: Bundle()
        val json = when (method) {
            "ping" -> HandisportWifiServer.getInfo().put("ok", true)
            "record" -> HandisportEngine.recordFromYanis(
                ctx = ctx,
                athleteQuery = ex.getString("athlete"),
                disciplineQuery = ex.getString("discipline"),
                valuesCsv = ex.getString("values"),
                dcChargeKg = ex.getString("dc_charge_kg")?.replace(',', '.')?.toDoubleOrNull(),
                dcNote = ex.getString("dc_note")?.replace(',', '.')?.toDoubleOrNull(),
                poidsKgArg = ex.getString("poids_kg")?.replace(',', '.')?.toDoubleOrNull(),
                lieuArg = ex.getString("lieu"),
                typeArg = ex.getString("type"),
                commentArg = ex.getString("comment"),
                rawText = ex.getString("raw_text") ?: arg,
            )
            "query" -> HandisportEngine.queryFromYanis(
                ctx = ctx,
                athleteQuery = ex.getString("athlete") ?: arg,
                disciplineQuery = ex.getString("discipline"),
            )
            "series" -> HandisportEngine.seriesFromYanis(ctx)
            "create_session" -> HandisportEngine.create5StepSession(
                ctx = ctx,
                nbJeunesArg = ex.getInt("nb_jeunes", 0).takeIf { it > 0 },
                disciplinesArg = ex.getString("disciplines"),
                rawPrompt = ex.getString("raw_text") ?: arg,
            )
            "undo" -> HandisportEngine.undoLastYanis(ctx)
            "wifi_start" -> HandisportWifiServer.start(ctx).put("ok", true)
            else -> return Bundle().apply {
                putBoolean("ok", false)
                putString("message", "Méthode Handisport inconnue : $method")
            }
        }
        return Bundle().apply {
            putBoolean("ok", json.optBoolean("ok", false))
            putString("message", json.optString("message"))
            putString("json", json.toString())
        }
    }

    override fun query(uri: Uri, p: Array<out String>?, s: String?, sa: Array<out String>?, so: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}

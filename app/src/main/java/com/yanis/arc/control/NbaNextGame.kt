package com.yanis.arc.control

import org.json.JSONObject
import java.text.Normalizer
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Lecture prudente du prochain match annoncé par ESPN ; aucune date mémorisée en dur. */
object NbaNextGame {
    fun isSpursNextQuestion(text: String): Boolean {
        val s = Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "").lowercase(Locale.FRENCH).replace('’', '\'')
        val team = Regex("\\b(spurs|san antonio)\\b").containsMatchIn(s)
        val future = Regex("\\b(prochain|prochaine|quand|a quelle heure|quel jour|a venir)\\b").containsMatchIn(s)
        val event = Regex("\\b(match|matchs|rencontre|joue|jouent|jouera|joueront|affronte|affrontent)\\b").containsMatchIn(s)
        val other = Regex("\\b(dernier|derniere|score|resultat|resultats|hier|passe|passee|contre|versus|vs)\\b").containsMatchIn(s)
        return team && future && event && !other
    }

    fun parseSpurs(json: String, now: Instant, zone: ZoneId): String? {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
        val team = root.optJSONObject("team") ?: return null
        if (team.optString("id") != "24") return null
        val events = team.optJSONArray("nextEvent") ?: return null
        data class Game(val at: Instant, val opponent: String, val home: Boolean, val timeValid: Boolean)
        val games = ArrayList<Game>()
        for (i in 0 until events.length()) {
            val event = events.optJSONObject(i) ?: continue
            // ESPN peut omettre les secondes : « 2026-12-03T01:00Z ».
            val at = runCatching { java.time.OffsetDateTime.parse(event.optString("date")).toInstant() }.getOrNull() ?: continue
            if (!at.isAfter(now)) continue
            val comp = event.optJSONArray("competitions")?.optJSONObject(0) ?: continue
            val status = comp.optJSONObject("status")?.optJSONObject("type") ?: continue
            if (status.optString("state") != "pre" || status.optString("name") != "STATUS_SCHEDULED" || status.optBoolean("completed", false)) continue
            val competitors = comp.optJSONArray("competitors") ?: continue
            if (competitors.length() != 2) continue
            var spursHome: Boolean? = null
            var opponent: String? = null
            for (j in 0 until competitors.length()) {
                val c = competitors.optJSONObject(j) ?: continue
                val t = c.optJSONObject("team") ?: continue
                if (t.optString("id") == "24") {
                    spursHome = when (c.optString("homeAway")) { "home" -> true; "away" -> false; else -> null }
                } else {
                    opponent = t.optString("displayName").trim().takeIf { it.isNotEmpty() }
                }
            }
            if (spursHome == null || opponent == null) continue
            games.add(Game(at, opponent, spursHome, event.optBoolean("timeValid", false) && comp.optBoolean("timeValid", false)))
        }
        val game = games.minByOrNull { it.at } ?: return null
        val local = game.at.atZone(zone)
        val date = local.format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.FRANCE))
        val where = if (game.home) "à domicile" else "à l'extérieur"
        val whenText = if (game.timeValid) {
            val time = local.format(DateTimeFormatter.ofPattern("HH 'h' mm", Locale.FRANCE))
            "le $date à $time, heure du téléphone (${zone.id})"
        } else "à une date et un horaire à confirmer"
        return "Selon ESPN, le prochain match des Spurs est contre ${game.opponent}, $where, $whenText. Les horaires peuvent changer."
    }
}

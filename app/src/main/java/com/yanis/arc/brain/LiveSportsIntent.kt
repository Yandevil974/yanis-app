package com.yanis.arc.brain

import java.text.Normalizer
import java.util.Locale

/** Questions de calendrier/résultats sportifs : jamais une commande de lecture musicale. */
object LiveSportsIntent {
    fun matches(text: String): Boolean {
        val s = Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "").lowercase(Locale.FRENCH).replace('’', '\'')
        if (Regex("^\\s*(?:cherche|recherche|google|ouvre|va sur|lance|joue[- ]moi)\\b").containsMatchIn(s)) return false
        val event = Regex("\\b(matchs?|scores?)\\b").containsMatchIn(s)
        val teamContext = Regex("\\b(nba|spurs|basket|football|foot|rugby|tennis|equipe|equipes)\\b").containsMatchIn(s)
        val sportsDetail = Regex("\\b(resultats?|calendrier|classement|rencontres?)\\b").containsMatchIn(s) && teamContext
        val sportsPlay = Regex("\\b(quand|a quelle heure|quel jour)\\b.*\\b(joue|jouent|jouera|joueront|affronte|affrontent)\\b").containsMatchIn(s)
        val music = Regex("\\b(musique|chanson|album|spotify|deezer|youtube music)\\b").containsMatchIn(s)
        return !music && (event || sportsDetail || sportsPlay)
    }
}

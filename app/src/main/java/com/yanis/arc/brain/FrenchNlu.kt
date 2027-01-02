package com.yanis.arc.brain

import java.text.Normalizer
import java.util.Locale

/**
 * Compréhension hors ligne du français.
 *
 * Objectif : YANIS doit obéir même sans réseau et sans compte, et il doit
 * comprendre PLUSIEURS formulations d'une même demande. C'est un analyseur
 * à règles, déterministe et testable — il ne remplace pas le moteur de
 * langage, il le double pour les commandes d'appareil.
 *
 * Chaque commande reconnue porte un score ; la meilleure gagne.
 */
data class ParsedCommand(
    val tool: String,
    val args: Map<String, Any>,
    val label: String,
    val score: Float = 1f
)

object FrenchNlu {

    // ------------------------------------------------------------------
    // Normalisation
    // ------------------------------------------------------------------

    fun normalize(input: String): String {
        val noAccents = Normalizer.normalize(input, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
        return noAccents.lowercase(Locale.FRENCH)
            .replace("’", "'")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /** Retire l'adresse à YANIS et la politesse en tête et fin de phrase. */
    private fun stripWakeWord(s: String): String {
        var t = s.replace(Regex("[?!.]+$"), "").trim()
        t = t.replace(Regex("^(dis|hey|hé|eh|coucou)\\s+"), "")
        t = t.replace(Regex("^(yanis|yannis|yani)[\\s,]+"), "")
        t = t.replace(Regex("^(s'il te plait|stp|s'il vous plait)\\s+"), "")
        t = t.replace(Regex("^(peux[- ]tu|pouvez[- ]vous|est[- ]ce que tu peux|tu peux|pourrais[- ]tu)\\s+"), "")
        t = t.replace(Regex("^(je veux que tu|je voudrais que tu|il faut que tu)\\s+"), "")
        t = t.replace(Regex("^(merci de|merci d')\\s*"), "")
        return t.trim()
    }

    /** Nombres en toutes lettres -> chiffres (0-100). */
    private fun wordsToNumbers(s: String): String {
        val units = mapOf(
            "zero" to 0, "un" to 1, "une" to 1, "deux" to 2, "trois" to 3, "quatre" to 4,
            "cinq" to 5, "six" to 6, "sept" to 7, "huit" to 8, "neuf" to 9, "dix" to 10,
            "onze" to 11, "douze" to 12, "treize" to 13, "quatorze" to 14, "quinze" to 15,
            "seize" to 16, "vingt" to 20, "trente" to 30, "quarante" to 40,
            "cinquante" to 50, "soixante" to 60, "quatre vingt" to 80, "cent" to 100
        )
        var out = s
        // formes composées simples : « vingt cinq », « soixante dix »
        out = out.replace(Regex("(quatre[- ]vingt[s]?|soixante[- ]dix|vingt[- ]et[- ]un)")) { m ->
            when {
                m.value.contains("quatre") -> "80"
                m.value.contains("dix") -> "70"
                else -> "21"
            }
        }
        for ((w, n) in units.entries.sortedByDescending { it.key.length }) {
            out = out.replace(Regex("\\b$w\\b"), n.toString())
        }
        return out
    }

    private fun numberIn(s: String, default: Int? = null): Int? {
        Regex("(\\d{1,3})\\s*(?:pour ?cent|%)?").find(s)?.let {
            return it.groupValues[1].toIntOrNull()
        }
        return default
    }

    // ------------------------------------------------------------------
    // Découpage en plusieurs commandes
    // ------------------------------------------------------------------

    /** « ouvre YouTube et baisse le son » -> deux commandes. */
    fun splitCommands(text: String): List<String> {
        val n = normalize(text)
        val splitter = Regex(
            "\\s+et\\s+(?=(ouvre|lance|demarre|mets|baisse|augmente|monte|coupe|active|desactive|eteins|allume|verrouille|retourne|reviens|affiche|liste|programme|ferme|met))" +
                "|\\s+puis\\s+|\\s*;\\s*|\\s+ensuite\\s+"
        )
        val parts = n.split(splitter)
        return parts.map { it.trim() }.filter { it.isNotEmpty() }
    }

    // ------------------------------------------------------------------
    // Analyse principale
    // ------------------------------------------------------------------

    fun parse(raw: String): List<ParsedCommand> {
        val cleaned = splitCommands(stripWakeWord(normalize(raw)))
        val results = ArrayList<ParsedCommand>()
        for (chunk in cleaned) {
            parseSingle(wordsToNumbers(chunk))?.let { results.add(it) }
        }
        return results
    }

    private fun parseSingle(s: String): ParsedCommand? {
        if (s.isBlank()) return null
        val c = candidates(s)
        return c.maxByOrNull { it.score }
    }

    /** Toutes les interprétations possibles, avec un score. */
    fun candidates(sIn: String): List<ParsedCommand> {
        val s = sIn
        val out = ArrayList<ParsedCommand>()

        // ---- 1. ouvrir une application -------------------------------------
        val openPatterns = listOf(
            Regex("^(?:ouvre|ouvrir|lance|lancer|demarre|demarrer|execute|executer|start)(?:[- ]moi)?\\s+(?:l'?application\\s+|l'?appli\\s+|app\\s+|le logiciel\\s+)?(.+)$"),
            Regex("^(?:met|mets|mettre)\\s+(?:l'?application\\s+|l'?appli\\s+)?(.+?)\\s+(?:en marche|en route)$"),
            Regex("^(?:je veux|je voudrais|j'aimerais)\\s+(?:ouvrir|lancer|voir)\\s+(?:l'?application\\s+|l'?appli\\s+)?(.+)$"),
            Regex("^(?:va sur|vas sur|va dans|affiche)\\s+(?:l'?application\\s+|l'?appli\\s+)?(.+)$")
        )
        for (p in openPatterns) {
            val m = p.find(s)
            if (m != null) {
                val app = m.groupValues[1]
                    .replace(Regex("\\b(s'il te plait|stp|pour moi|maintenant|tout de suite)\\b"), "")
                    .trim()
                // Ne pas confondre « affiche mes applications » ou « ouvre les réglages »
                // avec une demande d'ouverture d'application, SANS bloquer les vraies
                // applications comme « Google Agenda », « Google Photos », « Samsung Notes », « Galerie ».
                val isKnownMultiWordApp = Regex(
                    "\\b(youtube music|yt music|samsung music|apple music|amazon music" +
                            "|google photos|google agenda|samsung notes|prime video|appareil photo|yanis handisport|suivi handisport)\\b"
                ).containsMatchIn(app)
                val isBareSystemCommand = Regex(
                    "^(?:un |une |1 |mon |ma |mes |les |la |le |l')?(?:applications?|applis?|apps?|parametres?|reglages?" +
                            "|luminosite|volume|wifis?|wi-fi|bluetooth|ne pas deranger|deranger" +
                            "|lampe|torche|ecran|alarmes?|reveil|notifications?|batterie" +
                            "|localisation|musique|lecture|panneau|chronos?|chronometres?" +
                            "|minuteurs?|timer|compte a rebours|itineraire|navigation)\\b"
                ).containsMatchIn(app)
                if (app.isNotEmpty() && (isKnownMultiWordApp || !isBareSystemCommand)) {
                    out.add(ParsedCommand("open_app", mapOf("app" to app), "Ouvrir $app", 0.9f))
                }
            }
        }

        // ---- 2. accueil / retour / fermeture -------------------------------
        if (Regex("(retourne|reviens|va|retour|remets|ramene).*(accueil|ecran d'accueil|home)")
                .containsMatchIn(s) || s == "accueil" || s == "home"
        ) {
            out.add(ParsedCommand("go_home", emptyMap(), "Retour à l'accueil", 0.95f))
        }
        if (Regex("(ferme|fermer|masque|cache)\\s+(cette\\s+)?(fenetre|panneau|menu|interface|ecran)").containsMatchIn(s)) {
            out.add(ParsedCommand("close_window", emptyMap(), "Fermer les panneaux", 0.9f))
        }
        if (Regex("(reviens|retourne).*(interface|yanis|toi)").containsMatchIn(s)) {
            out.add(ParsedCommand("close_window", emptyMap(), "Revenir à YANIS", 0.85f))
        }

        // ---- 3. luminosité ------------------------------------------------
        if (s.contains("luminosite") || s.contains("luminosité") || s.contains("brillance")) {
            val pct = numberIn(s)
            when {
                Regex("(maximum|max|a fond|au plus fort|pleine)").containsMatchIn(s) ->
                    out.add(ParsedCommand("set_brightness", mapOf("percent" to 100), "Luminosité maximale", 0.95f))
                Regex("(minimum|au plus bas|au minimum)").containsMatchIn(s) ->
                    out.add(ParsedCommand("set_brightness", mapOf("percent" to 5), "Luminosité minimale", 0.95f))
                Regex("(baisse|baisser|reduis|reduire|diminue|moins|descend)").containsMatchIn(s) ->
                    out.add(
                        ParsedCommand(
                            "adjust_brightness", mapOf("delta" to -(pct ?: 20)),
                            "Baisser la luminosité", 0.95f
                        )
                    )
                Regex("(augmente|monte|plus|remonte|monter)").containsMatchIn(s) ->
                    out.add(
                        ParsedCommand(
                            "adjust_brightness", mapOf("delta" to (pct ?: 20)),
                            "Augmenter la luminosité", 0.95f
                        )
                    )
                pct != null ->
                    out.add(ParsedCommand("set_brightness", mapOf("percent" to pct), "Luminosité $pct%", 0.95f))
            }
        }

        // ---- 4. volume ----------------------------------------------------
        if (s.contains("volume") || s.contains("son")) {
            val pct = numberIn(s)
            when {
                Regex("(coupe|couper|mute|sourdine|silencieux|muet)").containsMatchIn(s) ->
                    out.add(ParsedCommand("mute", emptyMap(), "Couper le son", 0.9f))
                Regex("(baisse|baisser|reduis|reduire|moins|descend)").containsMatchIn(s) ->
                    out.add(
                        ParsedCommand(
                            "adjust_volume", mapOf("delta" to -(pct ?: 3)),
                            "Baisser le volume", 0.9f
                        )
                    )
                Regex("(augmente|monte|plus|remonte|monter)").containsMatchIn(s) ->
                    out.add(
                        ParsedCommand(
                            "adjust_volume", mapOf("delta" to (pct ?: 3)),
                            "Augmenter le volume", 0.9f
                        )
                    )
                pct != null ->
                    out.add(ParsedCommand("set_volume", mapOf("percent" to pct), "Volume $pct%", 0.9f))
            }
        }

        // ---- 5. Ne pas déranger -------------------------------------------
        if (Regex("ne pas deranger|mode silencieux|zen mode|dnd").containsMatchIn(s)) {
            val off = Regex("(desactive|desactiver|coupe|couper|enleve|retire|désactive)").containsMatchIn(s)
            out.add(
                ParsedCommand(
                    "set_dnd", mapOf("enabled" to !off),
                    if (off) "Désactiver Ne pas déranger" else "Activer Ne pas déranger",
                    0.95f
                )
            )
        }

        // ---- 6. verrouillage / écran --------------------------------------
        if (Regex("(verrouille|verrouiller|bloque l'ecran|bloque le telephone|lock)").containsMatchIn(s)) {
            out.add(ParsedCommand("lock_device", emptyMap(), "Verrouiller", 0.9f))
        }
        if (Regex("(eteins|eteindre|coupe)\\s+(l')?(ecran|affichage)").containsMatchIn(s) ||
            Regex("ecran (noir|eteint)").containsMatchIn(s)
        ) {
            out.add(ParsedCommand("lock_device", emptyMap(), "Éteindre l'écran", 0.9f))
        }

        // ---- 7. lampe -----------------------------------------------------
        if (Regex("(lampe|torche|flash)").containsMatchIn(s)) {
            val off = Regex("(eteins|eteindre|coupe|couper|desactive|off|retire)").containsMatchIn(s)
            out.add(ParsedCommand("torch", mapOf("on" to !off), if (off) "Éteindre la lampe" else "Allumer la lampe", 0.9f))
        }

        // ---- 8. réglages / wifi / bluetooth -------------------------------
        if (Regex("(wifi|wi-fi|internet)").containsMatchIn(s)) {
            val off = Regex("(desactive|coupe|eteins)").containsMatchIn(s)
            val on = Regex("(active|allume|connecte|mets)").containsMatchIn(s)
            if (off || on) {
                out.add(ParsedCommand("wifi_panel", emptyMap(), "Panneau Wi-Fi", 0.9f))
            } else {
                out.add(ParsedCommand("open_settings", mapOf("section" to "wifi"), "Réglages Wi-Fi", 0.85f))
            }
        }
        if (s.contains("bluetooth")) {
            val off = Regex("(desactive|coupe|eteins)").containsMatchIn(s)
            val on = Regex("(active|allume|connecte)").containsMatchIn(s)
            out.add(
                ParsedCommand(
                    "bluetooth_panel",
                    if (on) mapOf("enable" to true) else if (off) mapOf("enable" to false) else emptyMap(),
                    "Réglages Bluetooth", 0.9f
                )
            )
        }
        val settingsSections = mapOf(
            "affichage" to "display", "ecran" to "display",
            "son" to "sound", "batterie" to "battery",
            "notification" to "notifications", "localisation" to "location",
            "gps" to "location", "applications" to "apps", "parametres" to "apps",
            "reglages" to "apps"
        )
        for ((kw, section) in settingsSections) {
            // « ouvre les paramètres » sans autre précision, ou « réglages de l'affichage »
            if (Regex("(parametres|reglages)\\s+(de |du |d'|des )?$kw").containsMatchIn(s) ||
                (s.contains(kw) && Regex("(parametres|reglages)").containsMatchIn(s))
            ) {
                out.add(
                    ParsedCommand(
                        "open_settings", mapOf("section" to section),
                        "Réglages $kw", 0.8f
                    )
                )
            }
        }
        if (Regex("^(ouvre|affiche|montre)?\\s*(les )?(parametres|reglages)$").containsMatchIn(s)) {
            out.add(ParsedCommand("open_settings", mapOf("section" to "apps"), "Réglages", 0.8f))
        }

        // ---- 9. applications : listes -------------------------------------
        if (Regex("(liste|affiche|montre|quelles sont|qu'est ce que j'ai).*(applications|applis|apps)").containsMatchIn(s) &&
            !Regex("(ouverte|recente|utilise)").containsMatchIn(s)
        ) {
            out.add(ParsedCommand("list_apps", emptyMap(), "Lister les applications", 0.9f))
        }
        if (Regex("(quelles|quels|qu'est ce qui|quoi).*(application|appli|apps).*(ouvert|ouverte|tourne|lance|recente|utilise)").containsMatchIn(s) ||
            Regex("(applications|applis)\\s+(ouvertes|recentes)").containsMatchIn(s)
        ) {
            out.add(ParsedCommand("recent_apps", emptyMap(), "Applications récentes", 0.9f))
        }

        // ---- 10. média ----------------------------------------------------
        if (Regex("^(?:pause|play|lecture|reprends? (?:la )?(?:musique|lecture)|mets? (?:la )?musique)(?:\\s|$)").containsMatchIn(s) &&
            !Regex("(ouvre|lance|demarre)").containsMatchIn(s)
        ) {
            val action = when {
                Regex("(suivant|suivante|next|passe)").containsMatchIn(s) -> "next"
                Regex("(precedent|precedente|previous|reviens)").containsMatchIn(s) -> "previous"
                Regex("(stop|arrete|arret)").containsMatchIn(s) -> "stop"
                else -> "play"
            }
            out.add(ParsedCommand("media", mapOf("action" to action), "Musique : $action", 0.8f))
        }
        if (Regex("^(suivant|suivante|piste suivante)$").containsMatchIn(s)) {
            out.add(ParsedCommand("media", mapOf("action" to "next"), "Piste suivante", 0.85f))
        }
        if (Regex("^(pause|stop|(?:arrete|stoppe) (?:la )?(?:musique|lecture)|mets? la musique en pause)$").containsMatchIn(s)) {
            out.add(ParsedCommand("media", mapOf("action" to "pause"), "Pause", 0.85f))
        }

        // ---- 11. réveil ---------------------------------------------------
        val alarm = Regex("(reveil|alarme|alarm|reveille moi)\\D{0,12}(\\d{1,2})\\s*(?:h|heures?|:)?\\s*(\\d{1,2})?")
            .find(s)
        if (alarm != null && Regex("(reveil|alarme|alarm)").containsMatchIn(s)) {
            val hour = alarm.groupValues[2].toIntOrNull() ?: 7
            val minute = alarm.groupValues[3].toIntOrNull() ?: 0
            out.add(ParsedCommand("set_alarm", mapOf("hour" to hour, "minute" to minute), "Réveil $hour h $minute", 0.9f))
        }

        // ---- 12. recherche / web -----------------------------------------
        val search = Regex("^(?:cherche|recherche|google|cherche moi)\\s+(.+)$").find(s)
        if (search != null) {
            out.add(ParsedCommand("web_search", mapOf("query" to search.groupValues[1].trim()), "Recherche web", 0.8f))
        }
        val url = Regex("^(?:ouvre|va sur)\\s+((?:https?://)?[a-z0-9-]+\\.[a-z]{2,}.*)$").find(s)
        if (url != null && s.contains(".")) {
            out.add(ParsedCommand("open_url", mapOf("url" to url.groupValues[1].trim()), "Ouvrir le site", 0.85f))
        }

        // ---- 12b. météo vocale en direct & infos Web en direct (v84) -----
        if (search == null && !Regex("^(?:ouvre|lance|demarre)\\b").containsMatchIn(s)) {
            if (Regex("\\b(meteo|quel temps|temps fait|pleuvoir|va t il pleuvoir|previsions? meteo)\\b").containsMatchIn(s)) {
                val cityMatch = Regex("\\b(?:a|au|aux|de|du|des|sur|pour|dans)\\s+([a-z][a-z -]{1,30})$").find(s)
                val rawCity = cityMatch?.groupValues?.get(1)?.trim()
                    ?.takeIf { !Regex("^(aujourd'hui|demain|ce soir|cette semaine|maintenant|dehors|ici)$").matches(it) }
                    ?: ""
                out.add(ParsedCommand("get_weather", mapOf("city" to rawCity), "Météo en direct", 0.9f))
            } else if (Regex("\\b(programme\\s+(?:du\\s+|de\\s+)?cinema|films?\\s+a\\s+l'affiche|seances?\\s+cinema|qu'est ce qui passe au cinema)\\b").containsMatchIn(s)) {
                out.add(ParsedCommand("live_web_answer", mapOf("query" to s), "Programme cinéma en direct", 0.88f))
            }
        }

        // ================================================================
        // v51 — minuteur, chrono, itinéraire, appel, message, photo,
        //        agenda, musique
        // ================================================================

        // ---- 15. minuteur -------------------------------------------------
        if (Regex("^(annule|arrete|stoppe|supprime|efface)\\s+(le |mon |ce )?(minuteur|compte a rebours|timer)").containsMatchIn(s) ||
            s == "annule le minuteur" || s == "stop minuteur"
        ) {
            out.add(ParsedCommand("cancel_timer", emptyMap(), "Annuler le minuteur", 0.95f))
        } else if (Regex("(combien de temps|il reste|temps restant|combien reste)").containsMatchIn(s) &&
            Regex("(minuteur|compte a rebours|timer|reste)").containsMatchIn(s)
        ) {
            out.add(ParsedCommand("timer_status", emptyMap(), "Temps restant", 0.85f))
        } else {
            val timer = Regex(
                "^(?:mets?|met|lance|demarre|programme|minuteur de|chronometre)?\\s*" +
                        "(?:un |une |le |la )?(?:minuteur|compte a rebours|timer|alarme de|rappel dans)\\s*" +
                        "(?:de |pour |dans |d')?\\s*(\\d{1,3})\\s*" +
                        "(minutes?|min|mn|secondes?|sec|s|heures?|h)?"
            ).find(s)
            if (timer != null) {
                val value = timer.groupValues[1].toIntOrNull()
                if (value != null && value > 0) {
                    val unit = timer.groupValues[2]
                    val minutes = when {
                        unit.startsWith("sec") || unit == "s" -> (value / 60).coerceAtLeast(1)
                        unit.startsWith("heur") || unit == "h" -> value * 60
                        else -> value
                    }
                    out.add(
                        ParsedCommand(
                            "set_timer",
                            mapOf("minutes" to minutes),
                            "Minuteur de $minutes minutes",
                            0.95f
                        )
                    )
                }
            }
        }

        // ---- 16. chrono ---------------------------------------------------
        if (Regex("^(arrete|stop|stoppe|coupe)\\s+(le |mon )?(chrono|chronometre)").containsMatchIn(s)) {
            out.add(ParsedCommand("stop_stopwatch", emptyMap(), "Arrêter le chrono", 0.92f))
        } else if (Regex("(chrono|chronometre)").containsMatchIn(s) &&
            Regex("^(lance|demarre|start|top|mets|met)").containsMatchIn(s)
        ) {
            out.add(ParsedCommand("start_stopwatch", emptyMap(), "Lancer le chrono", 0.9f))
        } else if (Regex("(chrono|chronometre)").containsMatchIn(s)) {
            out.add(ParsedCommand("stopwatch_status", emptyMap(), "État du chrono", 0.75f))
        }

        // ---- 17. itinéraire ----------------------------------------------
        val route = Regex(
            "^(?:itineraire|navigation|route|guide[- ]moi|emmene[- ]moi|conduis[- ]moi)" +
                    "\\s*(?:vers|a|au|aux|pour|jusqu'a)?\\s*(.+)$"
        ).find(s)
        if (route != null) {
            val dest = route.groupValues[1].trim()
            if (dest.isNotBlank()) {
                out.add(ParsedCommand("navigate_to", mapOf("destination" to dest), "Itinéraire vers $dest", 0.9f))
            }
        }

        // ---- 18. appel ----------------------------------------------------
        val call = Regex("^(?:appelle|telephone a|telephone|sonne|fais sonner)\\s+(.+)$").find(s)
        if (call != null) {
            val who = call.groupValues[1].trim().removePrefix("a ").removePrefix("au ").trim()
            if (who.isNotBlank()) {
                out.add(ParsedCommand("dial", mapOf("target" to who), "Appeler $who", 0.9f))
            }
        }

        // ---- 19. message préparé ------------------------------------------
        val sms = Regex(
            "^(?:envoie|ecris|envoie un message|envoie un sms|previens|dis a)" +
                    "\\s*(?:un message|un sms|a|au)?\\s*([^:]+?)\\s*[:,-]?\\s*(?:que |pour dire |: )?(.+)$"
        ).find(s)
        if (sms != null && s.contains(":")) {
            val who = sms.groupValues[1].trim()
            val body = sms.groupValues[2].trim()
            if (who.isNotBlank() && body.isNotBlank()) {
                out.add(
                    ParsedCommand(
                        "compose_sms",
                        mapOf("target" to who, "text" to body),
                        "Message pour $who",
                        0.9f
                    )
                )
            }
        } else {
            val sms2 = Regex("^(?:envoie|ecris)\\s+(?:un message|un sms)\\s+a\\s+(.+?)\\s+(?:disant|pour dire|:)\\s*(.+)$").find(s)
            if (sms2 != null) {
                out.add(
                    ParsedCommand(
                        "compose_sms",
                        mapOf("target" to sms2.groupValues[1].trim(), "text" to sms2.groupValues[2].trim()),
                        "Message préparé",
                        0.88f
                    )
                )
            }
        }

        // ---- 20. photo / vidéo --------------------------------------------
        if (Regex("(prends|prend|fais|fait|capture)\\s+(une |la )?(photo|picture)").containsMatchIn(s)) {
            out.add(ParsedCommand("camera_photo", emptyMap(), "Prendre une photo", 0.92f))
        }
        if (Regex("(prends|prend|fais|fait|enregistre)\\s+(une |la )?(video)").containsMatchIn(s)) {
            out.add(ParsedCommand("camera_video", emptyMap(), "Filmer une vidéo", 0.9f))
        }

        // ---- 21. agenda ----------------------------------------------------
        val looksLikeComms = Regex("(notification|notifications|message|messages|comms|communications)")
            .containsMatchIn(s)
        if (!looksLikeComms && Regex("(mon agenda|mes rendez[- ]vous|prochain rendez[- ]vous|" +
                    "qu'est[- ]ce que j'ai|quels sont mes rendez|ma journee|mon planning|" +
                    "mon emploi du temps)")
                .containsMatchIn(s)
        ) {
            out.add(ParsedCommand("calendar_next", emptyMap(), "Lire l'agenda", 0.88f))
        }

        // ---- 22. « joue <titre> » ------------------------------------------
        val play = Regex("^(?:joue|joue[- ]moi|ecoute|ecoute[- ]moi|mets[- ]moi|fais[- ]moi ecouter)\\s+(.+)$").find(s)
        if (play != null) {
            val q = play.groupValues[1].trim()
            val notMusic = Regex("\b(musique|son|volume|silence|minuteur|chrono|reveil|lampe|torche|luminosite|" +
                    "dnd|ne pas deranger|pause|suivant|precedent|stop)\b").containsMatchIn(q)
            if (q.isNotBlank() && !notMusic) {
                out.add(ParsedCommand("play_search", mapOf("query" to q), "Chercher « $q »", 0.88f))
            }
        }

        // ================================================================
        // v52 — panneau COMMS : lire, répondre, effacer, filtrer
        // ================================================================

        // ---- 23. répondre à une notification ------------------------------
        val reply = Regex("^(?:reponds|repond|reponds a|reponds au|reponds a la|ecris a)\\s+" +
                "(.+?)\\s*(?::|disant|pour dire|-)\\s*(.+)$").find(s)
        if (reply != null) {
            val who = reply.groupValues[1].trim().removePrefix("a ").removePrefix("au ").trim()
            val body = reply.groupValues[2].trim()
            if (who.isNotBlank() && body.isNotBlank()) {
                out.add(
                    ParsedCommand(
                        "reply_notification",
                        mapOf("who" to who, "text" to body),
                        "Répondre à $who",
                        0.9f
                    )
                )
            }
        }

        // ---- 24. lire les notifications ----------------------------------
        if (Regex("^(lis|lis[- ]moi|dis[- ]moi|annonce)" +
                    "(?:\\s+(?:moi|mes|les|la|le|derniere?|derniers?))*\\s*" +
                    "(?:notification|notifications|message|messages|comms|communications)")
                .containsMatchIn(s) ||
            Regex("(qu'est[- ]ce que j'ai|j'ai quoi)\\s+comme\\s+(notification|message)").containsMatchIn(s)
        ) {
            val app = Regex("(?:de|sur|dans)\\s+([a-z0-9.]+)\\s*$").find(s)?.groupValues?.get(1)
            val args = HashMap<String, Any>()
            if (!app.isNullOrBlank() && app.length > 2) args["app"] = app
            out.add(ParsedCommand("read_notifications", args, "Lire les notifications", 0.9f))
        }

        // ---- 25. effacer les notifications --------------------------------
        if (Regex("^(efface|supprime|vide|nettoie|enleve|range)\\s+" +
                    "(?:toutes\\s+)?(?:les\\s+|mes\\s+)?(notification|notifications|comms|communications)")
                .containsMatchIn(s)
        ) {
            out.add(ParsedCommand("clear_notifications", emptyMap(), "Effacer les notifications", 0.9f))
        }

        // ---- 26. filtrer la surveillance ----------------------------------
        val only = Regex("^(?:surveille|ecoute|garde)\\s+(?:seulement|uniquement|que)\\s+(.+)$").find(s)
            ?: Regex("^(?:seulement|uniquement)\\s+(?:les notifications de\\s+)?(.+)$").find(s)
            ?: Regex("^(?:arrete de surveiller|ignore)\\s+(?:les notifications de\\s+)?(.+)$").find(s)
        if (only != null) {
            val app = only.groupValues[1].trim()
            if (app.isNotBlank() && app != "tout" && app != "toutes") {
                out.add(
                    ParsedCommand(
                        "notif_filter",
                        mapOf("app" to app),
                        "Surveiller $app",
                        0.85f
                    )
                )
            }
        }
        if (Regex("^(surveille|ecoute)\\s+(tout|toutes)\\s*(les applications)?").containsMatchIn(s)) {
            out.add(ParsedCommand("notif_filter", emptyMap(), "Tout surveiller", 0.85f))
        }

        // ================================================================
        // v53 — routines automatiques
        // ================================================================

        // ---- 27. routines : consultation et suppression -------------------
        if (Regex("^(quelles routines|mes routines|liste (les|mes) routines|" +
                    "qu'est[- ]ce que tu as comme routines|etat des routines)")
                .containsMatchIn(s)
        ) {
            out.add(ParsedCommand("routine_status", emptyMap(), "État des routines", 0.9f))
        }

        val delRoutine = Regex("^(?:supprime|enleve|efface|retire)\\s+(?:la |les )?routines?\\s*(?:du |de la |des |de |pour )?(.*)$")
            .find(s)
        if (delRoutine != null) {
            val what = delRoutine.groupValues[1].trim()
            out.add(
                ParsedCommand(
                    "remove_routine",
                    if (what.isBlank()) emptyMap() else mapOf("query" to what),
                    "Supprimer la routine",
                    0.9f
                )
            )
        }

        // ---- 28. routines : création --------------------------------------
        val trigger = when {
            Regex("(chargeur|branche le telephone|mets en charge|je charge)").containsMatchIn(s) &&
                    Regex("(soir|nuit|apres 21|apres 22|tard)").containsMatchIn(s) -> "nuit"
            Regex("(chargeur|branche le telephone|mets en charge|je charge)").containsMatchIn(s) -> "charger"
            Regex("(casque|ecouteurs)").containsMatchIn(s) -> "casque"
            Regex("(chaque jour|tous les jours|le matin a|le soir a|a \\d{1,2}\\s*h)").containsMatchIn(s) -> "heure"
            else -> null
        }
        val scenarioFromWords = when {
            Regex("(concentration|me concentrer|focus|bosser|travailler)").containsMatchIn(s) -> "focus"
            Regex("(sommeil|dormir|coucher|bonne nuit|dodo)").containsMatchIn(s) -> "sleep"
            Regex("(soiree|ambiance|detente du soir)").containsMatchIn(s) -> "evening"
            Regex("(detente|relax|calme|silence)").containsMatchIn(s) -> "relax"
            Regex("(travail|boulot|bureau|depart)").containsMatchIn(s) -> "work"
            else -> null
        }
        if (trigger != null && scenarioFromWords != null) {
            val args = HashMap<String, Any>()
            args["trigger"] = trigger
            args["scenario"] = scenarioFromWords
            if (trigger == "heure") {
                val hm = Regex("(\\d{1,2})\\s*h\\s*(\\d{1,2})?").find(s)
                args["hour"] = hm?.groupValues?.get(1)?.toIntOrNull() ?: 22
                args["minute"] = hm?.groupValues?.get(2)?.toIntOrNull() ?: 0
            }
            out.add(ParsedCommand("add_routine", args, "Créer une routine", 0.9f))
        }

        // ================================================================
        // v54 — journal, annulation, notes, rappels
        // ================================================================

        // ---- 29. journal ---------------------------------------------------
        if (Regex("^(ton journal|le journal|journal|historique|" +
                    "qu'est[- ]ce que tu as fait( aujourd'hui)?|" +
                    "qu'as[- ]tu fait( aujourd'hui)?|ton activite)")
                .containsMatchIn(s)
        ) {
            out.add(ParsedCommand("journal_today", emptyMap(), "Journal du jour", 0.9f))
        }

        // ---- 30. annulation ------------------------------------------------
        if (Regex("^(annule|defais|revient sur)\\s+(ce que tu viens de faire|ta derniere action|" +
                    "la derniere action|l'action precedente|ca)")
                .containsMatchIn(s) ||
            s == "annule" || s == "annule tout" || s == "defais"
        ) {
            out.add(ParsedCommand("undo_last", emptyMap(), "Annuler la dernière action", 0.9f))
        }

        // ---- 31. notes -----------------------------------------------------
        if (Regex("^(relis|lis|montre|affiche)(?:[- ]moi)?( mes| les)? notes?$").containsMatchIn(s) ||
            s == "mes notes"
        ) {
            out.add(ParsedCommand("list_notes", emptyMap(), "Relire mes notes", 0.9f))
        } else {
            val note = Regex("^(?:note|notes|prends note|memo|pense[- ]bete)\\s*(?:que |de |:)?\\s*(.+)$")
                .find(s)
            if (note != null) {
                val text = note.groupValues[1].trim()
                if (text.length > 2) {
                    out.add(ParsedCommand("add_note", mapOf("text" to text), "Prendre une note", 0.94f))
                }
            }
        }

        // ---- 32. rappels ---------------------------------------------------
        if (Regex("^(mes rappels|quels? (sont )?mes rappels|liste (les|mes) rappels|rappels en attente)$").containsMatchIn(s)) {
            out.add(ParsedCommand("list_reminders", emptyMap(), "Lister les rappels", 0.92f))
        }
        val cancelRem = Regex(
            "^(?:annule|supprime|efface|enleve|retire)\\s+(?:tous\\s+)?(?:le |les |mon |mes )?(?:rappels?|reveils? parles?)" +
                    "\\s*(?:du |de la |des |de |pour )?(.*)$"
        ).find(s)
        if (cancelRem != null) {
            val q = cancelRem.groupValues[1].trim()
            val args = HashMap<String, Any>()
            if (q.isNotBlank()) args["query"] = q
            out.add(ParsedCommand("cancel_reminders", args, "Annuler les rappels", 0.93f))
        }
        val reminder = Regex("^(?:rappelle[- ]moi|rappel|souviens[- ]moi)\\s*(?:dans|de|que|de me)?\\s*" +
                "(\\d{1,4})\\s*(minutes?|min|mn|heures?|h)?\\s*(?:de |pour |d'|que |:)?\\s*(.*)$")
            .find(s)
        if (reminder != null) {
            val value = reminder.groupValues[1].toIntOrNull() ?: 0
            val unit = reminder.groupValues[2]
            val minutes = when {
                unit.startsWith("heur") || unit == "h" -> value * 60
                value > 0 -> value
                else -> 0
            }
            val what = reminder.groupValues[3].trim()
            if (minutes in 1..10080) {
                val args = HashMap<String, Any>()
                args["minutes"] = minutes
                if (what.isNotBlank()) args["text"] = what
                out.add(ParsedCommand("remind_in", args, "Poser un rappel", 0.92f))
            }
        }

        // ================================================================
        // v55 — réveil parlé, mode conduite, sauvegarde
        // ================================================================

        // ---- 33. réveil parlé ---------------------------------------------
        if (Regex("(reveille[- ]moi|reveil parle|reveil qui parle|reveille moi en parlant)")
                .containsMatchIn(s)
        ) {
            val hm = Regex("(\\d{1,2})\\s*h\\s*(\\d{1,2})?").find(s)
            val hour = hm?.groupValues?.get(1)?.toIntOrNull()
            if (hour != null && hour in 0..23) {
                val minute = hm?.groupValues?.get(2)?.toIntOrNull() ?: 0
                out.add(
                    ParsedCommand(
                        "spoken_alarm",
                        mapOf("hour" to hour, "minute" to minute),
                        "Réveil parlé à ${"%02d:%02d".format(hour, minute)}",
                        0.94f
                    )
                )
            }
        }

        // ---- 34. mode conduite --------------------------------------------
        if (Regex("^(mode conduite|je conduis|en voiture|mode voiture)").containsMatchIn(s)) {
            out.add(ParsedCommand("driving_mode", mapOf("on" to true), "Mode conduite", 0.9f))
        }
        if (Regex("^(arrete|quitte|stop|fin du) ?(le )?mode (conduite|voiture)").containsMatchIn(s)) {
            out.add(ParsedCommand("driving_mode", mapOf("on" to false), "Arrêter le mode conduite", 0.9f))
        }

        // ---- 35. sauvegarde des réglages ----------------------------------
        if (Regex("^(sauvegarde|exporte|fais une sauvegarde|backup)").containsMatchIn(s)) {
            out.add(ParsedCommand("export_settings", emptyMap(), "Sauvegarder les réglages", 0.9f))
        }

        // ---- 36. passerelle montre Gear S3 --------------------------------
        if (Regex("^(envoie|affiche|mets|connecte|active|lance).*(montre|gear s3)|^montre gear").containsMatchIn(s)) {
            out.add(ParsedCommand("send_watch_card", emptyMap(), "Envoyer la carte YANIS sur la montre", 0.92f))
        }

        // ---- 37. suivi Yanis Handisport (v91) -----------------------------
        val handisportDiscRe = Regex(
            "\\b(boccia|sarbacane|vortex|balle lestee|balle leste|javelot|developpe couche|jnah|" +
                "course fauteuil|50 ?m fauteuil|course marchee|50 ?m marche|course 50|course 100|100 ?m debout|" +
                "saut en longueur|saut longueur|cyclisme 200|cyclisme 2400|cyclisme 2 400|" +
                "tricycle 200|tricycle 2400|tricycle 2 400)\\b"
        )
        val hasDisc = handisportDiscRe.containsMatchIn(s)
        val hasHandisportWord = Regex("\\bhandisport\\b").containsMatchIn(s)

        // 37a. Annulation Handisport
        if (Regex("^(?:annule|supprime|efface|defais).*(?:handisport|(?:dernier|derniere)\\s+(?:resultat|performance|saisie|essai))").containsMatchIn(s) &&
            (hasHandisportWord || hasDisc || Regex("\\b(resultat|performance|essai|saisie)\\b").containsMatchIn(s))
        ) {
            out.add(ParsedCommand("handisport_undo", emptyMap(), "Annuler dernière saisie Handisport", 0.98f))
        }

        // 37b. Ouverture ciblée d'une fiche de sportif ou d'un onglet Handisport
        val openFiche = Regex(
            "^(?:ouvre|affiche|montre|va sur)\\s+(?:la |le |l')?(?:fiche|profil|suivi|dossier)" +
                "(?:\\s+handisport)?\\s+(?:de |d')([a-z0-9' -]+?)(?:\\s+(?:dans|sur)\\s+(?:yanis\\s+)?handisport)?$"
        ).find(s)
        if (openFiche != null) {
            val ath = openFiche.groupValues[1].trim()
            if (ath.isNotBlank()) {
                out.add(ParsedCommand("handisport_open", mapOf("athlete" to ath), "Ouvrir fiche Handisport de $ath", 0.98f))
            }
        } else if (hasHandisportWord && Regex("^(?:ouvre|affiche|va sur).*(?:saisie|plateau|impression|prepa|bilans?|collectif)").containsMatchIn(s)) {
            val view = when {
                s.contains("saisie") || s.contains("plateau") -> "saisie"
                s.contains("impression") -> "impression"
                s.contains("prepa") -> "prepa"
                s.contains("bilan") -> "bilans"
                s.contains("collectif") -> "collectif"
                else -> "home"
            }
            out.add(ParsedCommand("handisport_open", mapOf("view" to view), "Ouvrir Yanis Handisport ($view)", 0.98f))
        }

        // 37c. Génération d'une séance d'entraînement groupe en 5 étapes (+ pause goûter + illustrations)
        val isTrainingReq = (
            Regex("(?:fais|prepare|genere|cree|construis|organise)(?:[- ]moi)?\\s+(?:un |une |1 |l'|la |le |mon )?(?:entrainement|seance|fiche de seance)").containsMatchIn(s) &&
                (hasDisc || hasHandisportWord || Regex("\\b(\\d+\\s*jeunes?|jeunes|pause gouter|gouter|5 etapes|atelier)\\b").containsMatchIn(s))
            ) || Regex("\\b(?:entrainement|seance)\\s+(?:handisport\\s+)?pour\\s+\\d+\\s*jeunes?\\b").containsMatchIn(s)
        if (isTrainingReq) {
            val nb = Regex("(\\d{1,2})\\s*(?:jeunes?|sportifs?|enfants?|participants?|eleves?)").find(s)
                ?.groupValues?.get(1)?.toIntOrNull() ?: 5
            val discs = handisportDiscRe.findAll(s).map { it.value }.distinct().toList()
            val args = HashMap<String, Any>()
            args["nb_jeunes"] = nb.coerceIn(1, 20)
            if (discs.isNotEmpty()) args["disciplines"] = discs.joinToString(", ")
            args["raw_text"] = s
            out.add(ParsedCommand("handisport_training", args, "Séance Handisport 5 étapes ($nb jeunes)", 0.99f))
        }

        // 37d. Consultation de record / résultats / bilan Handisport
        val isHandisportQuery = !isTrainingReq && (hasDisc || hasHandisportWord) && Regex(
            "^(?:quel(?:le|s|les)?|combien|ou en est|donne[- ]moi|dis[- ]moi|montre[- ]moi|consulte|bilan|resume|record|meilleur|progression|resultats?|performances?)\\b" +
                "|\\b(quel est le record|meilleur score|meilleur temps|meilleur lancer|combien fait)\\b"
        ).containsMatchIn(s)
        if (isHandisportQuery) {
            val discMatch = handisportDiscRe.find(s)?.value.orEmpty()
            val athMatch = Regex("(?:record|resultats?|performances?|bilan|suivi|progression|score|temps)\\s+(?:handisport\\s+)?(?:de |d')([a-z][a-z' -]{1,28}?)(?:\\s+(?:au|a la|a l'|en|sur|dans)\\b|$)").find(s)?.groupValues?.get(1)
                ?: Regex("combien\\s+fait\\s+([a-z][a-z' -]{1,28}?)(?:\\s+(?:au|a la|a l'|en|sur|dans)\\b|$)").find(s)?.groupValues?.get(1)
                ?: Regex("ou\\s+en\\s+est\\s+([a-z][a-z' -]{1,28}?)(?:\\s+(?:au|a la|a l'|en|sur|dans)\\b|$)").find(s)?.groupValues?.get(1)
            val cleanAth = athMatch?.trim()?.takeUnless {
                it in setOf("groupe", "le groupe", "tout le monde", "tous", "equipe", "l'equipe")
            }.orEmpty()
            val args = HashMap<String, Any>()
            if (cleanAth.isNotBlank()) args["athlete"] = cleanAth
            if (discMatch.isNotBlank()) args["discipline"] = discMatch
            out.add(ParsedCommand("handisport_query", args, "Consulter Yanis Handisport", 0.98f))
        }

        // 37e. Enregistrement oral ou écrit d'un ou plusieurs essais dans Yanis Handisport
        val hasNumberValue = Regex("\\d").containsMatchIn(s)
        val isRecordReq = !isTrainingReq && !isHandisportQuery && hasNumberValue && (
            (hasDisc && (
                Regex("^(?:enregistre|note|notes|ajoute|saisis|rentre|inscris|mets|met|sauvegarde|handisport)\\b").containsMatchIn(s) ||
                    Regex("^(?:pour\\s+)?[a-z][a-z' -]{1,35}\\s+(?:au\\s+|a\\s+la\\s+|a\\s+l'|en\\s+|:)?(?:(?:lancers?|lances?)\\s+(?:de\\s+)?|(?:tirs?)\\s+(?:a\\s+la\\s+|de\\s+)?)?(?:boccia|sarbacane|vortex|balle|javelot|developpe|jnah|course|50|100|saut|cyclisme|tricycle)").containsMatchIn(s)
                )) ||
                (hasHandisportWord && Regex("^(?:enregistre|note|ajoute|saisis|rentre|inscris|resultat)\\b").containsMatchIn(s))
            )
        if (isRecordReq) {
            val discMatch = handisportDiscRe.find(s)?.value.orEmpty()
            val args = HashMap<String, Any>()
            if (discMatch.isNotBlank()) args["discipline"] = discMatch
            args["raw_text"] = s
            out.add(ParsedCommand("handisport_record", args, "Enregistrer performance Handisport", 0.98f))
        }

        // ---- 13. état -----------------------------------------------------
        if (Regex("(etat|status|combien de batterie|niveau de batterie|niveau batterie|batterie et heure|quelle heure|etat du telephone)")
                .containsMatchIn(s)
        ) {
            out.add(ParsedCommand("device_status", emptyMap(), "État de l'appareil", 0.8f))
        }

        // ---- 14. mémoire --------------------------------------------------
        val remember = Regex("^(?:retiens|souviens[- ]toi|note|memorise)(?: que| qu')?(.+)$").find(s)
        if (remember != null) {
            out.add(ParsedCommand("remember_preference", mapOf("raw" to remember.groupValues[1]), "Mémoriser", 0.8f))
        }

        return out
    }

    /** Détecte une intention de scénario (« je pars travailler »). */
    fun detectScenario(raw: String): String? {
        val s = normalize(raw)
        return when {
            Regex("(je pars|je vais|j'pars).*(travail|boulot|bureau|taf)").containsMatchIn(s) -> "work"
            Regex("(je vais|je veux|bonne nuit|aller).*(dormir|coucher|dodo)").containsMatchIn(s) ||
                    s.contains("bonne nuit") -> "sleep"
            Regex("(j'ai besoin de|je veux du|un peu de|besoin de).*(calme|silence|quietude|paix)").containsMatchIn(s) ||
                    s.contains("besoin de calme") -> "relax"
            Regex("(je veux|j'ai besoin de).*(concentrer|concentration|focus|bosser)").containsMatchIn(s) ||
                    s.contains("me concentrer") -> "focus"
            Regex("(lance|demarre|commence).*(soiree|soirée)|mode soiree|ambiance").containsMatchIn(s) -> "evening"
            else -> null
        }
    }

    /** Petites phrases de conversation gérées hors ligne (salutations…). */
    fun smallTalk(raw: String): String? {
        val s = normalize(raw)
        return when {
            Regex("^(bonjour|salut|hey|coucou|bonsoir)( yanis)?$").containsMatchIn(s) ->
                "Bonjour. Je vous écoute."
            Regex("^(ca va|comment vas[- ]tu|comment ca va)( yanis)?$").containsMatchIn(s) ->
                "Tous mes systèmes sont en ligne. Et vous ?"
            Regex("^(merci|merci beaucoup|thanks)( yanis)?$").containsMatchIn(s) ->
                "Avec plaisir."
            Regex("^(qui es[- ]tu|tu es qui|ton nom)").containsMatchIn(s) ->
                "Je suis YANIS, votre assistant sur ce téléphone."
            Regex("^(au revoir|a plus|bonne journee|bye)( yanis)?$").containsMatchIn(s) ->
                "À bientôt."
            // « Oui », « oui, fais-le », « vas-y », « d'accord »… : accepté si la
            // phrase reste courte, pour ne pas confondre avec une nouvelle demande.
            Regex("^(oui|ouais|vas[- ]y|fais[- ]le|d'accord|ok|confirme|je confirme)([\\s,.!].*)?$")
                .containsMatchIn(s) && s.length <= 40 ->
                "OUI"
            Regex("^(non|nan|annule|laisse tomber|pas maintenant|stop)([\\s,.!].*)?$")
                .containsMatchIn(s) && s.length <= 40 ->
                "NON"
            else -> null
        }
    }
}

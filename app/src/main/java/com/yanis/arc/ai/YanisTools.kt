package com.yanis.arc.ai

import org.json.JSONArray
import org.json.JSONObject

/**
 * Catalogue FERMÉ des actions que YANIS peut exécuter.
 *
 * Le modèle de langage ne reçoit que cette liste. Il ne peut donc pas
 * « inventer » une commande : s'il demande autre chose, [ToolBridge] répond
 * qu'elle n'existe pas. C'est la garantie qu'aucun code fourni par l'IA n'est
 * exécuté, et que seules des actions vérifiées et réversibles sont permises.
 */
data class ToolSpec(
    val name: String,
    val description: String,
    val properties: JSONObject,
    val required: List<String> = emptyList()
) {
    fun toJson(): JSONObject = JSONObject()
        .put("type", "function")
        .put(
            "function", JSONObject()
                .put("name", name)
                .put("description", description)
                .put("parameters", JSONObject()
                    .put("type", "object")
                    .put("properties", properties)
                    .put("required", JSONArray(required))
                )
        )
}

private fun str(desc: String): JSONObject =
    JSONObject().put("type", "string").put("description", desc)

private fun int(desc: String): JSONObject =
    JSONObject().put("type", "integer").put("description", desc)

private fun bool(desc: String): JSONObject =
    JSONObject().put("type", "boolean").put("description", desc)

private fun enum(values: List<String>, desc: String): JSONObject =
    JSONObject().put("type", "string").put("description", desc)
        .put("enum", JSONArray(values))

object YanisTools {

    const val SCENARIO_IDS = "focus,work,sleep,relax,evening"

    val all: List<ToolSpec> = listOf(
        ToolSpec(
            "open_app",
            "Ouvre exactement l'application demandée si elle est réellement installée sur le téléphone. " +
                    "Échoue honnêtement si elle est absente. Ne lance JAMAIS une autre application à sa place.",
            JSONObject().put(
                "app",
                str("Nom de l'application demandée (corrige les déformations vocales françaises comme « sous nos » -> « Suno »).")
            ),
            listOf("app")
        ),
        ToolSpec(
            "list_apps",
            "Liste les applications installées et lançables.",
            JSONObject()
        ),
        ToolSpec(
            "recent_apps",
            "Applications récemment utilisées (nécessite l'accès à l'usage).",
            JSONObject()
        ),
        ToolSpec(
            "go_home", "Revient à l'écran d'accueil.", JSONObject()
        ),
        ToolSpec(
            "close_window",
            "Ferme les panneaux de YANIS. Ne peut pas fermer les fenêtres des autres applications.",
            JSONObject()
        ),
        ToolSpec(
            "open_settings",
            "Ouvre un panneau de réglages Android.",
            JSONObject().put(
                "section",
                enum(
                    listOf("wifi", "bluetooth", "dnd", "display", "sound", "battery",
                        "apps", "notifications", "location", "home"),
                    "Section de réglages."
                )
            ),
            listOf("section")
        ),
        ToolSpec("wifi_panel", "Ouvre le panneau Wi-Fi / Internet officiel.", JSONObject()),
        ToolSpec(
            "bluetooth_panel", "Ouvre les réglages Bluetooth (bascule manuelle).",
            JSONObject().put("enable", bool("Souhait exprimé : true pour activer, false pour désactiver."))
        ),
        ToolSpec(
            "set_brightness", "Règle la luminosité à un pourcentage exact (1-100).",
            JSONObject().put("percent", int("Pourcentage cible entre 1 et 100.")),
            listOf("percent")
        ),
        ToolSpec(
            "adjust_brightness", "Augmente ou baisse la luminosité d'un certain nombre de points.",
            JSONObject().put("delta", int("Positif pour augmenter, négatif pour baisser (ex. -20).")),
            listOf("delta")
        ),
        ToolSpec(
            "set_volume", "Règle le volume multimédia à un pourcentage exact.",
            JSONObject().put("percent", int("Volume cible 0-100.")),
            listOf("percent")
        ),
        ToolSpec(
            "adjust_volume", "Monte ou baisse le volume multimédia.",
            JSONObject().put("delta", int("Positif pour monter, négatif pour baisser.")),
            listOf("delta")
        ),
        ToolSpec("mute", "Coupe le son multimédia.", JSONObject()),
        ToolSpec(
            "set_dnd", "Active ou désactive le mode Ne pas déranger.",
            JSONObject().put("enabled", bool("true pour activer.")),
            listOf("enabled")
        ),
        ToolSpec(
            "lock_device",
            "Verrouille l'écran et éteint l'affichage (nécessite l'accord administrateur).",
            JSONObject()
        ),
        ToolSpec(
            "torch", "Allume ou éteint la lampe torche.",
            JSONObject().put("on", bool("true pour allumer.")),
            listOf("on")
        ),
        ToolSpec(
            "media",
            "Contrôle le lecteur multimédia actif (Spotify, YouTube Music…).",
            JSONObject().put(
                "action",
                enum(listOf("play", "pause", "next", "previous", "stop"), "Commande de transport.")
            ),
            listOf("action")
        ),
        ToolSpec(
            "set_alarm", "Programme un réveil.",
            JSONObject()
                .put("hour", int("Heure 0-23."))
                .put("minute", int("Minute 0-59.")),
            listOf("hour", "minute")
        ),
        ToolSpec(
            "open_url", "Ouvre une adresse web dans le navigateur.",
            JSONObject().put("url", str("Adresse complète.")),
            listOf("url")
        ),
        ToolSpec(
            "web_search",
            "Ouvre le navigateur sur une recherche Google uniquement si l'utilisateur demande d'ouvrir la page à l'écran.",
            JSONObject().put("query", str("Requête de recherche.")),
            listOf("query")
        ),
        ToolSpec(
            "get_weather",
            "Récupère la vraie météo en direct et les prévisions à 3 jours (position actuelle / Le Tampon si city est vide, ou n'importe quelle ville).",
            JSONObject().put("city", str("Ville demandée (ex. « Saint-Pierre », « Paris »), ou vide pour la position actuelle."))
        ),
        ToolSpec(
            "live_web_answer",
            "Consulte Internet en direct (pages Web et actualités francophones) pour répondre à voix haute : programme cinéma, actualités du jour, horaires, résultats sportifs, informations récentes.",
            JSONObject().put("query", str("Requête précise à chercher en direct sur le Web (ex. « programme cinéma Le Tampon Saint-Pierre »).")),
            listOf("query")
        ),
        ToolSpec(
            "device_status",
            "Donne l'heure, la batterie, le volume, la luminosité et l'état Ne pas déranger.",
            JSONObject()
        ),
        ToolSpec(
            "set_timer",
            "Programme un minuteur réel, annulable, avec temps restant consultable.",
            JSONObject().put("minutes", int("Durée en minutes (1 à 1440)."))
                .put("label", str("À quoi sert ce minuteur, ex. « pâtes ».")),
            listOf("minutes")
        ),
        ToolSpec(
            "cancel_timer", "Annule le minuteur en cours.", JSONObject()
        ),
        ToolSpec(
            "timer_status", "Indique le temps restant du minuteur.", JSONObject()
        ),
        ToolSpec(
            "start_stopwatch", "Lance un chronomètre.", JSONObject()
        ),
        ToolSpec(
            "stop_stopwatch", "Arrête le chronomètre et donne la durée mesurée.", JSONObject()
        ),
        ToolSpec(
            "stopwatch_status", "Donne le temps écoulé du chronomètre.", JSONObject()
        ),
        ToolSpec(
            "navigate_to",
            "Ouvre un itinéraire vers une destination dans l'application de navigation.",
            JSONObject().put("destination", str("Destination, ex. « Saint-Pierre ».")),
            listOf("destination")
        ),
        ToolSpec(
            "dial",
            "Ouvre le composeur avec un numéro ou un contact. N'appelle jamais sans le geste de l'utilisateur.",
            JSONObject().put("target", str("Nom du contact ou numéro.")),
            listOf("target")
        ),
        ToolSpec(
            "compose_sms",
            "Prépare un message écrit pour un contact. N'envoie jamais automatiquement.",
            JSONObject().put("target", str("Nom du contact ou numéro."))
                .put("text", str("Texte exact du message.")),
            listOf("target", "text")
        ),
        ToolSpec(
            "camera_photo", "Ouvre l'appareil photo.", JSONObject()
        ),
        ToolSpec(
            "camera_video", "Ouvre la caméra vidéo.", JSONObject()
        ),
        ToolSpec(
            "calendar_next",
            "Lit les prochains rendez-vous de l'agenda (nécessite l'autorisation Calendrier).",
            JSONObject().put("days", int("Fenêtre en jours (1 à 60)."))
        ),
        ToolSpec(
            "play_search",
            "Ouvre Spotify, YouTube Music ou Deezer sur la recherche d'un titre précis. " +
                    "Ne peut pas lancer la lecture : l'utilisateur touche le résultat.",
            JSONObject().put("query", str("Titre, artiste ou album.")),
            listOf("query")
        ),
        ToolSpec(
            "read_notifications",
            "Lit à voix haute les notifications en attente (accès aux notifications requis).",
            JSONObject().put("app", str("Limiter à une application, ex. « whatsapp »."))
                .put("limit", int("Nombre maximum de notifications lues (1 à 8)."))
        ),
        ToolSpec(
            "clear_notifications",
            "Efface les notifications effaçables du téléphone.",
            JSONObject().put("app", str("Effacer seulement celles d'une application."))
        ),
        ToolSpec(
            "reply_notification",
            "Répond directement à une notification de messagerie (réponse directe Android). " +
                    "Échoue honnêtement si l'application ne propose pas de réponse rapide.",
            JSONObject().put("who", str("Nom du contact ou de l'application."))
                .put("text", str("Texte de la réponse.")),
            listOf("who", "text")
        ),
        ToolSpec(
            "notif_filter",
            "Limite la surveillance des notifications à certaines applications (vide = toutes).",
            JSONObject().put("app", str("Application à surveiller, ou chaîne vide pour tout."))
        ),
        ToolSpec(
            "add_routine",
            "Crée une routine automatique : un déclencheur (chargeur, nuit, casque, heure) " +
                    "plus un scénario existant. L'utilisateur en assume la confirmation.",
            JSONObject().put(
                "trigger",
                enum(listOf("charger", "nuit", "casque", "heure"), "Déclencheur.")
            ).put(
                "scenario",
                enum(listOf("focus", "work", "sleep", "relax", "evening"), "Scénario à jouer.")
            ).put("hour", int("Heure (0-23), si le déclencheur est « heure »."))
                .put("minute", int("Minute (0-59), si le déclencheur est « heure ».")),
            listOf("trigger", "scenario")
        ),
        ToolSpec(
            "list_routines", "Liste les routines automatiques enregistrées.", JSONObject()
        ),
        ToolSpec(
            "routine_status", "Donne le nombre de routines et leur dernier déclenchement.", JSONObject()
        ),
        ToolSpec(
            "remove_routine",
            "Supprime une routine (par déclencheur ou par scénario).",
            JSONObject().put("query", str("Déclencheur ou scénario, ex. « chargeur ».")),
            listOf("query")
        ),
        ToolSpec(
            "journal_today",
            "Relit le journal des actions réellement exécutées aujourd'hui, échecs compris.",
            JSONObject()
        ),
        ToolSpec(
            "undo_last",
            "Annule la dernière modification de luminosité, de volume ou de Ne pas déranger.",
            JSONObject()
        ),
        ToolSpec(
            "add_note", "Enregistre une note libre sur le téléphone.",
            JSONObject().put("text", str("Texte exact de la note.")),
            listOf("text")
        ),
        ToolSpec("list_notes", "Relit les dernières notes.", JSONObject()),
        ToolSpec(
            "remind_in", "Pose un rappel qui deviendra une notification sonore.",
            JSONObject().put("minutes", int("Délai en minutes (1 à 10080)."))
                .put("text", str("Ce qu'il faut rappeler.")),
            listOf("minutes")
        ),
        ToolSpec("list_reminders", "Liste les rappels en attente.", JSONObject()),
        ToolSpec(
            "cancel_reminders",
            "Annule les rappels ou réveils parlés en attente (tous si query est vide, sinon ceux qui correspondent).",
            JSONObject().put("query", str("Mot ou heure du rappel à annuler (facultatif)."))
        ),
        ToolSpec(
            "spoken_alarm",
            "Programme un réveil PARLÉ : notification et phrase prononcée à l'heure dite.",
            JSONObject().put("hour", int("Heure (0-23).")).put("minute", int("Minute (0-59).")),
            listOf("hour", "minute")
        ),
        ToolSpec(
            "driving_mode",
            "Passe en mode conduite (volume haut, luminosité maximale, notifications permises).",
            JSONObject().put("on", bool("true pour activer, false pour arrêter.")),
            listOf("on")
        ),
        ToolSpec(
            "export_settings",
            "Prépare une sauvegarde des réglages, sans aucune clé d'API.",
            JSONObject()
        ),
        ToolSpec(
            "send_watch_card",
            "Envoie sur la montre Samsung Gear S3 une carte interactive avec bouton « Parler à YANIS ».",
            JSONObject()
        ),
        ToolSpec(
            "remember_preference",
            "Mémorise une préférence durable de l'utilisateur, uniquement si elle a été énoncée.",
            JSONObject()
                .put("key", str("Sujet court, ex. « musique »."))
                .put("value", str("Préférence, ex. « Spotify ».")),
            listOf("key", "value")
        ),
        ToolSpec(
            "recall_preferences", "Relit les préférences mémorisées.", JSONObject()
        ),
        ToolSpec(
            "explain_limitation",
            "Explique une limite technique Android sans inventer.",
            JSONObject().put("topic", str("Sujet : wifi, bluetooth, fermer_app, arret_telephone, accessibilite, mot_activation, ecran_verrouillage.")),
            listOf("topic")
        ),
        ToolSpec(
            "handisport_record",
            "Enregistre un ou plusieurs essais dans Yanis Handisport pour un sportif et une discipline exacte. Les points de tous les tirs ou séries de sarbacane sont additionnés ; une valeur unique est un total déjà calculé. Développé couché JNAH : charge kg + note /4.",
            JSONObject()
                .put("athlete", str("Prénom et/ou nom du sportif (ex. « Léa », « Hugo Rivière »)."))
                .put("discipline", str("Discipline Handisport : boccia, sarbacane, developpeCouche, vortex, balleLestee, javelotFusee, courseFauteuil50, courseMarchee50, course100, sautLongueur, cyclisme200, cyclisme2400, tricycle200, tricycle2400."))
                .put("values", str("Valeurs des essais séparées par des espaces ou points-virgules (ex. « 14.5 15.2 14.8 »)."))
                .put("dc_charge_kg", str("Charge soulevée en kg uniquement pour le Développé couché JNAH (ex. « 28 »)."))
                .put("dc_note", str("Note technique sur 4 uniquement pour le Développé couché JNAH (ex. « 3.5 »)."))
                .put("poids_kg", str("Poids de corps en kg si précisé pour le Développé couché JNAH."))
                .put("lieu", str("Lieu de la séance si précisé."))
                .put("type", str("Type : Entraînement, Test, Compétition ou JNAH."))
                .put("comment", str("Observation éventuelle."))
                .put("raw_text", str("Phrase complète de l'utilisateur.")),
            listOf("raw_text")
        ),
        ToolSpec(
            "handisport_query",
            "Consulte les fiches, records personnels, moyennes et progression dans Yanis Handisport (pour un sportif, une discipline ou le groupe entier).",
            JSONObject()
                .put("athlete", str("Nom ou prénom du sportif (vide pour un bilan global du groupe)."))
                .put("discipline", str("Discipline Handisport éventuelle (ex. « vortex », « sarbacane », « boccia »)."))
        ),
        ToolSpec(
            "handisport_training",
            "Génère dans Yanis Handisport une fiche d'entraînement groupe illustrée en 5 étapes (1. Échauffement, 2. Atelier 1, 3. Pause goûter & hydratation, 4. Atelier 2 rotation, 5. Fin de séance) avec schémas d'exercices et ouvre l'aperçu prêt à imprimer ou envoyer sur ordinateur.",
            JSONObject()
                .put("nb_jeunes", int("Nombre de jeunes prévu pour la séance (ex. 5)."))
                .put("disciplines", str("Deux disciplines souhaitées pour les ateliers 1 et 2, séparées par une virgule (ex. « boccia, sarbacane »)."))
                .put("raw_text", str("Demande complète incluant éventuellement les prénoms des jeunes.")),
            listOf("raw_text")
        ),
        ToolSpec(
            "handisport_open",
            "Ouvre l'application Yanis Handisport directement sur l'accueil, la fiche d'un sportif ou un onglet (saisie, prepa, impression, sportifs, collectif, bilans, parametres).",
            JSONObject()
                .put("athlete", str("Prénom ou nom du sportif dont il faut ouvrir la fiche (facultatif)."))
                .put("view", str("Onglet cible : home, saisie, prepa, impression, sportifs, collectif, bilans, parametres."))
        ),
        ToolSpec(
            "handisport_undo",
            "Annule le dernier résultat enregistré via YANIS dans Yanis Handisport.",
            JSONObject()
        )
        ,
        ToolSpec("sport_status", "Où en est l'appli de sport Yanis Fitness : séance du jour, bilan, pesée. Lecture seule.", JSONObject()),
        ToolSpec("sport_do", "Pilote l'appli de sport Yanis Fitness : start (lance la séance), open (ouvre page), say (transmet text, les mots exacts de l'utilisateur), postpone (reporte la séance : days_from_today, hour, minute), quiet (plus de rappel sport aujourd'hui).",
            JSONObject().put("action", enum(listOf("start", "open", "say", "postpone", "quiet"), "Action."))
                .put("days_from_today", JSONObject().put("type", "integer").put("description", "0 aujourd'hui, 1 demain.")).put("hour", JSONObject().put("type", "integer").put("description", "Heure.")).put("minute", JSONObject().put("type", "integer").put("description", "Minute."))
                .put("page", str("Page à ouvrir, pour open.")).put("text", str("Phrase exacte, pour say.")), listOf("action")),
        ToolSpec("sport_coach", "Coach de Yanis Fitness : read (progrès, bilan, objectif, programme, échéances ; what = sujet), set (série faite : reps, weight, feel), keep (garde l'ancienne charge), light (allège aujourd'hui), undo (annule le dernier changement), build (commence la construction sans attendre).",
            JSONObject().put("action", enum(listOf("read", "set", "keep", "light", "undo", "build"), "Action.")).put("what", str("Objectif, programme, échéances, semaine, ajouts, muscle, bilan ou séance."))
                .put("reps", int("Répétitions dites.")).put("weight", JSONObject().put("type", "number").put("description", "Charge en kilos, si dite.")).put("feel", str("facile, juste ou dur, si dit.")), listOf("action")),
        ToolSpec("meal_plan", "Fiche de repas prévue par l'appli de sport, avec les quantités.",
            JSONObject().put("day", enum(listOf("today", "tomorrow"), "Jour."))),
        ToolSpec("agenda_free", "Agenda d'un jour avec les créneaux libres.",
            JSONObject().put("day_offset", int("0 aujourd'hui, 1 demain, jusqu'à 7."))),
        ToolSpec("leave_by", "Heure de départ pour le prochain rendez-vous qui a un lieu. Estimation sans trafic, dis-le.",
            JSONObject().put("query", str("Titre du rendez-vous, facultatif."))),
        ToolSpec("mode_do", "Modes : work (travail), car (voiture), quiet (discret : plus rien à voix haute de soi-même), off (normal), here (l'utilisateur vient d'arriver : ce qui l'attend).",
            JSONObject().put("action", enum(listOf("work", "car", "quiet", "off", "here"), "Mode.")), listOf("action")),
        ToolSpec("alert_do", "Messages reçus et promesses : read (lit le dernier message, seulement si l'utilisateur le demande), pending (ce qui attend une réponse, promesses), done (réglé, pour who), mute (coupe ; scope who, app, day ou relances), unmute (scope relances).",
            JSONObject().put("action", enum(listOf("read", "pending", "done", "mute", "unmute"), "Action."))
                .put("scope", enum(listOf("who", "app", "day", "relances"), "Avec mute ou unmute.")).put("who", str("Nom, avec done.")), listOf("action")),
        ToolSpec("ask_claude", "Confie à Claude (dans Termux) une recherche longue ou une rédaction (ask), ou une question sur le code de YANIS, en lecture seule (code) ; la réponse arrive plus tard. page : comparatif en tableau gardé sur le téléphone. create : page créée à partir de ses idées notées. follow (suite), result (sa réponse), detail, save, check.",
            JSONObject().put("action", enum(listOf("ask", "page", "create", "code", "follow", "result", "detail", "save", "check"), "Action.")).put("question", str("La demande complète, pour ask, page, create, code et follow.")), listOf("action")),
        ToolSpec("life_do", "Mémoire datée de sa vie : add (text, days_ago), find (text = sujet ; agenda passé et promesses compris).",
            JSONObject().put("action", enum(listOf("add", "find"), "Action.")).put("text", str("Fait ou sujet.")).put("days_ago", JSONObject().put("type", "integer").put("description", "Il y a combien de jours.")), listOf("action", "text")),
        ToolSpec("place_do", "find_car : où la voiture est garée.", JSONObject().put("action", enum(listOf("find_car"), "Action.")), listOf("action")),
        ToolSpec("gesture_do", "Gestes appris dans les applis : run (name), list.", JSONObject().put("action", enum(listOf("run", "list"), "Action.")).put("name", str("Nom du geste.")), listOf("action")),
        ToolSpec("page_do", "Pages comparatives gardées sur le téléphone : open (which : sujet, vide pour la dernière), next, previous, list, read, prices et book (which : choix ; ouvre le site, ne réserve rien), close.",
            JSONObject().put("action", enum(listOf("open", "next", "previous", "list", "read", "prices", "book", "close"), "Action.")).put("which", str("Page ou choix cité.")), listOf("action")),
        ToolSpec("project_do", "Projet d'appli en cours à l'atelier : status (où il en est), show, hide (écran du projet).",
            JSONObject().put("action", enum(listOf("status", "show", "hide"), "Action.")), listOf("action")),
        ToolSpec("task_do", "Tâches de fond, lecture ou recherche seulement : start (title, what, query), status, result, cancel, clear.",
            JSONObject().put("action", enum(listOf("start", "status", "result", "cancel", "clear"), "Action."))
                .put("title", str("Nom court de la tâche."))
                .put("what", enum(listOf("web_search", "agenda_free", "meal_plan", "leave_by", "sport_status", "morning_brief", "messages_pending", "next_events"), "Quoi lancer, avec start."))
                .put("query", str("Recherche, avec web_search.")).put("day_offset", int("0 à 7, avec agenda_free.")), listOf("action")),
        ToolSpec("morning_brief", "Briefing du jour : date, météo, agenda, rappels, batterie.", JSONObject())
    )

    fun schemaJson(): JSONArray {
        val arr = JSONArray()
        all.forEach { arr.put(it.toJson()) }
        return arr
    }

    /**
     * v83 — Sélection légère des outils pertinents pour la phrase de l'utilisateur.
     *
     * Envoyer les 36 schémas d'outils (~4 000 jetons) sur une simple question de
     * culture générale dépassait le plafond gratuit Groq (6 000 TPM) ou provoquait
     * `tool_use_failed` / `No endpoints support tool use` sur les modèles gratuits.
     * Si aucun mot d'action appareil n'est détecté, on renvoie `null` (0 jeton d'outil).
     */
    fun relevantSchemaJson(userText: String): JSONArray? {
        val norm = java.text.Normalizer.normalize(userText, java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .lowercase(java.util.Locale.FRENCH)

        val names = LinkedHashSet<String>()

        if (Regex("\\b(ouvre|ouvrir|lance|lancer|demarre|demarrer|appli|application|apps?|accueil|ferme|reviens|retourne)\\b").containsMatchIn(norm)) {
            names.addAll(listOf("open_app", "list_apps", "recent_apps", "go_home", "close_window"))
        }
        if (Regex("\\b(reglage|reglages|parametre|parametres|wifi|wi-fi|bluetooth|luminosite|volume|son|muet|silence|deranger|lampe|torche|verrouille|eteins l'ecran|conduite|annule)\\b").containsMatchIn(norm)) {
            names.addAll(listOf(
                "open_settings", "wifi_panel", "bluetooth_panel",
                "set_brightness", "adjust_brightness", "set_volume", "adjust_volume",
                "mute", "set_dnd", "lock_device", "torch", "driving_mode", "undo_last", "explain_limitation"
            ))
        }
        if (Regex("\\b(musique|spotify|deezer|youtube music|joue|mets |lecture|pause|suivant|precedent|stop)\\b").containsMatchIn(norm)) {
            names.addAll(listOf("media", "play_search", "open_app"))
        }
        if (Regex("\\b(alarme|reveil|minuteur|timer|compte a rebours|chrono|chronometre|rappel|rappelle)\\b").containsMatchIn(norm)) {
            names.addAll(listOf(
                "set_alarm", "spoken_alarm", "set_timer", "cancel_timer", "timer_status",
                "start_stopwatch", "stop_stopwatch", "stopwatch_status",
                "remind_in", "list_reminders", "cancel_reminders"
            ))
        }
        if (Regex("\\b(appelle|appeler|telephone|telephoner|sms|message|whatsapp|itineraire|emmene|navigation|gps|waze|maps|photo|video|camera|agenda|calendrier|rendez-vous)\\b").containsMatchIn(norm)) {
            names.addAll(listOf("dial", "compose_sms", "navigate_to", "camera_photo", "camera_video", "calendar_next", "open_app"))
        }
        if (Regex("\\b(notif|notifications|reponds|surveille)\\b").containsMatchIn(norm)) {
            names.addAll(listOf("read_notifications", "clear_notifications", "reply_notification", "notif_filter"))
        }
        if (Regex("\\b(meteo|quel temps|temps fait|il fait combien|temperature|pleuvoir|pluie|orage|vent|cyclone|previsions?|soleil|nuage)\\b").containsMatchIn(norm)) {
            names.add("get_weather")
        }
        if (Regex("\\b(cinema|cinemas|film|films|affiche|seance|seances|programme|horaire|horaires|actualite|actualites|actu|actus|nouvelles|infos|match|score|resultat|resultats|gagne|prix|tarif|president|ministre|maire|pharmacie|ouvert|ouverte|aujourd'hui|ce soir|cette semaine|2025|2026|recent|recente|dernier|derniere)\\b").containsMatchIn(norm)) {
            names.addAll(listOf("live_web_answer", "web_search"))
        }
        if (Regex("\\b(note|notes|routine|routines|journal|sauvegarde|montre|gear|souviens|retiens|preference|concentre|dormir|travailler|soiree|calme|batterie|heure|cherche|recherche|google|site |url |http)\\b").containsMatchIn(norm)) {
            names.addAll(listOf(
                "add_note", "list_notes", "add_routine", "list_routines", "routine_status", "remove_routine",
                "journal_today", "export_settings", "send_watch_card",
                "remember_preference", "recall_preferences",
                "device_status", "live_web_answer", "web_search", "open_url"
            ))
        }

        if (Regex("\\b(handisport|boccia|sarbacane|vortex|balle lestee|javelot|developpe couche|jnah|fauteuil|course marchee|saut en longueur|cyclisme|tricycle|pause gouter|atelier|jeunes|sportif|sportifs|essai|essais|fiche de |entrainement)\\b").containsMatchIn(norm)) {
            names.addAll(listOf(
                "handisport_record", "handisport_query", "handisport_training",
                "handisport_open", "handisport_undo"
            ))
        }

        // Nouveautés partagées avec Gemini : quelques schémas courts, seulement si la phrase en parle (quota Groq).
        if (Regex("\\b(sport|seance|entrainement|muscu|fitness|exercice|serie|repetitions|pesee|fatigue|programme sportif|coach|bilan|biceps|triceps|pectoraux|epaules|dos|abdos)\\b").containsMatchIn(norm))
            names.addAll(listOf("sport_status", "sport_do", "sport_coach"))
        if (Regex("\\b(repas|manger|mange|recette|courses|diner|dejeuner|petit[- ]dejeuner|calories)\\b").containsMatchIn(norm)) names.add("meal_plan")
        if (Regex("\\b(creneau|creneaux|dispo|disponible|libre|agenda|planning|emploi du temps|ce soir|et si)\\b").containsMatchIn(norm)) names.add("agenda_free")
        if (Regex("\\b(partir|depart|je pars)\\b").containsMatchIn(norm)) names.add("leave_by")
        if (Regex("\\b(mode|voiture|discret|du monde|au travail|au boulot|je suis la|rentre|de retour)\\b").containsMatchIn(norm)) names.add("mode_do")
        if (Regex("\\b(messages?|promis|promesses?|attend|attendent|relance|relances|relancer|avertis|previens|alertes?|c'est regle)\\b").containsMatchIn(norm))
            names.addAll(listOf("alert_do", "reply_notification"))
        if (Regex("\\b(claude|termux)\\b").containsMatchIn(norm)) names.add("ask_claude")
        if (Regex("\\bpages?\\b").containsMatchIn(norm)) names.addAll(listOf("page_do", "ask_claude"))
        if (Regex("\\b(c'etait quand|dernier|derniere|promis|souvenir|retiens)\\b").containsMatchIn(norm)) names.add("life_do")
        if (Regex("\\b(gestes?|habituelle?)\\b").containsMatchIn(norm)) names.add("gesture_do")
        if (Regex("\\b(garee?|ma voiture)\\b").containsMatchIn(norm)) names.add("place_do")
        if (Regex("\\b(projets?|atelier)\\b").containsMatchIn(norm)) names.add("project_do")
        if (Regex("\\b(taches?|arriere[- ]plan|en meme temps|pendant ce temps|ou en es)\\b").containsMatchIn(norm)) names.add("task_do")
        if (Regex("\\b(briefing|quoi de neuf|ma journee)\\b").containsMatchIn(norm)) names.add("morning_brief")

        if (names.isEmpty()) return null
        val arr = JSONArray()
        for (spec in all) {
            if (spec.name in names) arr.put(spec.toJson())
        }
        return if (arr.length() > 0) arr else null
    }

    fun exists(name: String): Boolean = all.any { it.name == name }

    /** Texte lisible des capacités, affiché dans l'écran de réglages. */
    fun summary(): String = all.joinToString("\n") { "• ${it.name} — ${it.description}" }
}

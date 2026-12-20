#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Banc d'essai du parseur français de YANIS.

Les expressions régulières ci-dessous sont COPIÉES À L'IDENTIQUE de
app/src/main/java/com/yanis/arc/brain/FrenchNlu.kt. Ce script ne remplace pas
un test instrumenté, mais il vérifie la sémantique réelle des motifs sur un
corpus de phrases françaises : c'est là que se cachent les erreurs
(découpage des mots, accents, ordre des règles).

Usage : python3 tools/test_nlu.py
"""
import re
import unicodedata

# ---------------------------------------------------------------- normalisation

def normalize(s: str) -> str:
    # Idem FrenchNlu.normalize : NFD, suppression des marques, minuscules,
    # apostrophes typographiques, espaces compactés.
    s = unicodedata.normalize("NFD", s)
    s = re.sub(r"\p{Mn}+", "", s) if False else re.sub(r"[\u0300-\u036f]", "", s)
    s = s.lower().replace("\u2019", "'")
    return re.sub(r"\s+", " ", s).strip()


STRIP = [
    r"^(dis|hey|hé|eh|coucou)\s+",
    r"^(yanis|yannis|yani)[\s,]+",
    r"^(s'il te plait|stp|s'il vous plait)\s+",
    r"^(peux[- ]tu|pouvez[- ]vous|est[- ]ce que tu peux|tu peux|pourrais[- ]tu)\s+",
    r"^(je veux que tu|je voudrais que tu|il faut que tu)\s+",
    r"^(merci de|merci d')\s*",
]


def strip_wake_word(s: str) -> str:
    s = re.sub(r"[?!.]+$", "", s).strip()
    for p in STRIP:
        s = re.sub(p, "", s)
    return s.strip()


# ---------------------------------------------------------------- règles

OPEN_PATTERNS = [
    r"^(?:ouvre|ouvrir|lance|lancer|demarre|demarrer|execute|executer|start)(?:[- ]moi)?\s+(?:l'?application\s+|l'?appli\s+|app\s+|le logiciel\s+)?(.+)$",
    r"^(?:met|mets|mettre)\s+(?:l'?application\s+|l'?appli\s+)?(.+?)\s+(?:en marche|en route)$",
    r"^(?:je veux|je voudrais|j'aimerais)\s+(?:ouvrir|lancer|voir)\s+(?:l'?application\s+|l'?appli\s+)?(.+)$",
    r"^(?:va sur|vas sur|va dans|affiche)\s+(?:l'?application\s+|l'?appli\s+)?(.+)$",
]

KNOWN_MULTIWORD_APP = re.compile(
    r"\b(youtube music|yt music|samsung music|apple music|amazon music"
    r"|google photos|google agenda|samsung notes|prime video|appareil photo|yanis handisport|suivi handisport)\b"
)

BARE_SYSTEM_CMD = re.compile(
    r"^(?:un |une |1 |mon |ma |mes |les |la |le |l')?(?:applications?|applis?|apps?|parametres?|reglages?"
    r"|luminosite|volume|wifis?|wi-fi|bluetooth|ne pas deranger|deranger"
    r"|lampe|torche|ecran|alarmes?|reveil|notifications?|batterie"
    r"|localisation|musique|lecture|panneau|chronos?|chronometres?"
    r"|minuteurs?|timer|compte a rebours|itineraire|navigation)\b"
)

SPLITTER = re.compile(
    r"\s+et\s+(?=(?:ouvre|lance|demarre|mets|baisse|augmente|monte|coupe|active|desactive|eteins|allume|verrouille|retourne|reviens|affiche|liste|programme|ferme|met))"
    r"|\s+puis\s+|\s*;\s*|\s+ensuite\s+"
)


def split_commands(text: str):
    return [p.strip() for p in SPLITTER.split(text) if p.strip()]


def parse(raw: str):
    """Renvoie la commande prioritaire, comme parseSingle (meilleur score)."""
    found = []
    for chunk in split_commands(strip_wake_word(normalize(raw))):
        found.append(parse_one(chunk))
    return [f for f in found if f]


HANDISPORT_DISC_RE = re.compile(
    r"\b(boccia|sarbacane|vortex|balle lestee|balle leste|javelot|developpe couche|jnah|"
    r"course fauteuil|50 ?m fauteuil|course marchee|50 ?m marche|course 50|course 100|100 ?m debout|"
    r"saut en longueur|saut longueur|cyclisme 200|cyclisme 2400|cyclisme 2 400|"
    r"tricycle 200|tricycle 2400|tricycle 2 400)\b"
)


def parse_one(s: str):
    # v91 — Yanis Handisport (priorité 0.98 / 0.99 dans FrenchNlu.kt)
    has_disc = bool(HANDISPORT_DISC_RE.search(s))
    has_hs = bool(re.search(r"\bhandisport\b", s))

    if re.search(r"^(?:annule|supprime|efface|defais).*(?:handisport|(?:dernier|derniere)\s+(?:resultat|performance|saisie|essai))", s) and (
        has_hs or has_disc or re.search(r"\b(resultat|performance|essai|saisie)\b", s)
    ):
        return ("handisport_undo", {})

    m_fiche = re.search(
        r"^(?:ouvre|affiche|montre|va sur)\s+(?:la |le |l')?(?:fiche|profil|suivi|dossier)"
        r"(?:\s+handisport)?\s+(?:de |d')([a-z0-9' -]+?)(?:\s+(?:dans|sur)\s+(?:yanis\s+)?handisport)?$",
        s,
    )
    if m_fiche and m_fiche.group(1).strip():
        return ("handisport_open", {"athlete": m_fiche.group(1).strip()})
    if has_hs and re.search(r"^(?:ouvre|affiche|va sur).*(?:saisie|plateau|impression|prepa|bilans?|collectif)", s):
        return ("handisport_open", {"view": "saisie"})

    is_training = (
        re.search(r"(?:fais|prepare|genere|cree|construis|organise)(?:[- ]moi)?\s+(?:un |une |1 |l'|la |le |mon )?(?:entrainement|seance|fiche de seance)", s)
        and (has_disc or has_hs or re.search(r"\b(\d+\s*jeunes?|jeunes|pause gouter|gouter|5 etapes|atelier)\b", s))
    ) or bool(re.search(r"\b(?:entrainement|seance)\s+(?:handisport\s+)?pour\s+\d+\s*jeunes?\b", s))
    if is_training:
        m_nb = re.search(r"(\d{1,2})\s*(?:jeunes?|sportifs?|enfants?|participants?|eleves?)", s)
        nb = int(m_nb.group(1)) if m_nb else 5
        return ("handisport_training", {"nb_jeunes": nb, "raw_text": s})

    is_query = (not is_training) and (has_disc or has_hs) and bool(
        re.search(
            r"^(?:quel(?:le|s|les)?|combien|ou en est|donne[- ]moi|dis[- ]moi|montre[- ]moi|consulte|bilan|resume|record|meilleur|progression|resultats?|performances?)\b"
            r"|\b(quel est le record|meilleur score|meilleur temps|meilleur lancer|combien fait)\b",
            s,
        )
    )
    if is_query:
        return ("handisport_query", {})

    has_num = bool(re.search(r"\d", s))
    is_rec = (not is_training) and (not is_query) and has_num and (
        (has_disc and (
            re.search(r"^(?:enregistre|note|notes|ajoute|saisis|rentre|inscris|mets|met|sauvegarde|handisport)\b", s)
            or re.search(r"^(?:pour\s+)?[a-z][a-z' -]{1,35}\s+(?:au\s+|a\s+la\s+|a\s+l'|en\s+|:)?(?:(?:lancers?|lances?)\s+(?:de\s+)?|(?:tirs?)\s+(?:a\s+la\s+|de\s+)?)?(?:boccia|sarbacane|vortex|balle|javelot|developpe|jnah|course|50|100|saut|cyclisme|tricycle)", s)
        ))
        or (has_hs and re.search(r"^(?:enregistre|note|ajoute|saisis|rentre|inscris|resultat)\b", s))
    )
    if is_rec:
        return ("handisport_record", {"raw_text": s})

    # 1. ouvrir une application
    for p in OPEN_PATTERNS:
        m = re.search(p, s)
        if m:
            app = m.group(1)
            app = re.sub(r"\b(s'il te plait|stp|pour moi|maintenant|tout de suite)\b", "", app).strip()
            if app and (KNOWN_MULTIWORD_APP.search(app) or not BARE_SYSTEM_CMD.search(app)):
                return ("open_app", {"app": app})

    # 2. accueil / fermeture
    if re.search(r"(retourne|reviens|va|retour|remets|ramene).*(accueil|ecran d'accueil|home)", s) \
            or s in ("accueil", "home"):
        return ("go_home", {})
    if re.search(r"(ferme|fermer|masque|cache)\s+(cette\s+)?(fenetre|panneau|menu|interface|ecran)", s):
        return ("close_window", {})
    if re.search(r"(reviens|retourne).*(interface|yanis|toi)", s):
        return ("close_window", {})

    # 3. luminosité
    if "luminosite" in s or "brillance" in s:
        pct = first_number(s)
        if re.search(r"(maximum|max|a fond|au plus fort|pleine)", s):
            return ("set_brightness", {"percent": 100})
        if re.search(r"(minimum|au plus bas|au minimum)", s):
            return ("set_brightness", {"percent": 5})
        if re.search(r"(baisse|baisser|reduis|reduire|diminue|moins|descend)", s):
            return ("adjust_brightness", {"delta": -(pct or 20)})
        if re.search(r"(augmente|monte|plus|remonte|monter)", s):
            return ("adjust_brightness", {"delta": pct or 20})
        if pct is not None:
            return ("set_brightness", {"percent": pct})

    # 4. volume
    if "volume" in s or re.search(r"\bson\b", s):
        pct = first_number(s)
        if re.search(r"(coupe|couper|mute|sourdine|silencieux|muet)", s):
            return ("mute", {})
        if re.search(r"(baisse|baisser|reduis|reduire|moins|descend)", s):
            return ("adjust_volume", {"delta": -(pct or 3)})
        if re.search(r"(augmente|monte|plus|remonte|monter)", s):
            return ("adjust_volume", {"delta": pct or 3})
        if pct is not None:
            return ("set_volume", {"percent": pct})

    # 5. Ne pas déranger
    if re.search(r"ne pas deranger|mode silencieux|zen mode|dnd", s):
        off = re.search(r"(desactive|desactiver|coupe|couper|enleve|retire)", s) is not None
        return ("set_dnd", {"enabled": not off})

    # 6. verrouillage / écran
    if re.search(r"(verrouille|verrouiller|bloque l'ecran|bloque le telephone|lock)", s):
        return ("lock_device", {})
    if re.search(r"(eteins|eteindre|coupe)\s+(l')?(ecran|affichage)", s):
        return ("lock_device", {})

    # 7. lampe
    if re.search(r"(lampe|torche|flash)", s):
        off = re.search(r"(eteins|eteindre|coupe|couper|desactive|off|retire)", s) is not None
        return ("torch", {"on": not off})

    # 8. wifi / bluetooth / réglages
    if re.search(r"(wifi|wi-fi|internet)", s):
        return ("wifi_panel", {})
    if "bluetooth" in s:
        return ("bluetooth_panel", {})

    # 9. listes d'applications
    if re.search(r"(liste|affiche|montre|quelles sont|qu'est ce que j'ai).*(applications|applis|apps)", s) \
            and not re.search(r"(ouverte|recente|utilise)", s):
        return ("list_apps", {})
    if re.search(r"(quelles|quels|qu'est ce qui|quoi).*(application|appli|apps).*(ouvert|ouverte|tourne|lance|recente|utilise)", s) \
            or re.search(r"(applications|applis)\s+(ouvertes|recentes)", s):
        return ("recent_apps", {})

    # 10. musique
    # « joue <titre> » demande une RECHERCHE, pas une simple touche média :
    # c'est vérifié avant, exactement comme le score plus élevé côté Kotlin.
    m = re.search(r"^(?:joue|joue[- ]moi|ecoute|ecoute[- ]moi|mets[- ]moi|fais[- ]moi ecouter)\s+(.+)$", s)
    if m:
        q = m.group(1).strip()
        if q and not re.search(r"\b(musique|son|volume|silence|minuteur|chrono|reveil|lampe|torche|"
                               r"luminosite|dnd|ne pas deranger|pause|suivant|precedent|stop)\b", q):
            return ("play_search", {"query": q})
    if re.search(r"^(?:pause|play|lecture|reprends? (?:la )?(?:musique|lecture)|mets? (?:la )?musique)(?:\s|$)", s) \
            and not re.search(r"(ouvre|lance|demarre)", s):
        if re.search(r"(suivant|suivante|next|passe)", s):
            return ("media", {"action": "next"})
        if re.search(r"(precedent|precedente|previous|reviens)", s):
            return ("media", {"action": "previous"})
        if re.search(r"(stop|arrete|arret)", s):
            return ("media", {"action": "stop"})
        return ("media", {"action": "play"})

    # 10 bis (v51). minuteur / chrono — AVANT le réveil, sinon « alarme de 10
    # minutes » serait pris pour une alarme à 10 h.
    if re.search(r"^(annule|arrete|stoppe|supprime|efface)\s+(le |mon |ce )?(minuteur|compte a rebours|timer)", s):
        return ("cancel_timer", {})
    if re.search(r"(combien de temps|il reste|temps restant|combien reste)", s) and \
            re.search(r"(minuteur|compte a rebours|timer|reste)", s):
        return ("timer_status", {})
    m = re.search(
        r"^(?:mets?|met|lance|demarre|programme|minuteur de|chronometre)?\s*"
        r"(?:un |une |le |la )?(?:minuteur|compte a rebours|timer|alarme de|rappel dans)\s*"
        r"(?:de |pour |dans |d')?\s*(\d{1,3})\s*(minutes?|min|mn|secondes?|sec|s|heures?|h)?", s)
    if m:
        value = int(m.group(1))
        unit = m.group(2) or ""
        minutes = (max(1, value // 60) if unit.startswith("sec") or unit == "s"
                   else value * 60 if unit.startswith("heur") or unit == "h"
                   else value)
        return ("set_timer", {"minutes": minutes})
    if re.search(r"^(arrete|stop|stoppe|coupe)\s+(le |mon )?(chrono|chronometre)", s):
        return ("stop_stopwatch", {})
    if re.search(r"(chrono|chronometre)", s) and re.search(r"^(lance|demarre|start|top|mets|met)", s):
        return ("start_stopwatch", {})
    if re.search(r"(chrono|chronometre)", s):
        return ("stopwatch_status", {})

    # 10 ter (v51). itinéraire, appel, message, photo, agenda, musique
    m = re.search(r"^(?:itineraire|navigation|route|guide[- ]moi|emmene[- ]moi|conduis[- ]moi)"
                  r"\s*(?:vers|a|au|aux|pour|jusqu'a)?\s*(.+)$", s)
    if m and m.group(1).strip():
        return ("navigate_to", {"destination": m.group(1).strip()})
    m = re.search(r"^(?:appelle|telephone a|telephone|sonne|fais sonner)\s+(.+)$", s)
    if m:
        who = re.sub(r"^(a |au )", "", m.group(1).strip())
        if who:
            return ("dial", {"target": who})
    if re.search(r"^(envoie|ecris)\s+(un message|un sms)", s) and ":" in s:
        head, body = s.split(":", 1)
        who = re.sub(r"^(envoie|ecris)\s+(un message|un sms)\s*(a|au)?\s*", "", head).strip()
        if who and body.strip():
            return ("compose_sms", {"target": who, "text": body.strip()})
    if re.search(r"(prends|prend|fais|fait|capture)\s+(une |la )?(photo|picture)", s):
        return ("camera_photo", {})
    if re.search(r"(prends|prend|fais|fait|enregistre)\s+(une |la )?video", s):
        return ("camera_video", {})
    looks_like_comms = re.search(r"(notification|notifications|message|messages|comms|communications)", s)
    if not looks_like_comms and re.search(
            r"(mon agenda|mes rendez[- ]vous|prochain rendez[- ]vous|qu'est[- ]ce que j'ai|"
            r"quels sont mes rendez|ma journee|mon planning|mon emploi du temps)", s):
        return ("calendar_next", {})
    m = re.search(r"^(?:joue|joue[- ]moi|ecoute|ecoute[- ]moi|mets[- ]moi|fais[- ]moi ecouter)\s+(.+)$", s)
    if m:
        q = m.group(1).strip()
        if q and not re.search(r"\b(musique|son|volume|silence|minuteur|chrono|reveil|lampe|torche|"
                               r"luminosite|dnd|ne pas deranger|pause|suivant|precedent|stop)\b", q):
            return ("play_search", {"query": q})

    # 10 quater (v52). panneau COMMS
    m = re.search(r"^(?:reponds|repond|reponds a|reponds au|reponds a la|ecris a)\s+"
                  r"(.+?)\s*(?::|disant|pour dire|-)\s*(.+)$", s)
    if m:
        who = re.sub(r"^(a |au )", "", m.group(1).strip())
        if who and m.group(2).strip():
            return ("reply_notification", {"who": who, "text": m.group(2).strip()})
    if re.search(r"^(lis|lis[- ]moi|dis[- ]moi|annonce)"
                 r"(?:\s+(?:moi|mes|les|la|le|derniere?|derniers?))*\s*"
                 r"(?:notification|notifications|message|messages|comms|communications)", s) \
            or re.search(r"(qu'est[- ]ce que j'ai|j'ai quoi)\s+comme\s+(notification|message)", s):
        return ("read_notifications", {})
    if re.search(r"^(efface|supprime|vide|nettoie|enleve|range)\s+"
                 r"(?:toutes\s+)?(?:les\s+|mes\s+)?(notification|notifications|comms|communications)", s):
        return ("clear_notifications", {})
    m = (re.search(r"^(?:surveille|ecoute|garde)\s+(?:seulement|uniquement|que)\s+(.+)$", s)
         or re.search(r"^(?:seulement|uniquement)\s+(?:les notifications de\s+)?(.+)$", s))
    if m and m.group(1).strip() not in ("tout", "toutes"):
        return ("notif_filter", {"app": m.group(1).strip()})
    if re.search(r"^(surveille|ecoute)\s+(tout|toutes)", s):
        return ("notif_filter", {})

    # 10 quinquies (v53). routines
    if re.search(r"^(quelles routines|mes routines|liste (les|mes) routines|"
                 r"qu'est[- ]ce que tu as comme routines|etat des routines)", s):
        return ("routine_status", {})
    m = re.search(r"^(?:supprime|enleve|efface|retire)\s+(?:la |les )?routines?\s*"
                  r"(?:du |de la |des |de |pour )?(.*)$", s)
    if m:
        what = m.group(1).strip()
        return ("remove_routine", {"query": what} if what else {})
    trigger = None
    if re.search(r"(chargeur|branche le telephone|mets en charge|je charge)", s):
        trigger = "nuit" if re.search(r"(soir|nuit|apres 21|apres 22|tard)", s) else "charger"
    elif re.search(r"(casque|ecouteurs)", s):
        trigger = "casque"
    elif re.search(r"(chaque jour|tous les jours|le matin a|le soir a|a \d{1,2}\s*h)", s):
        trigger = "heure"
    scenario = None
    if re.search(r"(concentration|me concentrer|focus|bosser|travailler)", s):
        scenario = "focus"
    elif re.search(r"(sommeil|dormir|coucher|bonne nuit|dodo)", s):
        scenario = "sleep"
    elif re.search(r"(soiree|ambiance|detente du soir)", s):
        scenario = "evening"
    elif re.search(r"(detente|relax|calme|silence)", s):
        scenario = "relax"
    elif re.search(r"(travail|boulot|bureau|depart)", s):
        scenario = "work"
    if trigger and scenario:
        return ("add_routine", {"trigger": trigger, "scenario": scenario})

    # 10 sexies (v54). journal, annulation, notes, rappels
    if re.search(r"^(ton journal|le journal|journal|historique|"
                 r"qu'est[- ]ce que tu as fait( aujourd'hui)?|qu'as[- ]tu fait( aujourd'hui)?|ton activite)", s):
        return ("journal_today", {})
    if re.search(r"^(annule|defais|revient sur)\s+(ce que tu viens de faire|ta derniere action|"
                 r"la derniere action|l'action precedente|ca)", s) or s in ("annule", "defais", "annule tout"):
        return ("undo_last", {})
    if re.search(r"^(relis|lis|montre|affiche)(?:[- ]moi)?( mes| les)? notes?$", s) or s == "mes notes":
        return ("list_notes", {})
    m = re.search(r"^(?:note|notes|prends note|memo|pense[- ]bete)\s*(?:que |de |:)?\s*(.+)$", s)
    if m and len(m.group(1).strip()) > 2:
        return ("add_note", {"text": m.group(1).strip()})
    if re.search(r"^(mes rappels|quels? (sont )?mes rappels|liste (les|mes) rappels|rappels en attente)$", s):
        return ("list_reminders", {})
    m = re.search(r"^(?:annule|supprime|efface|enleve|retire)\s+(?:tous\s+)?(?:le |les |mon |mes )?"
                  r"(?:rappels?|reveils? parles?)\s*(?:du |de la |des |de |pour )?(.*)$", s)
    if m:
        q = m.group(1).strip()
        return ("cancel_reminders", {"query": q} if q else {})
    m = re.search(r"^(?:rappelle[- ]moi|rappel|souviens[- ]moi)\s*(?:dans|de|que|de me)?\s*"
                  r"(\d{1,4})\s*(minutes?|min|mn|heures?|h)?\s*(?:de |pour |d'|que |:)?\s*(.*)$", s)
    if m:
        value = int(m.group(1))
        unit = m.group(2) or ""
        minutes = value * 60 if (unit.startswith("heur") or unit == "h") else value
        if 1 <= minutes <= 10080:
            args = {"minutes": minutes}
            if m.group(3).strip():
                args["text"] = m.group(3).strip()
            return ("remind_in", args)

    # 10 septies (v55). réveil parlé, mode conduite, sauvegarde
    if re.search(r"(reveille[- ]moi|reveil parle|reveil qui parle|reveille moi en parlant)", s):
        hm = re.search(r"(\d{1,2})\s*h\s*(\d{1,2})?", s)
        hour = int(hm.group(1)) if hm else None
        if hour is not None and 0 <= hour <= 23:
            return ("spoken_alarm", {"hour": hour, "minute": int(hm.group(2) or 0)})
    if re.search(r"^(mode conduite|je conduis|en voiture|mode voiture)", s):
        return ("driving_mode", {"on": True})
    if re.search(r"^(arrete|quitte|stop|fin du) ?(le )?mode (conduite|voiture)", s):
        return ("driving_mode", {"on": False})
    if re.search(r"^(sauvegarde|exporte|fais une sauvegarde|backup)", s):
        return ("export_settings", {})
    if re.search(r"^(envoie|affiche|mets|connecte|active|lance).*(montre|gear s3)|^montre gear", s):
        return ("send_watch_card", {})

    # 11. réveil
    m = re.search(r"(reveil|alarme|alarm|reveille moi)\D{0,12}(\d{1,2})\s*(?:h|heures?|:)?\s*(\d{1,2})?", s)
    if m and re.search(r"(reveil|alarme|alarm)", s):
        return ("set_alarm", {"hour": int(m.group(2)), "minute": int(m.group(3) or 0)})

    # 12. recherche
    m = re.search(r"^(?:cherche|recherche|google|cherche moi)\s+(.+)$", s)
    if m:
        return ("web_search", {"query": m.group(1).strip()})

    # 13. état
    if re.search(r"(etat|status|combien de batterie|niveau de batterie|quelle heure|etat du telephone)", s):
        return ("device_status", {})

    return None


def first_number(s: str):
    m = re.search(r"(\d{1,3})\s*(?:pour ?cent|%)?", s)
    return int(m.group(1)) if m else None


# ---------------------------------------------------------------- scénarios

def detect_scenario(raw: str):
    s = normalize(raw)
    if re.search(r"(je pars|je vais|j'pars).*(travail|boulot|bureau|taf)", s):
        return "work"
    if re.search(r"(je vais|je veux|bonne nuit|aller).*(dormir|coucher|dodo)", s) or "bonne nuit" in s:
        return "sleep"
    if re.search(r"(j'ai besoin de|je veux du|un peu de|besoin de).*(calme|silence|quietude|paix)", s) \
            or "besoin de calme" in s:
        return "relax"
    if re.search(r"(je veux|j'ai besoin de).*(concentrer|concentration|focus|bosser)", s) \
            or "me concentrer" in s:
        return "focus"
    if re.search(r"(lance|demarre|commence).*(soiree)|mode soiree|ambiance", s):
        return "evening"
    return None


def small_talk(raw: str):
    s = normalize(raw)
    cases = [
        (r"^(bonjour|salut|hey|coucou|bonsoir)( yanis)?$", "salutation"),
        (r"^(ca va|comment vas[- ]tu|comment ca va)( yanis)?$", "etat"),
        (r"^(merci|merci beaucoup|thanks)( yanis)?$", "merci"),
        (r"^(qui es[- ]tu|tu es qui|ton nom)", "identite"),
        (r"^(au revoir|a plus|bonne journee|bye)( yanis)?$", "aurevoir"),
        (r"^(oui|ouais|vas[- ]y|fais[- ]le|d'accord|ok|confirme|je confirme)([\s,.!].*)?$", "OUI"),
        (r"^(non|nan|annule|laisse tomber|pas maintenant|stop)([\s,.!].*)?$", "NON"),
    ]
    for p, label in cases:
        if re.search(p, s) and (label not in ("OUI", "NON") or len(s) <= 40):
            return label
    return None


# ---------------------------------------------------------------- corpus

CASES = [
    # (phrase, outil attendu)
    ("Yanis, ouvre YouTube", "open_app"),
    ("ouvre youtube", "open_app"),
    ("Lance Spotify", "open_app"),
    ("démarre WhatsApp", "open_app"),
    ("je veux ouvrir Chrome", "open_app"),
    ("Peux-tu ouvrir Gmail ?", "open_app"),
    ("Va sur Netflix", "open_app"),
    ("Ouvre l'application Google Maps", "open_app"),
    ("Ouvre-moi YouTube", "open_app"),
    ("Lance-moi Suno", "open_app"),
    ("Ouvre Google Agenda", "open_app"),
    ("Ouvre Samsung Notes", "open_app"),
    ("Ouvre les paramètres Wi-Fi", "wifi_panel"),
    ("affiche mes applications installées", "list_apps"),
    ("quelles applications sont ouvertes", "recent_apps"),
    ("retourne à l'écran d'accueil", "go_home"),
    ("reviens à ton interface", "close_window"),
    ("ferme cette fenêtre", "close_window"),
    ("baisse la luminosité", "adjust_brightness"),
    ("augmente la luminosité de 30 pour cent", "adjust_brightness"),
    ("mets la luminosité à 40", "set_brightness"),
    ("luminosité maximale", "set_brightness"),
    ("augmente le volume", "adjust_volume"),
    ("baisse le volume de 2", "adjust_volume"),
    ("coupe le son", "mute"),
    ("active le mode Ne pas déranger", "set_dnd"),
    ("désactive le mode Ne pas déranger", "set_dnd"),
    ("verrouille mon téléphone", "lock_device"),
    ("éteins l'écran", "lock_device"),
    ("allume la lampe", "torch"),
    ("éteins la torche", "torch"),
    ("désactive le Bluetooth", "bluetooth_panel"),
    ("mets une alarme à 7h", "set_alarm"),
    ("pause", "media"),
    ("cherche la météo à La Réunion", "web_search"),
    ("quelle heure est-il", "device_status"),
    # v51
    ("mets un minuteur de 10 minutes", "set_timer"),
    ("minuteur de 2 minutes", "set_timer"),
    ("annule le minuteur", "cancel_timer"),
    ("combien de temps il reste", "timer_status"),
    ("lance un chrono", "start_stopwatch"),
    ("arrête le chrono", "stop_stopwatch"),
    ("itinéraire vers Saint-Pierre", "navigate_to"),
    ("emmène-moi à l'aéroport", "navigate_to"),
    ("appelle maman", "dial"),
    ("téléphone à Julie", "dial"),
    ("envoie un message à Julie : je pars dans 10 minutes", "compose_sms"),
    ("prends une photo", "camera_photo"),
    ("prends une vidéo", "camera_video"),
    ("qu'est-ce que j'ai demain", "calendar_next"),
    ("mon agenda de la semaine", "calendar_next"),
    ("joue Hotel California", "play_search"),
    ("joue du jazz", "play_search"),
    # v52 — COMMS
    ("lis-moi mes notifications", "read_notifications"),
    ("qu'est-ce que j'ai comme notifications", "read_notifications"),
    ("efface les notifications", "clear_notifications"),
    ("supprime toutes les notifications", "clear_notifications"),
    ("réponds à Julie : j'arrive dans 5 minutes", "reply_notification"),
    ("reponds au groupe - je suis en route", "reply_notification"),
    ("surveille seulement WhatsApp", "notif_filter"),
    ("surveille tout", "notif_filter"),
    # v53 — routines
    ("quand je branche le chargeur, mode concentration", "add_routine"),
    ("chaque jour à 23h, mode sommeil", "add_routine"),
    ("quand je branche les écouteurs, mode travail", "add_routine"),
    ("quelles routines", "routine_status"),
    ("supprime la routine du chargeur", "remove_routine"),
    # v54 — journal, annulation, notes, rappels
    ("qu'est-ce que tu as fait aujourd'hui", "journal_today"),
    ("ton journal", "journal_today"),
    ("annule ce que tu viens de faire", "undo_last"),
    ("note : penser à appeler le garage", "add_note"),
    ("relis mes notes", "list_notes"),
    ("rappelle-moi dans 20 minutes de sortir le linge", "remind_in"),
    ("rappelle-moi dans 2 heures d'appeler maman", "remind_in"),
    ("quels sont mes rappels", "list_reminders"),
    ("mes rappels", "list_reminders"),
    ("annule mes rappels", "cancel_reminders"),
    ("supprime le rappel du linge", "cancel_reminders"),
    # v55
    ("réveille-moi à 6h30 en parlant", "spoken_alarm"),
    ("mode conduite", "driving_mode"),
    ("arrête le mode conduite", "driving_mode"),
    ("sauvegarde tes réglages", "export_settings"),
    # v63 — Montre Gear S3
    ("envoie une carte sur ma montre", "send_watch_card"),
    ("connecte ma montre", "send_watch_card"),
    # v91 — Yanis Handisport
    ("Ouvre Yanis Handisport", "open_app"),
    ("Ouvre la fiche de Léa dans Handisport", "handisport_open"),
    ("Ouvre la saisie Yanis dans Handisport", "handisport_open"),
    ("Enregistre pour Léa au vortex : 14,50 m, 15,20 m et 14,80 m", "handisport_record"),
    ("Note 46 points à la sarbacane pour Hugo", "handisport_record"),
    ("Pour Léa au développé couché 28 kilos note 3,5", "handisport_record"),
    ("Saisis pour Enzo en course fauteuil 50m : 13,4 s et 12,9 s", "handisport_record"),
    ("Note pour Léa en course 50 m : 12,9 secondes", "handisport_record"),
    ("Noham lancé de vortex 7m60 le 12 octobre", "handisport_record"),
    ("Noham lancé de vortex 7m60", "handisport_record"),
    ("Quel est le record de Léa au vortex ?", "handisport_query"),
    ("Combien fait Hugo à la sarbacane ?", "handisport_query"),
    ("Bilan handisport du groupe", "handisport_query"),
    ("Fais-moi l'entraînement pour 5 jeunes en boccia et sarbacane", "handisport_training"),
    ("Prépare une séance handisport pour 6 jeunes avec pause goûter", "handisport_training"),
    ("Annule le dernier résultat Handisport", "handisport_undo"),
]

SCENARIO_CASES = [
    ("Yanis, je pars travailler", "work"),
    ("je vais dormir", "sleep"),
    ("j'ai besoin de calme", "relax"),
    ("je veux me concentrer", "focus"),
    ("lance ma soirée", "evening"),
]

MULTI_CASES = [
    ("ouvre YouTube et baisse le volume", 2),
    ("active le mode ne pas déranger, puis verrouille mon téléphone", 2),
]


def main():
    ok = failed = 0
    print("=" * 72)
    print("RÈGLES DE COMMANDE")
    print("=" * 72)
    for phrase, expected in CASES:
        result = parse(phrase)
        tool = result[0][0] if result else None
        good = tool == expected
        ok += good
        failed += (not good)
        print(f"{'OK ' if good else 'KO '} | {phrase:52} | {tool} (attendu {expected})")

    print()
    print("=" * 72)
    print("SCÉNARIOS")
    print("=" * 72)
    for phrase, expected in SCENARIO_CASES:
        got = detect_scenario(phrase)
        good = got == expected
        ok += good
        failed += (not good)
        print(f"{'OK ' if good else 'KO '} | {phrase:52} | {got} (attendu {expected})")

    print()
    print("=" * 72)
    print("COMMANDES MULTIPLES")
    print("=" * 72)
    for phrase, expected_count in MULTI_CASES:
        got = parse(phrase)
        good = len(got) == expected_count
        ok += good
        failed += (not good)
        print(f"{'OK ' if good else 'KO '} | {phrase:52} | {len(got)} commande(s) (attendu {expected_count})")
        for g in got:
            print(f"        -> {g}")

    print()
    print("=" * 72)
    print("CONFIRMATION / SALUTATIONS")
    print("=" * 72)
    for phrase, expected in [
        ("oui", "OUI"), ("Oui, fais-le", "OUI"), ("vas-y", "OUI"),
        ("non", "NON"), ("annule", "NON"),
        ("Bonjour", "salutation"), ("merci", "merci"), ("qui es-tu", "identite"),
    ]:
        got = small_talk(phrase)
        good = got == expected
        ok += good
        failed += (not good)
        print(f"{'OK ' if good else 'KO '} | {phrase:52} | {got} (attendu {expected})")

    print()
    total = ok + failed
    print(f"RÉSULTAT : {ok}/{total} cas conformes, {failed} écart(s).")
    return 0 if failed == 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())

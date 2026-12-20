#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Audit des icônes EDITH v11 : reproduit EXACTEMENT la logique de glyphFor()
(app/src/main/java/com/yanis/arc/ui/hud/EdithIcons.kt) et l'applique
à la liste réelle des applis installées sur le Z Fold 5 de Yanis
(capture Screenshot_20260912_121634_One UI Home.jpg).
Usage : python3 tools/audit_icones.py
"""

# (label affiché sur le téléphone, package principal connu ou "")
INSTALLED = [
    ("Google", "com.google.android.googlequicksearchbox"),
    ("Microsoft", "com.microsoft.office"),
    ("Samsung", "com.samsung.android.oneui"),
    ("Accueil Météo", "com.sec.android.daemonapp"),
    ("Adobe Acrobat", "com.adobe.reader"),
    ("Agenda", "com.samsung.android.calendar"),
    ("AliExpress", "com.alibaba.aliexpresshd"),
    ("Amazon Alexa", "com.amazon.dee.app"),
    ("Appareil photo", "com.sec.android.app.camera"),
    ("Aqua Temp", "com.aquatemp"),
    ("AR Doodle", "com.samsung.android.ardoodle"),
    ("Assistant", "com.google.android.googlequicksearchbox"),
    ("Astuces", "com.samsung.android.tips"),
    ("Authenticator", "com.google.android.apps.authenticator2"),
    ("Banxo", "fr.banxo"),
    ("Bitmoji", "com.bitstrips.imoji"),
    ("BitPay", "com.bitpay.wallet"),
    ("Bixby", "com.samsung.android.bixby.agent"),
    ("Brave", "com.brave.browser"),
    ("Calculatrice", "com.sec.android.app.popupcalculator"),
    ("Calendrier", "com.google.android.calendar"),
    ("Camera Assistant", "com.samsung.android.app.cameraassistant"),
    ("ChatGPT", "com.openai.chatgpt"),
    ("Claude", "com.anthropic.claude"),
    ("Clipboard", "com.samsung.clipboardsaveservice"),
    ("Connect", "com.sfr.connect"),
    ("Contacts", "com.samsung.android.contacts"),
    ("Copilot", "com.microsoft.copilot"),
    ("DJ Yan-D PRO", "com.djyand.pro"),
    ("Dossier sécurisé", "com.samsung.knox.securefolder"),
    ("Edge Gallery", "com.samsung.android.edgegallery"),
    ("Eliott", "fr.eliott.app"),
    ("Enki", "com.enki"),
    ("Facebook", "com.facebook.katana"),
    ("Messenger", "com.facebook.orca"),
    ("fatsecret", "com.fatsecret.android"),
    ("Ford", "com.ford.fordpass"),
    ("Galaxy Enhance-X", "com.samsung.android.galaxyenhancex"),
    ("Galerie", "com.sec.android.gallery3d"),
    ("Gaming Hub", "com.samsung.android.game.gamehome"),
    ("Gboard", "com.google.android.inputmethod.latin"),
    ("Gemini", "com.google.android.apps.bard"),
    ("Good Lock", "com.samsung.android.goodlock"),
    ("Hearing Test", "com.samsung.hearingtest"),
    ("Hello Avocat", "fr.helloavocat"),
    ("Horloge", "com.sec.android.app.clockpackage"),
    ("Hotmart", "com.hotmart"),
    ("Instagram", "com.instagram.android"),
    ("JARVIS Fitness", "com.jarvis.fitness"),
    ("Jarvis Launcher", "com.jarvis.launcher"),
    ("KaraFun", "com.karafun"),
    ("L'Identité Numérique", "fr.lidentitenumerique"),
    ("Love Spouse", "com.lovespouse"),
    ("ma zeepbox", "com.zeepbox"),
    ("Maintenance", "com.samsung.android.app.dressroom"),
    ("Massage Lég", "com.massage"),
    ("Melba", "ai.meta.melba"),
    ("Messages", "com.samsung.android.messaging"),
    ("Meta AI", "ai.meta.melba"),
    ("Modes et routines", "com.samsung.android.bixby.routines"),
    ("MusicLab", "com.musiclab"),
    ("Muvio", "com.muvio"),
    ("Netflix", "com.netflix.mediaclient"),
    ("Notes", "com.samsung.android.app.notes"),
    ("nPerf", "com.nperf"),
    ("PJ PLAYER", "com.pjplayer"),
    ("Paramètres", "com.android.settings"),
    ("Pentastic", "com.samsung.android.pentastic"),
    ("Play Store", "com.android.vending"),
    ("RMC+", "com.rmcplus"),
    ("Services SFR", "com.sfr.services"),
    ("SFR & Moi", "com.sfr.etmoi"),
    ("SFR Cloud", "com.sfr.cloud"),
    ("SFR Mail", "com.sfr.android.mail"),
    ("SFR My Apps", "com.sfr.myapps"),
    ("SFR Répondeur", "com.sfr.repondeur"),
    ("SFR TV", "com.sfr.android.tv"),
    ("Sleep Monitor", "com.sleepmonitor"),
    ("SmartControl", "com.smartcontrol"),
    ("Sondo", "fr.sondo.sondo"),
    ("Sonnerie Téléphone", "com.samsung.android.ringtone"),
    ("Spotify", "com.spotify.music"),
    ("Store", "com.sec.android.app.samsungapps"),
    ("Studio", "com.google.android.studio"),
    ("Suno", "com.suno.app"),
    ("Telegram", "org.telegram.messenger"),
    ("Téléphone", "com.samsung.android.dialer"),
    ("Transcription i", "com.google.android.transcribe"),
    ("Uber", "com.ubercab"),
    ("Voice Access", "com.google.android.accessibility.soundamplifier"),
    ("Wallet", "com.samsung.android.spay"),
    ("WhatsApp", "com.whatsapp"),
    ("Word", "com.microsoft.office.word"),
    ("Wyyide", "com.wyyide"),
    ("Y.A.N.I.S.", "com.yanis.arc"),
    ("YANIS — Mix", "com.yanis.mix"),
    ("YT Music", "com.google.android.apps.youtube.music"),
]


def glyph_for(label: str, packages: list) -> str:
    """Copie 1:1 de glyphFor() dans EdithIcons.kt v12 (ordre des règles inclus)."""
    l = label.upper()
    import re as _re
    ln = _re.sub(r"[^A-Z]", "", l)
    p = " ".join(packages).lower()
    if packages == ["lock"]:
        return "LOCK"
    if packages == ["torch"]:
        return "LAMPE"
    if "BATTERY" in l: return "BATTERY"
    if "WI-FI" in l or "WIFI" in l: return "WIFI"
    if "LAMPE" in l: return "LAMPE"
    if "PARAM" in l: return "SETTINGS"
    if "APPAREIL PHOTO" in l or "CAMÉRA" in l or "CAMERA" in l or "camera" in p: return "CAMERA"
    if "ASSISTANT" in l or "BIXBY" in l or "ALEXA" in l or "VOICE" in l: return "ASSISTANT"
    if "SONNERIE" in l or "sondo" in p or "SONO" in l: return "SOUND"
    if "TÉLÉPHONE" in l or "PHONE" in l or "APPEL" in l: return "PHONE"
    if "MESSAGE" in l or "SMS" in l: return "MESSAGE"
    if "CONTACT" in l: return "CONTACTS"
    if "NAVIGATEUR" in l or "BRAVE" in l or "chrome" in p or l == "GOOGLE": return "BROWSER"
    if "MAIL" in l or "gmail" in p or "outlook" in p: return "MAIL"
    if ("WHATSAPP" in l or "telegram" in p or "messenger" in p or "MESSENGER" in l
            or "orca" in p): return "WHATSAPP"
    if ("GEMINI" in l or "chatgpt" in p or "claude" in p or "melba" in p
            or "copilot" in p or "elliott" in p or "eliott" in p
            or "ELIOTT" in l or "YANIS" in ln or "JARVIS" in l or "META AI" in l): return "AI"
    if "GALERIE" in l or "GALLERY" in l or "photos" in p: return "GALLERY"
    if "CALCUL" in l: return "CALC"
    if "MAPS" in l or "carte" in l: return "MAPS"
    if "WAZE" in l: return "WAZE"
    if "COMPAS" in l or "GPS" in l or "BOUSSOLE" in l: return "COMPAS"
    if "UBER" in l or "TAXI" in l or "FORD" in l or "lyft" in p: return "UBER"
    if "MÉTÉO" in l or "weather" in p: return "WEATHER"
    if "NETFLIX" in l or "VIDÉO" in l: return "NETFLIX"
    if ("SFR TV" in l or "TV" in l or "PLAYER" in l or "RMC" in l or "MUVIO" in l
            or "netflix" in p or "disney" in p
            or "prime" in p or "molotov" in p): return "TV"
    if "WALLET" in l or "pay" in p or "carte bancaire" in l: return "WALLET"
    if ("BANXO" in l or "BANQUE" in l or "BOURSORAMA" in l or "IDENTITÉ" in l
            or "AUTHENTICATOR" in l): return "BANK"
    if "SPOTIFY" in l or "deezer" in p: return "SPOTIFY"
    if "MUSIC" in l or "MUSIQUE" in l or "KARA" in l or l.startswith("DJ "): return "MUSIC"
    if "SUNO" in l or "STUDIO" in l or "musiclab" in p or "TRANSCRIPTION" in l: return "SUNO"
    if "HORLOGE" in l or "CLOCK" in l or "SLEEP" in l: return "CLOCK"
    if "AGENDA" in l or "CALENDRIER" in l or "CALENDAR" in l: return "CALENDAR"
    if ("NOTES" in l or "CLIPBOARD" in l or "WORD" in l or "ACROBAT" in l
            or "reader" in p): return "NOTES"
    if "CLOUD" in l or "CONNECT" in l: return "CLOUD"
    if "SFR" in l or "NPERF" in l: return "SFR"
    if ("STORE" in l or "ALIEXPRESS" in l or "HOTMART" in l or "ZEEPBOX" in l
            or "vending" in p): return "STORE"
    if "GAMING" in l or "GAME" in l: return "GAME"
    if ("FACEBOOK" in l or "INSTAGRAM" in l or "BITMOJI" in l or "SNAPCHAT" in l
            or "TIKTOK" in l): return "SOCIAL"
    if ("GOOD LOCK" in l or "ASTUCES" in l or "MAINTENANCE" in l or "MODES" in l
            or "ENHANCE" in l or "PENTASTIC" in l or "GBOARD" in l
            or "KEYBOARD" in l): return "TOOL"
    if "DOSSIER" in l or "SÉCURISÉ" in l or "knox" in p: return "LOCK"
    # ---- v38 : les 12 dernières applis sans glyphe dédié ----
    if l == "MICROSOFT": return "MICROSOFT"
    if l == "SAMSUNG": return "SAMSUNG"
    if "AQUA TEMP" in l: return "AQUATEMP"
    if "DOODLE" in l: return "ARDOODLE"
    if "ENKI" in l: return "ENKI"
    if "FATSECRET" in l: return "FATSECRET"
    if "HEARING" in l: return "HEARING"
    if "AVOCAT" in l: return "AVOCAT"
    if "LOVE SPOUSE" in l: return "LOVESPOUSE"
    if "MASSAGE" in l: return "LOTUS"
    if "SMARTCONTROL" in l: return "REMOTE"
    if "WYYIDE" in l: return "SHOPPING"
    return "APPS_GRID"


if __name__ == "__main__":
    ok, grid, detail = [], [], {}
    for label, pkg in INSTALLED:
        g = glyph_for(label, [pkg] if pkg else [])
        detail.setdefault(g, []).append(label)
        (ok if g != "APPS_GRID" else grid).append(label)
    print(f"TOTAL applis du téléphone : {len(INSTALLED)}")
    print(f"Avec glyphe dédié        : {len(ok)}")
    print(f"Retombée sur GRILLE (▦)  : {len(grid)}")
    print("\n--- Répartition par glyphe ---")
    for g in sorted(detail):
        print(f"{g:10s} : {', '.join(detail[g])}")
    print("\n--- Applis SANS glyphe dédié (icône grille générique) ---")
    for label in grid:
        print(f"  - {label}")

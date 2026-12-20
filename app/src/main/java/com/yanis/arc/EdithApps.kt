package com.yanis.arc

import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import android.net.Uri
import com.yanis.arc.ui.hud.BodyZone

/**
 * Application qu'EDITH peut lancer.
 * Plusieurs couches de fallback, MAIS on n'utilise JAMAIS ACTION_SETTINGS en fallback implicite
 * (ça ouvrait les Paramètres pour tout quand le package n'était pas trouvé).
 */
data class EdithApp(
    val label: String,
    val emoji: String = "▸",
    val packages: List<String>,
    val keywords: List<String> = emptyList(),
    val intent: Intent? = null,
    val color: Long = 0xFF00E5FF
)

/**
 * v39 — appelé quand une puce pointe vers une appli introuvable.
 * MainActivity y branche l'ouverture automatique du tiroir (décision Yanis) :
 * jamais de message d'erreur sec, toujours une issue.
 */
var onAppMissing: (() -> Unit)? = null

fun EdithApp.launch(ctx: Context): String {
    // 1) Essayer TOUS les packages directs déclarés
    for (pkg in packages) {
        if (pkg.isEmpty()) continue
        if (pkg == "lock") return "Verrouillage."
        if (pkg == "torch") return "Lampe."
        // v39 : la puce ouvre le VRAI panneau système dédié, pas l'app
        // Paramètres générique (bug « ouvre autre chose que prévu »)
        if (pkg == "battery-panel") {
            return try {
                ctx.startActivity(Intent(android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Panneau batterie."
            } catch (_: Exception) { "Panneau batterie indisponible." }
        }
        if (pkg == "wifi-panel") {
            return try {
                ctx.startActivity(Intent(android.provider.Settings.ACTION_WIFI_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Panneau Wi-Fi."
            } catch (_: Exception) { "Panneau Wi-Fi indisponible." }
        }
        val i = ctx.packageManager.getLaunchIntentForPackage(pkg)
        if (i != null) {
            ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return "Ouverture de $label."
        }
    }

    // 2) Recherche par MOT-CLÉ PRÉCIS dans l'ORDRE de priorité des mots-clés déclarés
    if (keywords.isNotEmpty()) {
        val all = com.yanis.arc.control.AppCatalog.installed(ctx)
        for (kw in keywords) {
            val kwUp = kw.uppercase()
            val found = all.firstOrNull { app ->
                val appLabel = app.label.uppercase()
                appLabel == kwUp || appLabel.contains(" $kwUp") || appLabel.startsWith("$kwUp ")
                        || appLabel.startsWith(kwUp)
            }
            if (found != null) {
                val i = ctx.packageManager.getLaunchIntentForPackage(found.packageName)
                if (i != null) {
                    ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    return "Ouverture de ${found.label}."
                }
            }
        }
    }

    // 3) Intent implicite SEULEMENT si c'est une action qui N'OUVRE PAS les paramètres
    if (intent != null) {
        // Interdire les Settings en fallback implicite (v39 : action OU composant)
        val action = intent.action ?: ""
        val comp = intent.component?.packageName ?: ""
        val isSettings = action.contains("SETTINGS") || action.contains("LOCATION_SOURCE")
                || comp.contains("settings")
        if (!isSettings) {
            return try {
                ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Ouverture de $label."
            } catch (_: Exception) {
                onAppMissing?.invoke()
                "$label introuvable sur ce téléphone. Tiroir ouvert."
            }
        }
    }
    // v39 : plus jamais un message sec — le tiroir s'ouvre (décision Yanis)
    onAppMissing?.invoke()
    return "$label introuvable sur ce téléphone. Tiroir ouvert."
}

fun listInstalledAppsRaw(ctx: Context): List<ResolveInfo> {
    val main = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
    return ctx.packageManager.queryIntentActivities(main, 0)
}

fun listInstalledApps(ctx: Context): List<EdithApp> {
    return com.yanis.arc.control.AppCatalog.installed(ctx).map { app ->
        EdithApp(
            label = app.label,
            packages = listOf(app.packageName),
            color = 0xFF00E5FF
        )
    }
}

object EdithApps {

    val HEAD = listOf(
        EdithApp("Assistant",
            packages = listOf(
                "com.google.android.googlequicksearchbox",
                "com.samsung.android.bixby.agent",
                "com.samsung.android.bixbyvoice",
                "com.google.android.apps.googleassistant",
                "com.google.android.apps.bard",
                "com.openai.chatgpt",
                "ai.meta.melba",
                "com.anthropic.claude"
            ),
            keywords = listOf("assistant", "bixby", "gemini", "chatgpt", "elliott", "meta ai"),
            intent = Intent(Intent.ACTION_VOICE_COMMAND)),
        EdithApp("Téléphone",
            packages = listOf(
                "com.samsung.android.dialer",
                "com.google.android.dialer",
                "com.android.dialer",
                "com.samsung.android.app.call",
                "com.skt.call"
            ),
            keywords = listOf("téléphone", "phone", "appel"),
            intent = Intent(Intent.ACTION_DIAL)),
        EdithApp("Messages",
            packages = listOf(
                "com.samsung.android.messaging",
                "com.google.android.apps.messaging",
                "com.android.mms",
                "com.facebook.orca",
                "org.thoughtcrime.securesms",
                "org.telegram.messenger"
            ),
            keywords = listOf("messages", "messenger", "sms")),
        EdithApp("Contacts",
            packages = listOf(
                "com.samsung.android.contacts",
                "com.android.contacts",
                "com.google.android.contacts"
            ),
            keywords = listOf("contacts"))
    )

    val CHEST = listOf(
        EdithApp("Paramètres",
            packages = listOf("com.android.settings"),
            intent = Intent(android.provider.Settings.ACTION_SETTINGS),
            color = 0xFFFFB300),
        // v39 : panneaux SYSTÈME dédiés (écran batterie / réglages Wi-Fi),
        // plus l'app Paramètres générique
        EdithApp("Batterie",
            packages = listOf("battery-panel"),
            color = 0xFFFFB300),
        EdithApp("Wi-Fi",
            packages = listOf("wifi-panel"),
            color = 0xFFFFB300),
        EdithApp("Lampe", packages = listOf("torch"), color = 0xFFFFB300)
    )

    val ARM_R = listOf(
        EdithApp("Brave",
            packages = listOf(
                "com.brave.browser",
                "com.android.chrome",
                "com.sec.android.app.sbrowser",
                "org.mozilla.firefox",
                "com.microsoft.emmx",
                "com.opera.browser",
                "com.opera.mini.native",
                "com.kiwibrowser.browser"
            ),
            keywords = listOf("brave", "chrome", "firefox", "edge", "opera", "navigateur", "samsung internet")),
        EdithApp("SFR Mail",
            packages = listOf(
                "com.sfr.android.mail",
                "com.orange.mail.fr",
                "com.google.android.gm",
                "com.samsung.android.email.provider",
                "com.microsoft.office.outlook",
                "com.yahoo.mobile.client.android.mail",
                "com.bluefletch.mail"
            ),
            keywords = listOf("mail", "gmail", "outlook", "courriel", "sfr")),
        EdithApp("WhatsApp",
            packages = listOf(
                "com.whatsapp",
                "com.whatsapp.w4b"
            ),
            keywords = listOf("whatsapp")),
        EdithApp("Gemini",
            packages = listOf(
                "com.google.android.apps.bard",
                "com.openai.chatgpt",
                "ai.meta.melba",
                "com.anthropic.claude",
                "com.google.android.googlequicksearchbox"
            ),
            keywords = listOf("gemini", "chatgpt", "claude", "melba", "copilot", "elliott"))
    )

    val ARM_L = listOf(
        EdithApp("Verrouiller", packages = listOf("lock"), color = 0xFFFF3B30),
        EdithApp("Appareil photo",
            packages = listOf(
                "com.sec.android.app.camera",
                "com.samsung.android.camera",
                "com.android.camera",
                "com.android.camera2",
                "com.google.android.GoogleCamera",
                "com.samsung.android.app.camera",
                "com.sec.android.app.cameracaptive",
                "com.cyberlink.camera"
            ),
            keywords = listOf("caméra", "appareil photo", "camera"),
            intent = Intent("android.media.action.STILL_IMAGE_CAMERA")),
        EdithApp("Galerie",
            packages = listOf(
                "com.sec.android.gallery3d",
                "com.samsung.android.gallery3d",
                "com.google.android.apps.photos",
                "com.sec.android.app.mygallery",
                "com.samsung.android.gallery",
                "com.android.gallery3d",
                "com.sonymobile.gallery"
            ),
            keywords = listOf("galerie", "gallery", "photos", "google photos"),
            intent = Intent(Intent.ACTION_VIEW).setType("image/*")),
        EdithApp("Calculatrice",
            packages = listOf(
                "com.sec.android.app.popupcalculator",
                "com.google.android.calculator",
                "com.android.calculator2"
            ),
            keywords = listOf("calculatrice", "calculator"),
            color = 0xFFFFB300)
    )

    val LEG_R = listOf(
        EdithApp("Google Maps",
            packages = listOf(
                "com.google.android.apps.maps",
                "com.sec.android.app.map",
                "com.samsung.android.maps",
                "com.here.app.maps",
                "com.sygic.aura",
                "ru.yandex.yandexmaps",
                "com.waze"
            ),
            keywords = listOf("maps", "carte", "waze", "google map"),
            intent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q="))),
        EdithApp("Waze",
            packages = listOf("com.waze"),
            keywords = listOf("waze")),
        EdithApp("Compas / GPS",
            packages = listOf(
                "com.sec.android.app.compass",
                "com.eclipsim.gpsstatus2",
                "com.chrysoid.compass",
                "com.gpsstatus"
            ),
            keywords = listOf("compas", "compass", "boussole")),
        EdithApp("Handisport",
            emoji = "🏅",
            packages = listOf("com.yanis.handisport"),
            keywords = listOf("yanis handisport", "handisport"),
            color = 0xFF1F8A4C)
    )

    val LEG_L = listOf(
        EdithApp("Accueil Météo",
            packages = listOf(
                "com.sec.android.daemonapp",
                "com.samsung.android.weather",
                "com.sec.android.widgetapp.weatherclock",
                "com.google.android.apps.weather",
                "com.yahoo.mobile.client.android.weather",
                "com.weather.Weather",
                "com.accuweather.android",
                "com.aws.apps.weather"
            ),
            keywords = listOf("météo", "weather", "accueil"),
            color = 0xFFFFB300),
        EdithApp("SFR TV",
            packages = listOf(
                "com.sfr.android.tv",
                "com.netflix.mediaclient",
                "com.disney.disneyplus",
                "com.amazon.avod.thirdpartyclient",
                "com.google.android.videos",
                "com.hbo.hbonow",
                "com.canal.android.canal",
                "fr.ocast.molotov"
            ),
            keywords = listOf("sfr tv", "netflix", "disney", "prime video", "molotov"),
            color = 0xFFE4002B),
        EdithApp("Sonnerie / Sondo",
            packages = listOf(
                "fr.sondo.sondo",
                "com.samsung.android.music",
                "com.sec.android.app.music",
                "com.google.android.apps.youtube.music",
                "com.spotify.music"
            ),
            keywords = listOf("sondo", "sonnerie", "musique", "sono")),
        EdithApp("Wallet",
            packages = listOf(
                "com.samsung.android.spay",
                "com.google.android.apps.walletnfcrel",
                "com.samsung.android.wallet",
                "com.samsung.android.walletdm",
                "com.apple.androidwallet"
            ),
            keywords = listOf("wallet", "pay", "samsung pay", "google pay", "carte bancaire"))
    )

    val BACK = listOf(
        EdithApp("Spotify",
            packages = listOf(
                "com.spotify.music",
                "com.spotify.lite"
            ),
            keywords = listOf("spotify"),
            color = 0xFF1DB954),
        EdithApp("YT Music",
            packages = listOf(
                "com.google.android.apps.youtube.music",
                "com.google.android.music"
            ),
            keywords = listOf("yt music", "youtube music"),
            color = 0xFFFF0000),
        EdithApp("Netflix",
            packages = listOf(
                "com.netflix.mediaclient"
            ),
            keywords = listOf("netflix"),
            color = 0xFFE50914),
        EdithApp("Suno",
            packages = listOf(
                "com.suno.android",
                "ai.suno.app",
                "com.suno.app"
            ),
            keywords = listOf("suno"))
    )

    fun forZone(z: BodyZone) = when (z) {
        BodyZone.HEAD -> HEAD
        BodyZone.CHEST -> CHEST
        BodyZone.ARM_R -> ARM_R
        BodyZone.ARM_L -> ARM_L
        BodyZone.WAIST -> emptyList()
        BodyZone.LEG_R -> LEG_R
        BodyZone.LEG_L -> LEG_L
        BodyZone.BACK -> BACK
    }
}

package com.yanis.arc.control

import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

/** Une application réellement installée ET lançable sur l'appareil. */
data class InstalledApp(
    val label: String,
    val packageName: String,
    val activityName: String
)

/**
 * Catalogue des applications réellement installées sur le téléphone.
 *
 * v82 :
 *  1) Détecte aussi les WebAPK (PWA Chrome / Samsung Internet) et les paquets
 *     lançables via `getLaunchIntentForPackage` même sans `CATEGORY_LAUNCHER` classique.
 *  2) Corrige l'ordre de priorité : le NOM affiché de l'application passe TOUJOURS
 *     avant les sous-chaînes techniques du nom de paquet (évite d'ouvrir `com.musiclab`
 *     par erreur).
 *  3) Ajoute une normalisation phonétique française + distance d'édition bornée
 *     pour rattraper les transcriptions vocales (« souno » / « sous nos » / « sumo » -> « Suno »,
 *     « tchat gpt » -> « ChatGPT », « watsap » -> « WhatsApp ») SANS jamais sauter vers
 *     une autre application sans rapport.
 */
object AppCatalog {

    /** Normalise pour comparer ce qui est DIT à ce qui est installé. */
    fun normalize(s: String): String {
        val noAccents = Normalizer.normalize(s, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
        return noAccents.lowercase(Locale.FRENCH)
            .replace(Regex("[^a-z0-9+ ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /** Nettoie les articles et formules de politesse laissés autour du nom d'appli. */
    private fun cleanSpokenQuery(raw: String): String {
        var q = normalize(raw)
        q = q.replace(
            Regex("^(?:l application|l appli|application|appli|le logiciel|le site|la page)\\s+"),
            ""
        )
        q = q.replace(Regex("^(?:le|la|les|mon|ma|mes)\\s+"), "")
        q = q.replace(Regex("\\s+(?:s il te plait|stp|maintenant|tout de suite|merci)$"), "")
        return q.trim()
    }

    /** Clé compacte sans espace (« you tube » == « youtube », « su no » == « suno »). */
    private fun compact(s: String): String =
        normalize(s).replace(" ", "")

    /**
     * Empreinte phonétique française légère pour rattraper ce que le moteur vocal
     * français transcrit sur les noms propres anglais (« sous nos » / « souno » -> « suno »,
     * « chazam » -> « sazam », « dizeur » -> « dizer »).
     */
    internal fun phoneticKey(raw: String): String {
        val words = normalize(raw).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return ""
        // Retire les consonnes muettes finales fréquentes quand le moteur coupe en mots (« sous nos » -> « sou no »)
        val trimmedWords = if (words.size >= 2) {
            words.map { w ->
                if (w.length >= 3 && (w.endsWith('s') || w.endsWith('x'))) w.dropLast(1) else w
            }
        } else {
            words
        }
        var p = trimmedWords.joinToString("")
        p = p.replace("eau", "o")
            .replace("au", "o")
            .replace("ou", "u")
            .replace("ph", "f")
            .replace("sh", "s")
            .replace("ch", "s")
            .replace("tch", "s")
            .replace("qu", "k")
            .replace("ck", "k")
            .replace("wh", "w")
            .replace("ee", "i")
            .replace("eu", "e")
            .replace("ai", "e")
            .replace("ei", "e")
            .replace('y', 'i')
            .replace('z', 's')
        // Réduit les lettres doublées (« watsapp » -> « watsap »)
        val sb = StringBuilder(p.length)
        for (c in p) {
            if (sb.isEmpty() || sb[sb.length - 1] != c) sb.append(c)
        }
        return sb.toString()
    }

    /**
     * Applications réellement installées et lançables sur l'appareil :
     * - activités MAIN/LAUNCHER standard ;
     * - activités MAIN/INFO et WebAPK (PWA installées via Chrome / Samsung Internet) ;
     * - tout paquet installé disposant d'un `getLaunchIntentForPackage` valide.
     */
    fun installed(ctx: Context): List<InstalledApp> {
        val pm = ctx.packageManager
        val seen = HashSet<String>()
        val out = ArrayList<InstalledApp>()

        fun collectIntent(category: String) {
            val intent = Intent(Intent.ACTION_MAIN, null).addCategory(category)
            val resolved: List<ResolveInfo> = try {
                pm.queryIntentActivities(intent, 0)
            } catch (_: Exception) {
                emptyList()
            }
            for (r in resolved) {
                val ai = r.activityInfo ?: continue
                if (!seen.add(ai.packageName)) continue
                val label = try {
                    r.loadLabel(pm).toString().trim().ifEmpty { ai.packageName }
                } catch (_: Exception) {
                    ai.packageName
                }
                out.add(InstalledApp(label, ai.packageName, ai.name))
            }
        }

        collectIntent(Intent.CATEGORY_LAUNCHER)
        collectIntent(Intent.CATEGORY_INFO)

        // Rattrape les WebAPK et applications sans activité LAUNCHER classique mais lançables
        try {
            val allApps = pm.getInstalledApplications(0)
            for (appInfo in allApps) {
                val pkg = appInfo.packageName ?: continue
                if (pkg in seen) continue
                val launch = try {
                    pm.getLaunchIntentForPackage(pkg)
                } catch (_: Exception) {
                    null
                } ?: continue
                if (!seen.add(pkg)) continue
                val label = try {
                    pm.getApplicationLabel(appInfo).toString().trim().ifEmpty { pkg }
                } catch (_: Exception) {
                    pkg
                }
                val actName = launch.component?.className ?: ""
                out.add(InstalledApp(label, pkg, actName))
            }
        } catch (_: Exception) {
        }

        return out.sortedBy { normalize(it.label) }
    }

    /** Noms usuels & variantes phonétiques -> paquets réels (sans substituts trompeurs). */
    private val aliases: Map<String, List<String>> = mapOf(
        "suno" to listOf("com.suno.android", "ai.suno.app", "com.suno.app"),
        "souno" to listOf("com.suno.android", "ai.suno.app", "com.suno.app"),
        "sous nos" to listOf("com.suno.android", "ai.suno.app", "com.suno.app"),
        "su no" to listOf("com.suno.android", "ai.suno.app", "com.suno.app"),
        "sumo" to listOf("com.suno.android", "ai.suno.app", "com.suno.app"),
        "sunau" to listOf("com.suno.android", "ai.suno.app", "com.suno.app"),
        "fitness" to listOf("app.yanis.fitness.evolution"),
        "yanis fitness" to listOf("app.yanis.fitness.evolution"),
        "jarvis fitness" to listOf("app.yanis.fitness.evolution"),
        "chatgpt" to listOf("com.openai.chatgpt"),
        "chat gpt" to listOf("com.openai.chatgpt"),
        "tchat gpt" to listOf("com.openai.chatgpt"),
        "gemini" to listOf("com.google.android.apps.bard"),
        "claude" to listOf("com.anthropic.claude"),
        "youtube" to listOf("com.google.android.youtube"),
        "youtube music" to listOf("com.google.android.apps.youtube.music"),
        "yt music" to listOf("com.google.android.apps.youtube.music"),
        "whatsapp" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "spotify" to listOf("com.spotify.music", "com.spotify.lite"),
        "deezer" to listOf("com.deezer.android.app"),
        "shazam" to listOf("com.shazam.android"),
        "capcut" to listOf("com.lemon.lvoverseas"),
        "cap cut" to listOf("com.lemon.lvoverseas"),
        "canva" to listOf("com.canva.editor"),
        "brave" to listOf("com.brave.browser"),
        "google" to listOf("com.google.android.googlequicksearchbox"),
        "chrome" to listOf("com.android.chrome"),
        "samsung internet" to listOf("com.sec.android.app.sbrowser"),
        "navigateur" to listOf("com.sec.android.app.sbrowser", "com.brave.browser", "com.android.chrome", "org.mozilla.firefox"),
        "internet" to listOf("com.sec.android.app.sbrowser", "com.android.chrome", "com.brave.browser"),
        "mes fichiers" to listOf("com.sec.android.app.myfiles", "com.google.android.apps.nbu.files"),
        "fichiers" to listOf("com.sec.android.app.myfiles", "com.google.android.apps.nbu.files"),
        "galaxy wearable" to listOf("com.samsung.android.app.watchmanager"),
        "wearable" to listOf("com.samsung.android.app.watchmanager"),
        "samsung health" to listOf("com.sec.android.app.shealth"),
        "sante" to listOf("com.sec.android.app.shealth"),
        "gmail" to listOf("com.google.android.gm"),
        "mail" to listOf("com.sfr.android.mail", "com.google.android.gm", "com.microsoft.office.outlook", "com.samsung.android.email.provider"),
        "courriel" to listOf("com.sfr.android.mail", "com.google.android.gm", "com.microsoft.office.outlook"),
        "sfr mail" to listOf("com.sfr.android.mail"),
        "maps" to listOf("com.google.android.apps.maps"),
        "google maps" to listOf("com.google.android.apps.maps"),
        "plan" to listOf("com.google.android.apps.maps"),
        "waze" to listOf("com.waze"),
        "photos" to listOf("com.google.android.apps.photos", "com.sec.android.gallery3d"),
        "google photos" to listOf("com.google.android.apps.photos"),
        "galerie" to listOf("com.sec.android.gallery3d", "com.samsung.android.gallery3d", "com.google.android.apps.photos"),
        "appareil photo" to listOf("com.sec.android.app.camera", "com.samsung.android.camera", "com.google.android.GoogleCamera"),
        "camera" to listOf("com.sec.android.app.camera", "com.samsung.android.camera", "com.google.android.GoogleCamera"),
        "telephone" to listOf("com.samsung.android.dialer", "com.google.android.dialer", "com.android.dialer"),
        "appels" to listOf("com.samsung.android.dialer", "com.google.android.dialer"),
        "messages" to listOf("com.samsung.android.messaging", "com.google.android.apps.messaging", "com.android.mms"),
        "sms" to listOf("com.samsung.android.messaging", "com.google.android.apps.messaging"),
        "telegram" to listOf("org.telegram.messenger"),
        "instagram" to listOf("com.instagram.android"),
        "facebook" to listOf("com.facebook.katana"),
        "messenger" to listOf("com.facebook.orca"),
        "tiktok" to listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"),
        "netflix" to listOf("com.netflix.mediaclient"),
        "parametres" to listOf("com.android.settings"),
        "reglages" to listOf("com.android.settings"),
        "calculatrice" to listOf("com.sec.android.app.popupcalculator", "com.google.android.calculator"),
        "rappels" to listOf("com.samsung.android.app.reminder", "com.samsung.android.calendar", "com.google.android.calendar"),
        "rappel" to listOf("com.samsung.android.app.reminder", "com.samsung.android.calendar", "com.google.android.calendar"),
        "reminder" to listOf("com.samsung.android.app.reminder", "com.samsung.android.calendar", "com.google.android.calendar"),
        "agenda" to listOf("com.samsung.android.calendar", "com.google.android.calendar"),
        "calendrier" to listOf("com.samsung.android.calendar", "com.google.android.calendar"),
        "horloge" to listOf("com.sec.android.app.clockpackage", "com.google.android.deskclock"),
        "notes" to listOf("com.samsung.android.app.notes", "com.google.android.keep"),
        "samsung notes" to listOf("com.samsung.android.app.notes"),
        "banque" to listOf("fr.creditagricole.androidapp", "com.sg.mobile", "com.bnpparibas.mobile"),
        "snapchat" to listOf("com.snapchat.android"),
        "discord" to listOf("com.discord"),
        "smartthings" to listOf("com.samsung.android.oneconnect"),
        "telecommande" to listOf("com.samsung.android.oneconnect"),
        "handisport" to listOf("com.yanis.handisport"),
        "yanis handisport" to listOf("com.yanis.handisport"),
        "suivi handisport" to listOf("com.yanis.handisport")
    )

    private val GENERIC_PKG_SEGMENTS = setOf(
        "com", "org", "net", "fr", "io", "ai", "app", "apps", "android",
        "google", "samsung", "sec", "mobile", "client", "player", "music", "studio"
    )

    /**
     * Retrouve une application réellement installée à partir d'un nom PARLÉ ou ÉCRIT.
     * Ne renvoie JAMAIS une autre application approximative si le nom demandé est absent.
     */
    fun find(ctx: Context, spokenRaw: String): InstalledApp? {
        val q = cleanSpokenQuery(spokenRaw)
        if (q.isBlank()) return null
        val apps = installed(ctx)
        if (apps.isEmpty()) return null

        val qCompact = compact(q)

        // 1) Libellé exact (avec ou sans espaces : « You Tube » == « YouTube », « su no » == « Suno »)
        apps.firstOrNull { normalize(it.label) == q }?.let { return it }
        if (qCompact.length >= 3) {
            apps.firstOrNull { compact(it.label) == qCompact }?.let { return it }
        }

        // 2) Alias exact connu (vérifie que le paquet cible est réellement installé)
        aliases[q]?.let { pkgs ->
            for (pkg in pkgs) apps.firstOrNull { it.packageName == pkg }?.let { return it }
        }

        // 3) Mot entier exact dans le libellé (ex. « notes » -> « Samsung Notes », mais jamais sous-chaîne accidentelle)
        val qWords = q.split(' ').filter { it.isNotEmpty() }
        if (qWords.isNotEmpty()) {
            val wholeWordMatches = apps.filter { app ->
                val lWords = normalize(app.label).split(' ').filter { it.isNotEmpty() }
                qWords.all { qw -> lWords.any { lw -> lw == qw } }
            }
            if (wholeWordMatches.isNotEmpty()) {
                return wholeWordMatches.minByOrNull { normalize(it.label).length }
            }
        }

        // 4) Début du libellé (au moins 4 caractères : ex. « insta » -> « Instagram »)
        if (q.length >= 4) {
            apps.firstOrNull { normalize(it.label).startsWith(q) }?.let { return it }
        }

        // 5) Correspondance phonétique française exacte sur le nom complet de l'application
        //    (ex. « sous nos » / « souno » -> « suno » == « Suno », « chazam » == « Shazam »)
        val qPhon = phoneticKey(q)
        if (qPhon.length >= 3) {
            apps.firstOrNull { phoneticKey(it.label) == qPhon }?.let { return it }
            // Et sur la table d'alias : si la phonétique correspond à un alias dont le paquet est installé
            for ((alias, pkgs) in aliases) {
                if (phoneticKey(alias) == qPhon) {
                    for (pkg in pkgs) apps.firstOrNull { it.packageName == pkg }?.let { return it }
                }
            }
        }

        // 6) Tolérance d'orthographe / dictée vocale STRICTE (distance de Levenshtein <= 1 pour 4..6 lettres,
        //    <= 2 pour 7+ lettres, même initiale phonétique obligatoire pour interdire tout faux positif)
        if (qCompact.length >= 4) {
            val maxDist = if (qCompact.length >= 7) 2 else 1
            var bestApp: InstalledApp? = null
            var bestDist = Int.MAX_VALUE
            for (app in apps) {
                val lCompact = compact(app.label)
                if (lCompact.length < 3) continue
                if (abs(lCompact.length - qCompact.length) > maxDist) continue
                // Même première lettre (ou même initiale phonétique c/k, s/c, f/p)
                val pApp = phoneticKey(app.label)
                if (pApp.isEmpty() || qPhon.isEmpty() || pApp[0] != qPhon[0]) continue

                val d = minOf(
                    levenshtein(qCompact, lCompact),
                    levenshtein(qPhon, pApp)
                )
                if (d <= maxDist && d < bestDist) {
                    bestDist = d
                    bestApp = app
                }
            }
            if (bestApp != null) return bestApp
        }

        // 7) Nom de paquet explicite (uniquement sur un segment distinctif du paquet, jamais « music » ou « google »)
        if (qCompact.length >= 4 && qCompact !in GENERIC_PKG_SEGMENTS) {
            apps.firstOrNull { app ->
                val segments = app.packageName.lowercase(Locale.ROOT).split('.')
                    .filter { it !in GENERIC_PKG_SEGMENTS }
                segments.any { seg -> seg == qCompact }
            }?.let { return it }
        }

        return null
    }

    internal fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)
        for (i in a.indices) {
            curr[0] = i + 1
            for (j in b.indices) {
                val cost = if (a[i] == b[j]) 0 else 1
                curr[j + 1] = minOf(
                    curr[j] + 1,
                    prev[j + 1] + 1,
                    prev[j] + cost
                )
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[b.length]
    }

    /** Suggestions quand rien ne correspond : 3 noms proches réellement semblables. */
    fun suggestions(ctx: Context, spoken: String, max: Int = 3): List<String> {
        val q = cleanSpokenQuery(spoken)
        if (q.isBlank()) return emptyList()
        return installed(ctx)
            .map { it.label to score(q, normalize(it.label)) }
            .filter { it.second >= 0.45f }
            .sortedByDescending { it.second }
            .take(max)
            .map { it.first }
    }

    private fun score(q: String, label: String): Float {
        if (q.isBlank() || label.isBlank()) return 0f
        if (label == q) return 1f
        if (label.startsWith(q)) return 0.9f
        if (label.contains(q) && q.length >= 4) return 0.75f
        val qp = phoneticKey(q)
        val lp = phoneticKey(label)
        if (qp.length >= 4 && lp.length >= 4) {
            val dist = levenshtein(qp, lp)
            val maxLen = maxOf(qp.length, lp.length)
            val sim = 1f - (dist.toFloat() / maxLen.toFloat())
            if (sim >= 0.65f) return sim
        }
        val qw = q.split(' ').filter { it.length >= 3 }.toSet()
        val lw = label.split(' ').filter { it.length >= 3 }.toSet()
        val inter = qw.intersect(lw)
        if (inter.isEmpty()) return 0f
        return 0.55f * inter.size.toFloat() / maxOf(qw.size, lw.size).toFloat()
    }

    /** Vérifie qu'un paquet est encore lançable (relu après lancement). */
    fun isLaunchable(ctx: Context, pkg: String): Boolean = try {
        ctx.packageManager.getLaunchIntentForPackage(pkg) != null
    } catch (_: Exception) {
        false
    }
}

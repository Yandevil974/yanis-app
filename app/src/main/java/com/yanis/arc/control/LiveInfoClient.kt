package com.yanis.arc.control

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.yanis.arc.data.wmoLabel
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * v84 — Outils d'information en temps réel SANS clé API supplémentaire et SANS `groq/compound` :
 *
 *  1) [weather] : interroge Open-Meteo (géocodage mondial + position GPS réelle / Le Tampon)
 *     et renvoie la météo actuelle + les prévisions sur 3 jours en français parlé.
 *  2) [liveWebAnswer] : interroge en direct le Web francophone (DuckDuckGo HTML, Yahoo FR,
 *     Google Actualités RSS, Wikipédia FR) + extrait le texte lisible des meilleures pages
 *     trouvées pour que Qwen3.8 27B (Groq) puisse répondre oralement aux questions d'actualité,
 *     de programme cinéma, d'horaires ou de résultats récents.
 *
 * Toutes les requêtes réseau s'exécutent dans un pool d'arrière-plan borné en temps,
 * donc jamais sur le thread principal Android (`NetworkOnMainThreadException` impossible).
 */
object LiveInfoClient {

    private val ioPool = Executors.newCachedThreadPool()

    private const val BROWSER_UA =
        "Mozilla/5.0 (Linux; Android 14; SM-F946B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private val REUNION_CITIES = setOf(
        "saint pierre", "st pierre", "saint denis", "st denis", "saint paul", "st paul",
        "le tampon", "tampon", "saint louis", "st louis", "saint leu", "st leu",
        "saint andre", "st andre", "saint benoit", "st benoit", "saint joseph", "st joseph",
        "sainte marie", "ste marie", "sainte suzanne", "ste suzanne", "sainte rose",
        "la possession", "le port", "l etang sale", "etang sale", "petite ile",
        "entre deux", "cilaos", "salazie", "bras panon", "plaine des palmistes",
        "plaine des cafres", "trois bassins", "les avirons"
    )

    // ------------------------------------------------------------------
    // 1. MÉTÉO TEMPS RÉEL (Open-Meteo, gratuit, zéro clé)
    // ------------------------------------------------------------------

    fun weather(ctx: Context, rawCity: String): ActionResult {
        return try {
            val future = ioPool.submit(Callable { fetchWeatherBlocking(ctx, rawCity) })
            future.get(12, TimeUnit.SECONDS)
        } catch (e: Exception) {
            ActionResult.failed(
                spoken = "Je n'ai pas pu récupérer la météo en direct. Vérifiez la connexion Internet.",
                technical = "LiveInfoClient.weather: ${e.javaClass.simpleName}: ${e.message}"
            )
        }
    }

    private data class GeoTarget(val lat: Double, val lon: Double, val label: String)

    private fun fetchWeatherBlocking(ctx: Context, rawCity: String): ActionResult {
        val cleaned = rawCity.trim()
            .replace(Regex("^(?:a|à|au|aux|de|du|des|sur|pour|dans)\\s+", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\b(aujourd'hui|demain|ce soir|cette semaine|maintenant|en ce moment|dehors|ici)\\b", RegexOption.IGNORE_CASE), "")
            .trim(' ', '?', '.', '!', ',')

        val target = if (cleaned.isNotEmpty()) {
            geocodeCity(cleaned) ?: return ActionResult.failed(
                spoken = "Je n'ai pas trouvé la ville « $cleaned » pour la météo.",
                technical = "Open-Meteo geocoding empty for '$cleaned'"
            )
        } else {
            resolveDeviceLocation(ctx)
        }

        val url = "https://api.open-meteo.com/v1/forecast" +
                "?latitude=${target.lat}&longitude=${target.lon}" +
                "&current=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,weather_code" +
                "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                "&timezone=auto&forecast_days=3"

        val body = httpGet(url, timeoutMs = 8_000)
            ?: return ActionResult.failed(
                spoken = "Le service météo ne répond pas pour le moment.",
                technical = "HTTP null from api.open-meteo.com"
            )

        val root = JSONObject(body)
        val cur = root.optJSONObject("current")
            ?: return ActionResult.failed(
                spoken = "Données météo incomplètes reçues.",
                technical = "Missing 'current' in Open-Meteo JSON"
            )

        val temp = cur.optDouble("temperature_2m", 0.0).roundToInt()
        val feels = cur.optDouble("apparent_temperature", temp.toDouble()).roundToInt()
        val hum = cur.optInt("relative_humidity_2m", 0)
        val wind = cur.optDouble("wind_speed_10m", 0.0).roundToInt()
        val code = cur.optInt("weather_code", 0)
        val cond = wmoLabel(code).lowercase(Locale.FRENCH)

        val daily = root.optJSONObject("daily")
        val maxArr = daily?.optJSONArray("temperature_2m_max")
        val minArr = daily?.optJSONArray("temperature_2m_min")
        val codeArr = daily?.optJSONArray("weather_code")
        val rainArr = daily?.optJSONArray("precipitation_probability_max")

        val todaySummary = if (maxArr != null && minArr != null && maxArr.length() > 0) {
            val min0 = minArr.optDouble(0).roundToInt()
            val max0 = maxArr.optDouble(0).roundToInt()
            val rain0 = rainArr?.optInt(0, -1) ?: -1
            val rainPart = if (rain0 >= 0) ", risque de pluie $rain0 pour cent" else ""
            "Aujourd'hui de $min0 à $max0 degrés$rainPart."
        } else ""

        val tomorrowSummary = if (maxArr != null && minArr != null && codeArr != null && maxArr.length() > 1) {
            val min1 = minArr.optDouble(1).roundToInt()
            val max1 = maxArr.optDouble(1).roundToInt()
            val cond1 = wmoLabel(codeArr.optInt(1, 0)).lowercase(Locale.FRENCH)
            val rain1 = rainArr?.optInt(1, -1) ?: -1
            val rainPart = if (rain1 >= 0) ", pluie $rain1 %" else ""
            "Demain : $cond1, de $min1 à $max1 degrés$rainPart."
        } else ""

        val dayAfterSummary = if (maxArr != null && minArr != null && codeArr != null && maxArr.length() > 2) {
            val min2 = minArr.optDouble(2).roundToInt()
            val max2 = maxArr.optDouble(2).roundToInt()
            val cond2 = wmoLabel(codeArr.optInt(2, 0)).lowercase(Locale.FRENCH)
            "Après-demain : $cond2, de $min2 à $max2 degrés."
        } else ""

        val locPhrase = formatFrenchLocative(target.label)
        val spoken = "$locPhrase, il fait actuellement $temp degrés, ressenti $feels, $cond, " +
                "vent à $wind kilomètres heure, humidité $hum pour cent. " +
                "$todaySummary $tomorrowSummary".replace(Regex("\\s+"), " ").trim()

        val technical = buildString {
            append("MÉTÉO EN DIRECT (${target.label}) : ")
            append("Actuellement ${temp}°C (ressenti ${feels}°C), $cond, vent ${wind} km/h, humidité ${hum}%. ")
            if (todaySummary.isNotEmpty()) append("$todaySummary ")
            if (tomorrowSummary.isNotEmpty()) append("$tomorrowSummary ")
            if (dayAfterSummary.isNotEmpty()) append(dayAfterSummary)
        }

        return ActionResult.done(
            spoken = spoken,
            technical = technical,
            verified = true,
            isInfoOnly = true
        )
    }

    private fun formatFrenchLocative(city: String): String {
        val trimmed = city.trim()
        return when {
            trimmed.equals("votre position", ignoreCase = true) -> "À votre position actuelle"
            trimmed.startsWith("Le ", ignoreCase = true) -> "Au ${trimmed.substring(3)}"
            trimmed.startsWith("Les ", ignoreCase = true) -> "Aux ${trimmed.substring(4)}"
            else -> "À $trimmed"
        }
    }

    private fun geocodeCity(query: String): GeoTarget? {
        val normQuery = AppCatalog.normalize(query)
        val preferReunion = normQuery in REUNION_CITIES || normQuery.contains("reunion")
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=5&language=fr&format=json"
        val body = httpGet(url, timeoutMs = 6_000) ?: return null
        val results = JSONObject(body).optJSONArray("results") ?: return null
        if (results.length() == 0) return null

        var chosen = results.getJSONObject(0)
        if (preferReunion) {
            for (i in 0 until results.length()) {
                val cand = results.optJSONObject(i) ?: continue
                val cc = cand.optString("country_code", "")
                val admin1 = cand.optString("admin1", "")
                if (cc.equals("RE", ignoreCase = true) || admin1.contains("Réunion", ignoreCase = true)) {
                    chosen = cand
                    break
                }
            }
        }
        val name = chosen.optString("name", query)
        val country = chosen.optString("country", "")
        val label = if (country.isNotBlank() && !country.equals("France", ignoreCase = true) &&
            !country.contains("Réunion", ignoreCase = true)
        ) "$name ($country)" else name
        return GeoTarget(chosen.getDouble("latitude"), chosen.getDouble("longitude"), label)
    }

    private fun resolveDeviceLocation(ctx: Context): GeoTarget {
        val coarse = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        val fine = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        if (coarse || fine) {
            val loc = runCatching {
                val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
                val providers = mutableListOf<String>()
                if (fine) providers += LocationManager.GPS_PROVIDER
                if (coarse) providers += LocationManager.NETWORK_PROVIDER
                providers.firstNotNullOfOrNull { p -> lm.getLastKnownLocation(p) }
            }.getOrNull()
            if (loc != null) {
                val cityName = runCatching {
                    @Suppress("DEPRECATION")
                    Geocoder(ctx, Locale.FRENCH).getFromLocation(loc.latitude, loc.longitude, 1)
                        ?.firstOrNull()?.locality
                }.getOrNull()?.takeIf { it.isNotBlank() } ?: "votre position"
                return GeoTarget(loc.latitude, loc.longitude, cityName)
            }
        }
        return GeoTarget(-21.2783, 55.5153, "Le Tampon")
    }

    // ------------------------------------------------------------------
    // 2. RECHERCHE WEB EN DIRECT & LECTURE DE PAGES (zéro clé, sans groq/compound)
    // ------------------------------------------------------------------

    private data class WebHit(val title: String, val url: String, val snippet: String)

    /** Flux structuré ESPN pour le prochain match des Spurs, si disponible et cohérent. */
    fun nextSpursGame(): String? {
        val json = httpGet("https://site.api.espn.com/apis/site/v2/sports/basketball/nba/teams/24", timeoutMs = 8_000, maxBytes = 500_000)
            ?: return null
        return NbaNextGame.parseSpurs(json, java.time.Instant.now(), java.time.ZoneId.systemDefault())
    }

    fun liveWebAnswer(ctx: Context, rawQuery: String): ActionResult {
        val q = rawQuery.trim()
        if (q.isEmpty()) {
            return ActionResult.failed(
                spoken = "Précisez ce que vous voulez que je cherche en direct.",
                technical = "liveWebAnswer empty query"
            )
        }
        return try {
            val future = ioPool.submit(Callable { fetchLiveWebBlocking(ctx, q) })
            future.get(15, TimeUnit.SECONDS)
        } catch (e: Exception) {
            ActionResult.failed(
                spoken = "La recherche Web en direct a mis trop de temps à répondre.",
                technical = "LiveInfoClient.liveWebAnswer timeout/error: ${e.javaClass.simpleName}"
            )
        }
    }

    private fun fetchLiveWebBlocking(ctx: Context, rawQuery: String): ActionResult {
        val enrichedQuery = enrichLocalQueryIfNeeded(ctx, rawQuery)

        val hits = ArrayList<WebHit>()
        // 1) DuckDuckGo HTML (résultats Web organiques)
        runCatching { hits.addAll(searchDuckDuckGoHtml(enrichedQuery)) }
        // 2) Secours Yahoo Recherche FR si DuckDuckGo n'a rien renvoyé
        if (hits.isEmpty()) {
            runCatching { hits.addAll(searchYahooFr(enrichedQuery)) }
        }
        // 3) Google Actualités RSS (ultra-fiable, daté à la minute, zéro CAPTCHA)
        val newsItems = runCatching { searchGoogleNewsRss(enrichedQuery) }.getOrDefault(emptyList())
        // 4) Secours Wikipédia FR si question factuelle/encyclopédique
        val wikiItems = if (hits.isEmpty() && newsItems.isEmpty()) {
            runCatching { searchWikipediaFr(rawQuery) }.getOrDefault(emptyList())
        } else emptyList()

        // Lecture directe du texte des 2 meilleures pages Web organiques
        val pageExcerpts = ArrayList<String>()
        val candidateUrls = hits.map { it.url }
            .filter { it.startsWith("http") && !it.contains("youtube.com") && !it.contains("facebook.com") }
            .distinct()
            .take(2)
        for (u in candidateUrls) {
            val excerpt = runCatching { fetchReadablePageExcerpt(u, maxChars = 1200) }.getOrNull()
            if (!excerpt.isNullOrBlank()) {
                pageExcerpts.add("Contenu lu sur $u : $excerpt")
            }
        }

        if (hits.isEmpty() && newsItems.isEmpty() && wikiItems.isEmpty() && pageExcerpts.isEmpty()) {
            return ActionResult.failed(
                spoken = "Je n'ai pas pu lire de résultats Web en direct pour « $rawQuery ». " +
                        "Dites « cherche $rawQuery » si vous voulez que j'ouvre la page Google à l'écran.",
                technical = "live_web_answer: 0 results across DDG/Yahoo/News/Wiki"
            )
        }

        val report = StringBuilder()
        report.append("RÉSULTATS WEB EN DIRECT POUR « ").append(enrichedQuery).append(" » :\n")
        hits.take(5).forEachIndexed { idx, h ->
            report.append(idx + 1).append(". ").append(h.title)
            if (h.snippet.isNotBlank()) report.append(" — ").append(h.snippet)
            if (h.url.isNotBlank()) report.append(" (").append(h.url).append(")")
            report.append("\n")
        }
        if (newsItems.isNotEmpty()) {
            report.append("ACTUALITÉS RÉCENTES :\n")
            newsItems.take(4).forEach { n -> report.append("- ").append(n).append("\n") }
        }
        if (wikiItems.isNotEmpty()) {
            report.append("REPÈRES :\n")
            wikiItems.take(2).forEach { w -> report.append("- ").append(w).append("\n") }
        }
        if (pageExcerpts.isNotEmpty()) {
            report.append("EXTRAITS DES PAGES CONSULTÉES :\n")
            pageExcerpts.forEach { p -> report.append(p).append("\n") }
        }

        val fallbackSpoken = when {
            hits.isNotEmpty() -> {
                val first = hits.first()
                "${first.title}. ${first.snippet}".take(280)
            }
            newsItems.isNotEmpty() -> newsItems.take(2).joinToString(". ").take(280)
            wikiItems.isNotEmpty() -> wikiItems.first().take(280)
            else -> "J'ai consulté les pages Web correspondantes."
        }

        return ActionResult.done(
            spoken = fallbackSpoken,
            technical = report.toString().take(3600),
            verified = true,
            isInfoOnly = true
        )
    }

    /**
     * Si l'utilisateur demande un service de proximité (« programme cinéma », « pharmacie de garde »,
     * « films à l'affiche ») sans préciser de ville, on enrichit avec sa localité réelle (ex. Le Tampon / Saint-Pierre).
     */
    private fun enrichLocalQueryIfNeeded(ctx: Context, q: String): String {
        val norm = AppCatalog.normalize(q)
        val isLocalTopic = Regex("\\b(cinema|cinemas|film|films|affiche|seance|seances|pharmacie|horaire|horaires)\\b")
            .containsMatchIn(norm)
        if (!isLocalTopic) return q
        val mentionsPlace = REUNION_CITIES.any { norm.contains(it) } ||
                Regex("\\b(reunion|paris|lyon|marseille|toulouse|bordeaux|lille|nantes|france)\\b").containsMatchIn(norm)
        if (mentionsPlace) return q
        val loc = resolveDeviceLocation(ctx).label
        return if (loc.equals("Le Tampon", ignoreCase = true) || loc.equals("votre position", ignoreCase = true)) {
            "$q Le Tampon Saint-Pierre La Réunion"
        } else {
            "$q $loc"
        }
    }

    private fun searchDuckDuckGoHtml(query: String): List<WebHit> {
        val postBody = "q=" + URLEncoder.encode(query, "UTF-8") + "&kl=fr-fr"
        val conn = (URL("https://html.duckduckgo.com/html/").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 6_000
            readTimeout = 7_000
            doOutput = true
            setRequestProperty("User-Agent", BROWSER_UA)
            setRequestProperty("Accept", "text/html,application/xhtml+xml")
            setRequestProperty("Accept-Language", "fr-FR,fr;q=0.9")
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        }
        val html = try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(postBody) }
            if (conn.responseCode !in 200..299) return emptyList()
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
        } finally {
            runCatching { conn.disconnect() }
        }

        val out = ArrayList<WebHit>()
        val blockRegex = Regex(
            "<a[^>]*class=\"[^\"]*result__a[^\"]*\"[^>]*href=\"([^\"]+)\"[^>]*>([\\s\\S]*?)</a>[\\s\\S]{0,1200}?" +
                    "(?:class=\"[^\"]*result__snippet[^\"]*\"[^>]*>([\\s\\S]*?)</(?:a|div|span)>)",
            RegexOption.IGNORE_CASE
        )
        for (m in blockRegex.findAll(html)) {
            val rawHref = htmlDecode(m.groupValues[1])
            val realUrl = extractDdgTargetUrl(rawHref)
            val title = stripHtml(m.groupValues[2])
            val snippet = stripHtml(m.groupValues[3])
            if (title.isNotBlank()) {
                out.add(WebHit(title, realUrl, snippet))
                if (out.size >= 5) break
            }
        }
        return out
    }

    private fun extractDdgTargetUrl(href: String): String {
        val uddg = Regex("[?&]uddg=([^&]+)").find(href)?.groupValues?.get(1)
        if (uddg != null) {
            return runCatching { URLDecoder.decode(uddg, "UTF-8") }.getOrDefault(href)
        }
        return if (href.startsWith("//")) "https:$href" else href
    }

    private fun searchYahooFr(query: String): List<WebHit> {
        val url = "https://fr.search.yahoo.com/search?p=" + URLEncoder.encode(query, "UTF-8") + "&ei=UTF-8"
        val html = httpGet(url, timeoutMs = 6_500) ?: return emptyList()
        val out = ArrayList<WebHit>()
        val itemRegex = Regex(
            "<h3[^>]*>[\\s\\S]{0,300}?<a[^>]*href=\"([^\"]+)\"[^>]*>([\\s\\S]*?)</a>[\\s\\S]{0,300}?</h3>" +
                    "[\\s\\S]{0,900}?(?:class=\"[^\"]*compText[^\"]*\"[^>]*>([\\s\\S]*?)</div>)",
            RegexOption.IGNORE_CASE
        )
        for (m in itemRegex.findAll(html)) {
            val rawHref = htmlDecode(m.groupValues[1])
            val ru = Regex("/RU=([^/]+)/").find(rawHref)?.groupValues?.get(1)
            val realUrl = if (ru != null) runCatching { URLDecoder.decode(ru, "UTF-8") }.getOrDefault(rawHref) else rawHref
            val title = stripHtml(m.groupValues[2])
            val snippet = stripHtml(m.groupValues[3])
            if (title.isNotBlank() && !realUrl.contains("yahoo.com")) {
                out.add(WebHit(title, realUrl, snippet))
                if (out.size >= 5) break
            }
        }
        return out
    }

    private fun searchGoogleNewsRss(query: String): List<String> {
        val url = "https://news.google.com/rss/search?q=" +
                URLEncoder.encode(query, "UTF-8") + "&hl=fr&gl=FR&ceid=FR:fr"
        val xml = httpGet(url, timeoutMs = 6_000) ?: return emptyList()
        val out = ArrayList<String>()
        val itemRegex = Regex("<item>([\\s\\S]*?)</item>", RegexOption.IGNORE_CASE)
        for (m in itemRegex.findAll(xml)) {
            val block = m.groupValues[1]
            val title = Regex("<title>([\\s\\S]*?)</title>").find(block)?.groupValues?.get(1)
                ?.let { stripHtml(htmlDecode(it)) }.orEmpty()
            val pubDate = Regex("<pubDate>([\\s\\S]*?)</pubDate>").find(block)?.groupValues?.get(1)
                ?.trim()?.take(16).orEmpty()
            if (title.isNotBlank()) {
                out.add(if (pubDate.isNotBlank()) "$title ($pubDate)" else title)
                if (out.size >= 5) break
            }
        }
        return out
    }

    private fun searchWikipediaFr(query: String): List<String> {
        val url = "https://fr.wikipedia.org/w/api.php?action=query&list=search&srsearch=" +
                URLEncoder.encode(query, "UTF-8") + "&utf8=1&format=json&srlimit=3"
        val json = httpGet(url, timeoutMs = 5_000) ?: return emptyList()
        val arr = JSONObject(json).optJSONObject("query")?.optJSONArray("search") ?: JSONArray()
        val out = ArrayList<String>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val t = o.optString("title", "")
            val sn = stripHtml(o.optString("snippet", ""))
            if (t.isNotBlank()) out.add("$t : $sn")
        }
        return out
    }

    private fun fetchReadablePageExcerpt(url: String, maxChars: Int): String? {
        val html = httpGet(url, timeoutMs = 5_500, maxBytes = 140_000) ?: return null
        val cleaned = html
            .replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<svg[\\s\\S]*?</svg>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<nav[\\s\\S]*?</nav>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<footer[\\s\\S]*?</footer>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<header[\\s\\S]*?</header>", RegexOption.IGNORE_CASE), " ")
        val text = stripHtml(cleaned)
        return text.takeIf { it.length >= 60 }?.take(maxChars)
    }

    private fun httpGet(url: String, timeoutMs: Int, maxBytes: Int = 220_000): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                setRequestProperty("User-Agent", BROWSER_UA)
                setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                setRequestProperty("Accept-Language", "fr-FR,fr;q=0.9")
            }
            if (conn.responseCode !in 200..299) return null
            val sb = StringBuilder()
            val buf = CharArray(4096)
            var total = 0
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                while (total < maxBytes) {
                    val n = reader.read(buf)
                    if (n <= 0) break
                    sb.append(buf, 0, n)
                    total += n
                }
            }
            sb.toString()
        } catch (_: Exception) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun stripHtml(s: String): String =
        htmlDecode(
            s.replace(Regex("<!\\[CDATA\\[([\\s\\S]*?)]]>"), "$1")
                .replace(Regex("<[^>]+>"), " ")
        ).replace(Regex("\\s+"), " ").trim()

    private fun htmlDecode(s: String): String =
        s.replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace("&eacute;", "é")
            .replace("&egrave;", "è")
            .replace("&ecirc;", "ê")
            .replace("&agrave;", "à")
            .replace("&acirc;", "â")
            .replace("&ocirc;", "ô")
            .replace("&ucirc;", "û")
            .replace("&ccedil;", "ç")
            .replace("&rsquo;", "'")
            .replace("&lsquo;", "'")
            .replace("&ndash;", "-")
            .replace("&mdash;", "-")
            .replace(Regex("&#(\\d+);")) { m ->
                val code = m.groupValues[1].toIntOrNull()
                if (code != null && code in 32..65535) code.toChar().toString() else ""
            }
}

package com.yanis.handisport

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.Normalizer
import java.time.LocalDate
import java.time.Period
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToLong

object HandisportEngine {

    data class DiscMeta(
        val key: String,
        val name: String,
        val unit: String,
        val dir: String, // "up" or "down"
        val primary: String,
        val icon: String,
    )

    val DISCIPLINES: Map<String, DiscMeta> = linkedMapOf(
        "boccia" to DiscMeta("boccia", "Boccia", "pts", "up", "points", "🎯"),
        "sarbacane" to DiscMeta("sarbacane", "Sarbacane", "pts", "up", "score", "🎯"),
        "developpeCouche" to DiscMeta("developpeCouche", "Développé couché", "pts", "up", "scoreJnah", "🏋️"),
        "vortex" to DiscMeta("vortex", "Lancer de Vortex", "m", "up", "distance", "🚀"),
        "balleLestee" to DiscMeta("balleLestee", "Balle lestée", "m", "up", "distance", "⚾"),
        "javelotFusee" to DiscMeta("javelotFusee", "Javelot mousse / fusée", "m", "up", "distance", "🏹"),
        "courseFauteuil50" to DiscMeta("courseFauteuil50", "Course fauteuil — 50 m", "s", "down", "temps", "♿"),
        "courseMarchee50" to DiscMeta("courseMarchee50", "Course — 50 m", "s", "down", "temps", "🏃"),
        "course100" to DiscMeta("course100", "Course — 100 m", "s", "down", "temps", "⚡"),
        "sautLongueur" to DiscMeta("sautLongueur", "Saut en longueur", "m", "up", "distance", "🦘"),
        "cyclisme200" to DiscMeta("cyclisme200", "Cyclisme — 200 m", "s", "down", "temps", "🚴"),
        "cyclisme2400" to DiscMeta("cyclisme2400", "Cyclisme — 2 400 m", "s", "down", "temps", "🚴"),
        "tricycle200" to DiscMeta("tricycle200", "Tricycle — 200 m", "s", "down", "temps", "🚲"),
        "tricycle2400" to DiscMeta("tricycle2400", "Tricycle — 2 400 m", "s", "down", "temps", "🚲"),
    )

    private val DISC_REGEXES: List<Pair<String, Regex>> = listOf(
        "courseFauteuil50" to Regex("""\b(course\s*fauteuil\s*50\s*(?:m|metres?)?|(?:course\s*)?50\s*(?:m|metres?)?\s*fauteuil|fauteuil\s*50\s*(?:m|metres?)?|sprint\s*fauteuil)\b"""),
        "courseMarchee50" to Regex("""\b(course\s*marchee?\s*50\s*m?|marche\s*50\s*m?|50\s*m?\s*marchee?|50\s*m?\s*debout|course\s*debout\s*50\s*m?|course\s*50\s*(?:metres?|m)\b(?!\s*fauteuil))\b"""),
        "course100" to Regex("""\b(course\s*100\s*m?|100\s*m\s*plat|sprint\s*100\s*m?|100\s*metres?|100m)\b"""),
        "tricycle2400" to Regex("""\b(tricycle\s*2\s*400\s*m?|2\s*400\s*m?\s*tricycle|tricycle\s*endurance)\b"""),
        "tricycle200" to Regex("""\b(tricycle\s*200\s*m?|200\s*m?\s*tricycle|tricycle\s*sprint|tricycle)\b"""),
        "cyclisme2400" to Regex("""\b(cyclisme\s*2\s*400\s*m?|velo\s*2\s*400\s*m?|handbike\s*2\s*400\s*m?|2\s*400\s*m?\s*(?:cyclisme|velo|handbike))\b"""),
        "cyclisme200" to Regex("""\b(cyclisme\s*200\s*m?|velo\s*200\s*m?|handbike\s*200\s*m?|200\s*m?\s*(?:cyclisme|velo|handbike)|cyclisme|handbike)\b"""),
        "developpeCouche" to Regex("""\b(developpe\s*couche|dev\s*couche|powerlifting|para\s*powerlifting|banc\s*jnah|jnah|dc)\b"""),
        "balleLestee" to Regex("""\b((?:lancers?|lances?)\s*(?:de\s*)?balle\s*lestee?|balle\s*lestee?|medecine\s*ball|medicine\s*ball|(?:lancers?|lances?)\s*(?:de\s*)?balle)\b"""),
        "javelotFusee" to Regex("""\b((?:lancers?|lances?)\s*(?:de\s*)?javelot(?:\s*fusee?|\s*mousse)?|javelot\s*fusee?|javelot\s*mousse|javelot|fusee)\b"""),
        "sautLongueur" to Regex("""\b(saut\s*(?:en\s*)?longueur|longueur)\b"""),
        "sarbacane" to Regex("""\b((?:tirs?\s*(?:a\s*la\s*|de\s*)?)?sarbacanes?)\b"""),
        "boccia" to Regex("""\b(boccia|bocia|botia)\b"""),
        "vortex" to Regex("""\b((?:lancers?|lances?)\s*(?:de\s*)?vortex|vortex)\b"""),
    )

    private data class JnahCoeff(val a: Double, val b: Double, val c: Double)
    private val JNAH_COEFFS = mapOf(
        "H_U14" to JnahCoeff(1.87852575732285, -1.43280517117588, 0.25082492664816),
        "H_U17" to JnahCoeff(2.13634154171901, -1.80738919626611, 0.35835555362507),
        "F_U14" to JnahCoeff(2.11779494044097, -1.74562943889123, 0.40036743897159),
        "F_U17" to JnahCoeff(2.28486090641090, -2.01373213157911, 0.47677837163668),
    )

    private val lock = Any()
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    fun addChangeListener(l: () -> Unit) { listeners.add(l) }
    fun removeChangeListener(l: () -> Unit) { listeners.remove(l) }
    private fun notifyListeners() { listeners.forEach { runCatching { it() } } }

    private fun stateFile(ctx: Context) = File(ctx.filesDir, "handisport_state.json")
    private fun backupFile(ctx: Context) = File(ctx.filesDir, "handisport_state.bak.json")

    fun norm(s: String?): String {
        if (s.isNullOrBlank()) return ""
        val decomp = Normalizer.normalize(s.lowercase(Locale.FRENCH), Normalizer.Form.NFD)
        return decomp.replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
            .replace(Regex("""['’`\-_/]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun uid(): String =
        System.currentTimeMillis().toString(36) + UUID.randomUUID().toString().replace("-", "").take(5)

    private fun todayIso(): String = LocalDate.now().toString()

    private fun fmtFr(v: Double): String {
        val rounded = (v * 100.0).roundToLong() / 100.0
        return if (rounded == rounded.toLong().toDouble()) {
            rounded.toLong().toString()
        } else {
            String.format(Locale.FRANCE, "%.2f", rounded).trimEnd('0').trimEnd(',')
        }
    }

    fun loadStateJson(ctx: Context): String = synchronized(lock) {
        val f = stateFile(ctx)
        if (f.exists()) {
            val txt = runCatching { f.readText(Charsets.UTF_8) }.getOrNull()
            if (!txt.isNullOrBlank()) return txt
        }
        val bak = backupFile(ctx)
        if (bak.exists()) {
            val txt = runCatching { bak.readText(Charsets.UTF_8) }.getOrNull()
            if (!txt.isNullOrBlank()) return txt
        }
        return ""
    }

    fun loadOrInitState(ctx: Context): JSONObject = synchronized(lock) {
        val raw = loadStateJson(ctx)
        if (raw.isNotBlank()) {
            runCatching {
                val obj = JSONObject(raw)
                if (!obj.has("athletes")) obj.put("athletes", JSONArray())
                if (!obj.has("prepa")) obj.put("prepa", JSONObject().put("seances", JSONArray()).put("programmations", JSONArray()))
                return obj
            }
        }
        return JSONObject()
            .put("athletes", JSONArray())
            .put("settings", JSONObject())
            .put("prepa", JSONObject().put("seances", JSONArray()).put("programmations", JSONArray()).put("ateliersHisto", JSONObject()))
            .put("yanisLog", JSONArray())
    }

    fun saveStateJson(ctx: Context, json: String, notifyWebView: Boolean = false) = synchronized(lock) {
        val f = stateFile(ctx)
        if (f.exists() && f.length() > 20) {
            runCatching { f.copyTo(backupFile(ctx), overwrite = true) }
        }
        val tmp = File(ctx.filesDir, "handisport_state.tmp.json")
        tmp.writeText(json, Charsets.UTF_8)
        if (!tmp.renameTo(f)) {
            f.writeText(json, Charsets.UTF_8)
            tmp.delete()
        }
        if (notifyWebView) notifyListeners()
    }

    private fun saveStateObj(ctx: Context, obj: JSONObject, notifyWebView: Boolean = true) {
        obj.put("savedAt", ZonedDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME))
        saveStateJson(ctx, obj.toString(2), notifyWebView = notifyWebView)
    }

    fun athleteDisplayName(a: JSONObject): String {
        val p = a.optString("prenom").trim()
        val n = a.optString("nom").trim()
        return "$p $n".trim().ifEmpty { "Sans nom" }
    }

    private fun enabledDiscs(a: JSONObject): List<String> {
        val dObj = a.optJSONObject("disciplines") ?: return emptyList()
        return DISCIPLINES.keys.filter { dObj.optBoolean(it, false) }
    }

    sealed class AthleteMatch {
        data class Exact(val athlete: JSONObject) : AthleteMatch()
        data class Ambiguous(val candidates: List<JSONObject>) : AthleteMatch()
        object Unknown : AthleteMatch()
    }

    private val SPOKEN_STOPWORDS = setOf(
        "enregistre","note","notes","ajoute","saisis","mets","met","rentre","inscris","pour","dans","avec","chez","par",
        "lance","lancer","lancers","lances","tir","tirs","vortex","boccia","bocia","botia","sarbacane","sarbacanes",
        "course","fauteuil","marche","marchee","debout","plat","sprint","endurance","saut","longueur",
        "balle","lestee","leste","medecine","medicine","ball","javelot","fusee","mousse","developpe","couche","jnah","powerlifting",
        "cyclisme","tricycle","velo","handbike","handisport",
        "metre","metres","centimetre","centimetres","point","points","seconde","secondes","minute","minutes","kilo","kilos",
        "poids","corps","charge","cotation","essai","essais","record","meilleur","score","temps","distance","resultat","performance",
        "date","hier","avant","aujourd","hui","aujourdhui","lundi","mardi","mercredi","jeudi","vendredi","samedi","dimanche",
        "janvier","janv","fevrier","fevr","fev","mars","avril","avr","mai","juin","juillet","juil","aout","septembre","sept","octobre","oct","novembre","nov","decembre","dec",
        "entrainement","competition","championnat","officiel","tournoi","test","evaluation","bilan",
        "gymnase","stade","piste","salle","dojo","terrain","exterieur","club","sessad","iem","lieu","jeune","jeunes","groupe",
        "virgule","demi","demie","sur","premier"
    )

    private val FR_MONTHS = mapOf(
        "janvier" to 1, "janv" to 1,
        "fevrier" to 2, "fevr" to 2, "fev" to 2,
        "mars" to 3,
        "avril" to 4, "avr" to 4,
        "mai" to 5,
        "juin" to 6,
        "juillet" to 7, "juil" to 7,
        "aout" to 8,
        "septembre" to 9, "sept" to 9,
        "octobre" to 10, "oct" to 10,
        "novembre" to 11, "nov" to 11,
        "decembre" to 12, "dec" to 12,
    )

    fun phoneticKey(word: String?): String {
        var s = norm(word).replace(" ", "")
        if (s.isEmpty()) return ""
        s = s.replace("ph", "f")
            .replace("qu", "k")
            .replace("ck", "k")
            .replace(Regex("c([aoulr])"), "k$1")
            .replace(Regex("c([eiy])"), "s$1")
            .replace(Regex("gu([eiy])"), "g$1")
            .replace(Regex("ch([lrmn])"), "k$1")
            .replace("ch", "\u0001")
            .replace("h", "")
            .replace("\u0001", "ch")
            .replace("y", "i")
            .replace("eau", "o")
            .replace("au", "o")
            .replace(Regex("(.)\\1+"), "$1")
        return s
    }

    private fun editDistLeq1(a: String, b: String): Boolean {
        if (a == b) return true
        val la = a.length
        val lb = b.length
        if (kotlin.math.abs(la - lb) > 1) return false
        var i = 0
        var j = 0
        var diffs = 0
        while (i < la && j < lb) {
            if (a[i] == b[j]) {
                i++; j++
            } else {
                diffs++
                if (diffs > 1) return false
                if (la > lb) i++ else if (lb > la) j++ else { i++; j++ }
            }
        }
        if (i < la || j < lb) diffs++
        return diffs <= 1
    }

    private fun athleteNameTokens(a: JSONObject): List<String> {
        val parts = listOf(norm(a.optString("prenom")), norm(a.optString("nom"))).filter { it.isNotBlank() }
        val out = LinkedHashSet<String>()
        for (p in parts) {
            out.add(p)
            for (w in p.split(" ")) {
                if (w.length >= 2) out.add(w)
            }
        }
        return out.toList()
    }

    fun matchAthlete(athletes: JSONArray, query: String): AthleteMatch {
        val q = norm(query)
        if (q.isBlank()) return AthleteMatch.Unknown
        val list = (0 until athletes.length()).mapNotNull { athletes.optJSONObject(it) }

        val fullExact = list.filter { a ->
            val pn = norm(a.optString("prenom") + " " + a.optString("nom"))
            val np = norm(a.optString("nom") + " " + a.optString("prenom"))
            q == pn || q == np
        }
        if (fullExact.size == 1) return AthleteMatch.Exact(fullExact[0])
        if (fullExact.size > 1) return AthleteMatch.Ambiguous(fullExact)

        val partExact = list.filter { a -> athleteNameTokens(a).contains(q) }
        if (partExact.size == 1) return AthleteMatch.Exact(partExact[0])
        if (partExact.size > 1) return AthleteMatch.Ambiguous(partExact)

        val qPh = phoneticKey(q)
        if (qPh.length >= 3) {
            val phHits = list.filter { a ->
                val pnPh = phoneticKey(a.optString("prenom") + " " + a.optString("nom"))
                val npPh = phoneticKey(a.optString("nom") + " " + a.optString("prenom"))
                qPh == pnPh || qPh == npPh || athleteNameTokens(a).any { t -> t.length >= 3 && phoneticKey(t) == qPh }
            }
            if (phHits.size == 1) return AthleteMatch.Exact(phHits[0])
            if (phHits.size > 1) return AthleteMatch.Ambiguous(phHits)
        }

        if (q.length >= 3) {
            val pref = list.filter { a ->
                val pn = norm(a.optString("prenom") + " " + a.optString("nom"))
                val np = norm(a.optString("nom") + " " + a.optString("prenom"))
                pn.startsWith(q) || np.startsWith(q) || athleteNameTokens(a).any { t ->
                    t.startsWith(q) || (q.length >= 4 && t.length >= 4 && (editDistLeq1(q, t) || (qPh.length >= 4 && editDistLeq1(qPh, phoneticKey(t)))))
                }
            }
            if (pref.size == 1) return AthleteMatch.Exact(pref[0])
            if (pref.size > 1) return AthleteMatch.Ambiguous(pref)
        }
        return AthleteMatch.Unknown
    }

    private fun findAthleteInText(athletes: JSONArray, normText: String): AthleteMatch {
        val list = (0 until athletes.length()).mapNotNull { athletes.optJSONObject(it) }
        val exactFull = list.filter { a ->
            val pn = norm(a.optString("prenom") + " " + a.optString("nom"))
            val np = norm(a.optString("nom") + " " + a.optString("prenom"))
            (pn.length >= 3 && Regex("""\b${Regex.escape(pn)}\b""").containsMatchIn(normText)) ||
                (np.length >= 3 && Regex("""\b${Regex.escape(np)}\b""").containsMatchIn(normText))
        }
        if (exactFull.size == 1) return AthleteMatch.Exact(exactFull[0])
        if (exactFull.size > 1) return AthleteMatch.Ambiguous(exactFull)

        val partHits = list.filter { a ->
            athleteNameTokens(a).any { t -> t.length >= 2 && Regex("""\b${Regex.escape(t)}\b""").containsMatchIn(normText) }
        }
        if (partHits.size == 1) return AthleteMatch.Exact(partHits[0])
        if (partHits.size > 1) return AthleteMatch.Ambiguous(partHits)

        val lineWords = normText.split(" ").filter { w -> w.length >= 3 && !w[0].isDigit() && w !in SPOKEN_STOPWORDS }
        val phHits = list.filter { a ->
            val athPhs = athleteNameTokens(a).filter { it.length >= 3 }.map { phoneticKey(it) }.filter { it.length >= 3 }.toSet()
            lineWords.any { lw ->
                val lwPh = phoneticKey(lw)
                lwPh.length >= 3 && lwPh in athPhs
            }
        }
        if (phHits.size == 1) return AthleteMatch.Exact(phHits[0])
        if (phHits.size > 1) return AthleteMatch.Ambiguous(phHits)

        val fuzzyHits = list.filter { a ->
            val athToks = athleteNameTokens(a).filter { it.length >= 4 }
            lineWords.any { lw ->
                lw.length >= 4 && athToks.any { at ->
                    (lw[0] == at[0] && editDistLeq1(lw, at)) || run {
                        val p1 = phoneticKey(lw)
                        val p2 = phoneticKey(at)
                        p1.length >= 4 && p2.length >= 4 && p1[0] == p2[0] && editDistLeq1(p1, p2)
                    }
                }
            }
        }
        if (fuzzyHits.size == 1) return AthleteMatch.Exact(fuzzyHits[0])
        if (fuzzyHits.size > 1) return AthleteMatch.Ambiguous(fuzzyHits)
        return AthleteMatch.Unknown
    }

    private fun extractAndStripDate(raw: String): Pair<String, String> {
        val today = LocalDate.now()
        var txt = raw
        val reAvantHier = Regex("""\bavant[\s\-]hier\b""", RegexOption.IGNORE_CASE)
        if (reAvantHier.containsMatchIn(txt)) {
            return today.minusDays(2).toString() to reAvantHier.replace(txt, " ")
        }
        val reHier = Regex("""\bhier\b""", RegexOption.IGNORE_CASE)
        if (reHier.containsMatchIn(txt)) {
            return today.minusDays(1).toString() to reHier.replace(txt, " ")
        }
        val reAuj = Regex("""\baujourd\s*['’]?\s*hui\b""", RegexOption.IGNORE_CASE)
        if (reAuj.containsMatchIn(txt)) {
            return today.toString() to reAuj.replace(txt, " ")
        }

        val monthRe = Regex(
            """(?:(?:\ble|\bdu|\ben\s+date\s+du|\bdate\s*:?)\s+)?(?:(?:lundi|mardi|mercredi|jeudi|vendredi|samedi|dimanche)\s+)?(?:\ble\s+)?(\b1er\b|\bpremier\b|\b[0-3]?\d)\s+(janvier|janv\.?|f[eé]vrier|f[eé]vr?\.?|mars|avril|avr\.?|mai|juin|juillet|juil\.?|ao[uû]t|septembre|sept\.?|octobre|oct\.?|novembre|nov\.?|d[eé]cembre|d[eé]c\.?)(?:\s+(20\d{2}))?\b""",
            RegexOption.IGNORE_CASE
        )
        val mMonth = monthRe.find(txt)
        if (mMonth != null) {
            val rawDay = norm(mMonth.groupValues[1])
            val day = if (rawDay == "1er" || rawDay == "premier") 1 else rawDay.toIntOrNull() ?: 0
            val mKey = norm(mMonth.groupValues[2].trimEnd('.'))
            val month = FR_MONTHS[mKey] ?: 0
            var year = mMonth.groupValues[3].toIntOrNull() ?: today.year
            val parsed = runCatching {
                var candidate = LocalDate.of(year, month, day)
                if (mMonth.groupValues[3].isBlank() && candidate.isAfter(today.plusDays(60))) {
                    year -= 1
                    candidate = LocalDate.of(year, month, day)
                }
                candidate
            }.getOrNull()
            if (parsed != null) {
                return parsed.toString() to txt.replaceRange(mMonth.range, " ")
            }
        }

        val isoRe = Regex("""(?:(?:\ble|\bdu|\bdate\s*:?)\s+)?\b(20\d{2})-(\d{1,2})-(\d{1,2})\b""", RegexOption.IGNORE_CASE)
        val mIso = isoRe.find(txt)
        if (mIso != null) {
            val parsed = runCatching {
                LocalDate.of(mIso.groupValues[1].toInt(), mIso.groupValues[2].toInt(), mIso.groupValues[3].toInt())
            }.getOrNull()
            if (parsed != null) return parsed.toString() to txt.replaceRange(mIso.range, " ")
        }

        val slashYearRe = Regex("""(?:(?:\ble|\bdu|\bdate\s*:?)\s+)?\b(\d{1,2})[\/\-](\d{1,2})[\/\-](20\d{2}|\d{2})\b""", RegexOption.IGNORE_CASE)
        val mSlash = slashYearRe.find(txt)
        if (mSlash != null) {
            val yrRaw = mSlash.groupValues[3].toInt()
            val yr = if (yrRaw < 100) 2000 + yrRaw else yrRaw
            val parsed = runCatching {
                LocalDate.of(yr, mSlash.groupValues[2].toInt(), mSlash.groupValues[1].toInt())
            }.getOrNull()
            if (parsed != null) return parsed.toString() to txt.replaceRange(mSlash.range, " ")
        }

        val shortDateRe = Regex("""\b(?:le|du|date\s*:?)\s*(\d{1,2})[\/\-](\d{1,2})\b""", RegexOption.IGNORE_CASE)
        val mShort = shortDateRe.find(txt)
        if (mShort != null) {
            val parsed = runCatching {
                LocalDate.of(today.year, mShort.groupValues[2].toInt(), mShort.groupValues[1].toInt())
            }.getOrNull()
            if (parsed != null) return parsed.toString() to txt.replaceRange(mShort.range, " ")
        }

        return today.toString() to txt
    }

    private fun normalizeSpokenMeasurements(raw: String, isTimedDisc: Boolean): String {
        var s = raw
        s = Regex("""(\d+)\s+virgule\s+(\d+)""", RegexOption.IGNORE_CASE).replace(s, "$1.$2")
        s = Regex("""(\d+)\s*(?:m|m[eè]tres?|kg|kilos?|pts?|points?|s|sec|secondes?)?\s+et\s+demie?\b""", RegexOption.IGNORE_CASE)
            .replace(s, "$1.5")

        if (isTimedDisc) {
            s = Regex("""(?<![.,\d])(\d+)\s*(?:min|minutes?|mn)\s*(\d{1,2})(?:[.,](\d+))?\s*(?:s|sec|secondes?)?\b""", RegexOption.IGNORE_CASE)
                .replace(s) { m ->
                    val mins = m.groupValues[1].toIntOrNull() ?: 0
                    val secs = m.groupValues[2].toIntOrNull() ?: 0
                    val dec = m.groupValues[3].takeIf { it.isNotEmpty() }?.let { ("0.$it").toDoubleOrNull() } ?: 0.0
                    val total = mins * 60 + secs + dec
                    "${fmtFr(total).replace(',', '.')} s"
                }
        }

        s = Regex("""(?<![.,\d])(\d+)\s*(?:m|m[eè]tres?)\s*(\d{1,2})\s*(?:cm|centim[eè]tres?)\b""", RegexOption.IGNORE_CASE)
            .replace(s) { m -> "${m.groupValues[1]}.${m.groupValues[2].padStart(2, '0')} m" }
        s = Regex("""(?<![.,\d])(\d+)m(\d{1,2})\b""", RegexOption.IGNORE_CASE)
            .replace(s) { m -> "${m.groupValues[1]}.${m.groupValues[2]} m" }
        s = Regex("""(?<![.,\d])(\d+)\s+(?:m|m[eè]tres?)\s+(\d{1,2})\b(?!\s*(?:m\b|m[eè]tres?\b|[.,]\d))""", RegexOption.IGNORE_CASE)
            .replace(s) { m ->
                val cm = m.groupValues[2]
                val frac = if (cm.length == 1) "0$cm" else cm
                "${m.groupValues[1]}.$frac m"
            }
        s = Regex("""(?<![.,\d])(\d+)\s*(?:s|sec|secondes?)\s*(\d{1,2})\b(?!\s*(?:s\b|sec\b|secondes?\b|[.,]\d))""", RegexOption.IGNORE_CASE)
            .replace(s, "$1.$2 s")
        s = Regex("""(?<![.,\d])(\d+)\s*(?:kg|kilos?)\s*(\d{1,3})\b(?!\s*(?:kg\b|kilos?\b|note\b|cotation\b|sur\b|/|x\b|\*|[.,]\d))""", RegexOption.IGNORE_CASE)
            .replace(s) { m ->
                val g = m.groupValues[2]
                val frac = if (g.length == 3) g.trimEnd('0').ifEmpty { "0" } else g
                "${m.groupValues[1]}.$frac kg"
            }
        return s
    }

    fun resolveDiscipline(queryOrText: String, athlete: JSONObject? = null): Pair<String?, List<String>> {
        val q = norm(queryOrText)
        if (q.isBlank()) return null to emptyList()
        DISCIPLINES[queryOrText]?.let { return it.key to emptyList() }
        for ((key, re) in DISC_REGEXES) {
            if (re.containsMatchIn(q)) return key to emptyList()
        }
        val act = athlete?.let { enabledDiscs(it) }.orEmpty()
        if (Regex("""\b50\s*(?:m|metres?)\b""").containsMatchIn(q)) {
            val cands = listOf("courseFauteuil50", "courseMarchee50").filter { it in act }
            return if (cands.size == 1) cands[0] to emptyList() else null to listOf("courseFauteuil50", "courseMarchee50")
        }
        if (Regex("""\b2\s*400\s*(?:m|metres?)\b""").containsMatchIn(q)) {
            val cands = listOf("cyclisme2400", "tricycle2400").filter { it in act }
            return if (cands.size == 1) cands[0] to emptyList() else null to listOf("cyclisme2400", "tricycle2400")
        }
        if (Regex("""\b200\s*(?:m|metres?)\b""").containsMatchIn(q)) {
            val cands = listOf("cyclisme200", "tricycle200").filter { it in act }
            return if (cands.size == 1) cands[0] to emptyList() else null to listOf("cyclisme200", "tricycle200")
        }
        return null to emptyList()
    }

    private fun jnahSexeNorm(s: String?): String {
        return when (s?.trim()?.lowercase(Locale.FRENCH)) {
            "f", "femme", "féminin", "feminin", "fille" -> "F"
            "h", "m", "homme", "masculin", "garçon", "garcon" -> "H"
            else -> ""
        }
    }

    private fun ageAt(dobIso: String?, refIso: String): Int? {
        if (dobIso.isNullOrBlank()) return null
        return runCatching {
            Period.between(LocalDate.parse(dobIso.take(10)), LocalDate.parse(refIso.take(10))).years
        }.getOrNull()
    }

    fun computeJnahScore(chargeKg: Double, note: Double, poidsKg: Double, sexe: String, categorie: String): Pair<Double, Double>? {
        val sx = jnahSexeNorm(sexe).ifEmpty { return null }
        val cat = if (categorie == "U17") "U17" else "U14"
        val c = JNAH_COEFFS["${sx}_$cat"] ?: return null
        if (poidsKg <= 0.0 || chargeKg <= 0.0 || note < 0.0) return null
        val x = log10(poidsKg)
        val k = 10.0.pow(c.a + c.b * x + c.c * x * x)
        val score = ((chargeKg * note * k) * 100.0).roundToLong() / 100.0
        return score to k
    }

    /** Enregistre une performance (depuis arguments structurés ou phrase naturelle YANIS). */
    fun recordFromYanis(
        ctx: Context,
        athleteQuery: String?,
        disciplineQuery: String?,
        valuesCsv: String?,
        dcChargeKg: Double?,
        dcNote: Double?,
        poidsKgArg: Double?,
        lieuArg: String?,
        typeArg: String?,
        commentArg: String?,
        rawText: String?,
    ): JSONObject = synchronized(lock) {
        val state = loadOrInitState(ctx)
        val athletes = state.optJSONArray("athletes") ?: JSONArray().also { state.put("athletes", it) }
        if (athletes.length() == 0) {
            return JSONObject().put("ok", false)
                .put("message", "Aucun sportif n'est encore enregistré dans Yanis Handisport. Ouvre d'abord Yanis Handisport pour créer ou charger tes jeunes.")
        }

        val combinedText = listOfNotNull(athleteQuery, disciplineQuery, valuesCsv, rawText).joinToString(" ")
        val normAll = norm(combinedText)

        // 1) Résolution du sportif (exact, sous-mot, phonétique Noham/Noam, distance <= 1)
        val athMatch: AthleteMatch = if (!athleteQuery.isNullOrBlank()) {
            val direct = matchAthlete(athletes, athleteQuery)
            if (direct is AthleteMatch.Unknown) findAthleteInText(athletes, normAll) else direct
        } else {
            findAthleteInText(athletes, normAll)
        }

        val athlete = when (athMatch) {
            is AthleteMatch.Exact -> athMatch.athlete
            is AthleteMatch.Ambiguous -> {
                val names = athMatch.candidates.joinToString(", ") { athleteDisplayName(it) }
                return JSONObject().put("ok", false)
                    .put("message", "Plusieurs jeunes correspondent ($names). Précise le nom complet pour enregistrer dans la bonne fiche.")
            }
            AthleteMatch.Unknown -> {
                val known = (0 until minOf(athletes.length(), 8)).mapNotNull { athletes.optJSONObject(it) }.joinToString(", ") { athleteDisplayName(it) }
                return JSONObject().put("ok", false)
                    .put("message", "Je n'ai pas trouvé ce sportif dans Yanis Handisport. Sportifs présents : $known.")
            }
        }

        // 2) Résolution de la discipline
        val (discKey, ambigDiscs) = if (!disciplineQuery.isNullOrBlank()) {
            val r = resolveDiscipline(disciplineQuery, athlete)
            if (r.first != null || r.second.isNotEmpty()) r else resolveDiscipline(combinedText, athlete)
        } else {
            resolveDiscipline(combinedText, athlete)
        }

        if (discKey == null) {
            if (ambigDiscs.isNotEmpty()) {
                val labels = ambigDiscs.mapNotNull { DISCIPLINES[it]?.name }.joinToString(" ou ")
                return JSONObject().put("ok", false)
                    .put("message", "Pour ${athleteDisplayName(athlete)}, précise s'il s'agit de : $labels.")
            }
            return JSONObject().put("ok", false)
                .put("message", "Quelle discipline dois-je enregistrer pour ${athleteDisplayName(athlete)} ? (ex : Boccia, Sarbacane, Vortex, Course 50 m fauteuil, Développé couché…)")
        }

        val meta = DISCIPLINES.getValue(discKey)
        val (datePerf, combinedNoDate) = extractAndStripDate(combinedText)
        val normalizedCombined = normalizeSpokenMeasurements(combinedNoDate, meta.dir == "down")
        val type = when {
            !typeArg.isNullOrBlank() -> typeArg
            Regex("""\b(comp[eé]tition|championnat|tournoi)\b""", RegexOption.IGNORE_CASE).containsMatchIn(normalizedCombined) -> "Compétition"
            Regex("""\b(test|[eé]valuation|bilan)\b""", RegexOption.IGNORE_CASE).containsMatchIn(normalizedCombined) -> "Test"
            else -> "Entraînement"
        }
        val lieu = lieuArg?.takeIf { it.isNotBlank() } ?: run {
            Regex("""\b(gymnase|stade|piste|salle|dojo|sessad|iem)\b""", RegexOption.IGNORE_CASE)
                .find(normalizedCombined)?.value?.replaceFirstChar { it.uppercase() } ?: ""
        }
        val comm = commentArg?.trim() ?: ""

        // Active automatiquement la discipline sur la fiche du jeune
        val discsObj = athlete.optJSONObject("disciplines") ?: JSONObject().also { athlete.put("disciplines", it) }
        val wasDisabled = !discsObj.optBoolean(discKey, false)
        discsObj.put(discKey, true)

        val perfsByDisc = athlete.optJSONObject("performances") ?: JSONObject().also { athlete.put("performances", it) }
        val discArr = perfsByDisc.optJSONArray(discKey) ?: JSONArray().also { perfsByDisc.put(discKey, it) }

        val prevVals = (0 until discArr.length()).mapNotNull { idx ->
            val v = discArr.optJSONObject(idx)?.optDouble("valeur", Double.NaN) ?: Double.NaN
            if (v.isNaN()) null else v
        }
        val prevBest = if (prevVals.isEmpty()) null else if (meta.dir == "down") prevVals.minOrNull() else prevVals.maxOrNull()

        val perfId = uid()
        val bestVal: Double
        val perfObj: JSONObject

        if (discKey == "developpeCouche") {
            val sexe = jnahSexeNorm(athlete.optString("sexe"))
            if (sexe.isEmpty()) {
                return JSONObject().put("ok", false)
                    .put("message", "Pour calculer le score JNAH au développé couché de ${athleteDisplayName(athlete)}, renseigne d'abord son sexe (Homme/Femme) dans son profil Handisport.")
            }
            val poids = when {
                poidsKgArg != null && poidsKgArg > 0 -> poidsKgArg
                else -> {
                    val mP = Regex("""poids(?:\s*de\s*corps)?\s*:?\s*(\d+(?:[.,]\d+)?)""", RegexOption.IGNORE_CASE).find(normalizedCombined)
                    mP?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()
                        ?: athlete.optString("poidsKg").replace(',', '.').toDoubleOrNull()
                        ?: athlete.optDouble("poidsKg", 0.0)
                }
            }
            if (poids <= 0.0) {
                return JSONObject().put("ok", false)
                    .put("message", "Quel est le poids de corps en kilos de ${athleteDisplayName(athlete)} pour calculer son score JNAH au développé couché ?")
            }
            var charge = dcChargeKg ?: 0.0
            var note = dcNote
            if (charge <= 0.0 || note == null) {
                val mPair = Regex("""(\d+(?:[.,]\d+)?)\s*(?:kg|kilos?)?\s*(?:note|cotation|sur\s*4|/4|x|\*)\s*([0-4](?:[.,]\d+)?)""", RegexOption.IGNORE_CASE)
                    .find(normalizedCombined)
                if (mPair != null) {
                    if (charge <= 0.0) charge = mPair.groupValues[1].replace(',', '.').toDoubleOrNull() ?: 0.0
                    if (note == null) note = mPair.groupValues[2].replace(',', '.').toDoubleOrNull()
                } else if (charge <= 0.0) {
                    val mCh = Regex("""(\d+(?:[.,]\d+)?)\s*(?:kg|kilos?)""", RegexOption.IGNORE_CASE).find(normalizedCombined)
                    if (mCh != null) charge = mCh.groupValues[1].replace(',', '.').toDoubleOrNull() ?: 0.0
                }
            }
            if (charge <= 0.0 || note == null || note < 0.0 || note > 4.0) {
                return JSONObject().put("ok", false)
                    .put("message", "Au développé couché JNAH, précise la charge en kilos ET la note technique sur 4 (par exemple : 28 kilos note 3,5).")
            }
            val ageAns = ageAt(athlete.optString("dateNaissance"), datePerf) ?: 15
            val cat = if (ageAns <= 14) "U14" else "U17"
            val (score, coeff) = computeJnahScore(charge, note, poids, sexe, cat)
                ?: return JSONObject().put("ok", false).put("message", "Calcul JNAH impossible avec ces paramètres.")
            bestVal = score
            if (athlete.optString("poidsKg").isBlank()) athlete.put("poidsKg", poids)
            val essaisArr = JSONArray()
                .put(JSONObject().put("chargeKg", charge).put("note", note))
                .put(JSONObject().put("chargeKg", 0).put("note", 0))
                .put(JSONObject().put("chargeKg", 0).put("note", 0))
            val details = JSONObject()
                .put("chargeMaximale", charge)
                .put("poidsCorps", poids)
                .put("categorieJnah", cat)
                .put("coefficient", (coeff * 100000.0).roundToLong() / 100000.0)
                .put("essai1", "${fmtFr(charge)} kg / ${fmtFr(note)}")
                .put("essai2", "")
                .put("essai3", "")
                .put("essais", essaisArr)
                .put("sexe", sexe)
                .put("observations", comm)
            perfObj = JSONObject()
                .put("id", perfId)
                .put("date", datePerf)
                .put("lieu", lieu)
                .put("type", type)
                .put("objectifSeance", "")
                .put("valeur", bestVal)
                .put("commentaire", comm)
                .put("details", details)
                .put("source", "YANIS")
        } else {
            val numSource = if (!valuesCsv.isNullOrBlank()) {
                normalizeSpokenMeasurements(extractAndStripDate(valuesCsv).second, meta.dir == "down")
            } else {
                // Retire d'abord les intitulés de distances des disciplines (50m, 100m, 200m, 2400m) ET la date, puis normalise "7m60" -> "7.60 m" !
                val rawNoDate = extractAndStripDate(rawText ?: "").second
                    .replace(
                        Regex("""\b(course\s*fauteuil\s*50\s*m?|course\s*march[eé]e?\s*50\s*m?|50\s*m\s*(?:fauteuil|march[eé]e?|debout)|course\s*100\s*m?|100\s*m|cyclisme\s*(?:200|2\s*400)\s*m?|tricycle\s*(?:200|2\s*400)\s*m?|50\s*m|200\s*m|2\s*400\s*m|essai\s*\d+)\b""", RegexOption.IGNORE_CASE),
                        " "
                    )
                    .replace(Regex("""/\s*(?:10|20|4)\b"""), " ")
                normalizeSpokenMeasurements(rawNoDate, meta.dir == "down")
            }
            val nums = Regex("""\d+(?:[.,]\d+)?""").findAll(numSource)
                .mapNotNull { it.value.replace(',', '.').toDoubleOrNull() }
                .toList()
            if (nums.isEmpty()) {
                return JSONObject().put("ok", false)
                    .put("message", "Quelle valeur ou quels essais dois-je enregistrer pour ${athleteDisplayName(athlete)} en ${meta.name} (${meta.unit}) ?")
            }
            bestVal = if (discKey == "sarbacane") nums.sum() else if (meta.dir == "down") nums.minOrNull()!! else nums.maxOrNull()!!
            val moy = ((nums.average()) * 100.0).roundToLong() / 100.0
            val essaisJson = JSONArray()
            nums.forEachIndexed { idx, d -> essaisJson.put(JSONObject().put("n", idx + 1).put("v", d)) }
            val details = JSONObject()
                .put(meta.primary, bestVal)
                .put("essais", essaisJson)
                .put("nbEssais", nums.size)
                .put("moyenne", moy)
            if (discKey != "sarbacane") {
                details.put("meilleurLancer", bestVal).put("meilleurSaut", bestVal)
                    .put("meilleurTemps", bestVal).put("meilleurScore", bestVal)
            }
            perfObj = JSONObject()
                .put("id", perfId)
                .put("date", datePerf)
                .put("lieu", lieu)
                .put("type", type)
                .put("objectifSeance", "")
                .put("valeur", bestVal)
                .put("commentaire", comm)
                .put("details", details)
                .put("source", "YANIS")
        }

        discArr.put(perfObj)
        athlete.put("dateMaj", datePerf)
        val isRecord = prevBest != null && (if (meta.dir == "down") bestVal < prevBest else bestVal > prevBest)

        val logArr = state.optJSONArray("yanisLog") ?: JSONArray().also { state.put("yanisLog", it) }
        val summary = "${athleteDisplayName(athlete)} · ${meta.name} : ${fmtFr(bestVal)} ${meta.unit}" +
            (if (isRecord) " 🏆 Record !" else "")
        val newLog = JSONArray()
        newLog.put(
            JSONObject()
                .put("logId", uid())
                .put("ts", ZonedDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME))
                .put("source", "Assistant YANIS")
                .put("athleteId", athlete.optString("id"))
                .put("athleteName", athleteDisplayName(athlete))
                .put("disc", discKey)
                .put("perfId", perfId)
                .put("wasDisabled", wasDisabled)
                .put("summary", summary)
        )
        for (i in 0 until minOf(logArr.length(), 79)) newLog.put(logArr.get(i))
        state.put("yanisLog", newLog)

        saveStateObj(ctx, state, notifyWebView = true)

        val recTxt = if (isRecord && prevBest != null) " Nouveau record personnel (ancien : ${fmtFr(prevBest)} ${meta.unit}) !" else ""
        val actTxt = if (wasDisabled) " Discipline activée sur sa fiche." else ""
        val msg = "Enregistré dans Yanis Handisport pour ${athleteDisplayName(athlete)} en ${meta.name} : ${fmtFr(bestVal)} ${meta.unit}.$recTxt$actTxt"
        return JSONObject()
            .put("ok", true)
            .put("athleteId", athlete.optString("id"))
            .put("athleteName", athleteDisplayName(athlete))
            .put("discipline", discKey)
            .put("disciplineName", meta.name)
            .put("bestValue", bestVal)
            .put("unit", meta.unit)
            .put("isRecord", isRecord)
            .put("message", msg)
    }

    /** Consulte le suivi d'un sportif ou la liste globale. */
    /**
     * Lecture seule pour l'analyse de données de YANIS : tous les relevés, sportif par sportif et discipline par discipline,
     * dans l'ordre où ils ont été enregistrés. Rien n'est calculé ni modifié ici.
     */
    fun seriesFromYanis(ctx: Context): JSONObject = synchronized(lock) {
        val state = loadOrInitState(ctx)
        val athletes = state.optJSONArray("athletes") ?: JSONArray()
        val out = JSONArray()
        for (i in 0 until athletes.length()) {
            val a = athletes.optJSONObject(i) ?: continue
            val perfs = a.optJSONObject("performances") ?: JSONObject()
            val discs = JSONArray()
            for ((key, meta) in DISCIPLINES) {
                val arr = perfs.optJSONArray(key) ?: continue
                if (arr.length() == 0) continue
                val pts = JSONArray()
                for (k in 0 until arr.length()) {
                    val o = arr.optJSONObject(k) ?: continue
                    val v = o.optDouble("valeur", Double.NaN)
                    if (v.isNaN()) continue
                    pts.put(JSONObject().put("valeur", v).put("date", o.optString("date")))
                }
                if (pts.length() > 0) {
                    discs.put(JSONObject().put("key", key).put("name", meta.name).put("unit", meta.unit).put("dir", meta.dir).put("points", pts))
                }
            }
            if (discs.length() > 0) {
                out.put(JSONObject().put("id", a.optString("id")).put("name", athleteDisplayName(a)).put("disciplines", discs))
            }
        }
        JSONObject().put("ok", true)
            .put("message", if (out.length() == 0) "Aucun relevé enregistré pour l'instant." else "${out.length()} sportif(s) avec des relevés.")
            .put("athletes", out)
    }

    fun queryFromYanis(ctx: Context, athleteQuery: String?, disciplineQuery: String?): JSONObject = synchronized(lock) {
        val state = loadOrInitState(ctx)
        val athletes = state.optJSONArray("athletes") ?: JSONArray()
        if (athletes.length() == 0) {
            return JSONObject().put("ok", true).put("message", "Aucun sportif n'est enregistré dans Yanis Handisport pour l'instant.")
        }
        if (athleteQuery.isNullOrBlank()) {
            val names = (0 until athletes.length()).mapNotNull { athletes.optJSONObject(it) }
                .map { athleteDisplayName(it) }
            val seancesCount = state.optJSONObject("prepa")?.optJSONArray("seances")?.length() ?: 0
            return JSONObject().put("ok", true).put(
                "message",
                "Yanis Handisport compte ${names.size} sportifs (${names.joinToString(", ")}) et $seancesCount séance(s) préparée(s)."
            )
        }
        return when (val m = matchAthlete(athletes, athleteQuery)) {
            is AthleteMatch.Ambiguous -> JSONObject().put("ok", false)
                .put("message", "Plusieurs sportifs correspondent : ${m.candidates.joinToString(", ") { athleteDisplayName(it) }}.")
            AthleteMatch.Unknown -> JSONObject().put("ok", false)
                .put("message", "Sportif « $athleteQuery » introuvable dans Yanis Handisport.")
            is AthleteMatch.Exact -> {
                val a = m.athlete
                val name = athleteDisplayName(a)
                val perfsObj = a.optJSONObject("performances") ?: JSONObject()
                val (discKey, _) = if (!disciplineQuery.isNullOrBlank()) resolveDiscipline(disciplineQuery, a) else (null to emptyList())
                if (discKey != null) {
                    val meta = DISCIPLINES.getValue(discKey)
                    val arr = perfsObj.optJSONArray(discKey) ?: JSONArray()
                    val vals = (0 until arr.length()).mapNotNull { i ->
                        arr.optJSONObject(i)?.optDouble("valeur", Double.NaN)?.takeIf { !it.isNaN() }
                    }
                    if (vals.isEmpty()) {
                        return JSONObject().put("ok", true)
                            .put("athleteId", a.optString("id"))
                            .put("message", "$name n'a pas encore de performance enregistrée en ${meta.name}.")
                    }
                    val best = if (meta.dir == "down") vals.minOrNull()!! else vals.maxOrNull()!!
                    val lastObj = arr.optJSONObject(arr.length() - 1)
                    val lastVal = lastObj?.optDouble("valeur") ?: best
                    val lastDate = lastObj?.optString("date") ?: ""
                    return JSONObject().put("ok", true)
                        .put("athleteId", a.optString("id"))
                        .put("message", "$name en ${meta.name} : record à ${fmtFr(best)} ${meta.unit}, dernière performance ${fmtFr(lastVal)} ${meta.unit} (${vals.size} séance(s), dernier relevé le $lastDate).")
                }
                // Synthèse complète du jeune
                val parts = mutableListOf<String>()
                for ((k, meta) in DISCIPLINES) {
                    val arr = perfsObj.optJSONArray(k) ?: continue
                    val vals = (0 until arr.length()).mapNotNull { i ->
                        arr.optJSONObject(i)?.optDouble("valeur", Double.NaN)?.takeIf { !it.isNaN() }
                    }
                    if (vals.isNotEmpty()) {
                        val best = if (meta.dir == "down") vals.minOrNull()!! else vals.maxOrNull()!!
                        parts.add("${meta.name} (record ${fmtFr(best)} ${meta.unit})")
                    }
                }
                val summary = if (parts.isEmpty()) {
                    "$name est enregistré dans Yanis Handisport (${a.optString("categorie").ifBlank { "sans catégorie" }}), sans performance saisie pour le moment."
                } else {
                    "Bilan de $name : ${parts.joinToString(", ")}."
                }
                JSONObject().put("ok", true).put("athleteId", a.optString("id")).put("message", summary)
            }
        }
    }

    /** Annule le dernier enregistrement effectué via YANIS. */
    fun undoLastYanis(ctx: Context): JSONObject = synchronized(lock) {
        val state = loadOrInitState(ctx)
        val logs = state.optJSONArray("yanisLog") ?: JSONArray()
        if (logs.length() == 0) {
            return JSONObject().put("ok", false).put("message", "Aucun enregistrement récent de YANIS à annuler.")
        }
        val latest = logs.optJSONObject(0)
        val aid = latest.optString("athleteId")
        val disc = latest.optString("disc")
        val perfId = latest.optString("perfId")
        val sum = latest.optString("summary")

        val athletes = state.optJSONArray("athletes") ?: JSONArray()
        for (i in 0 until athletes.length()) {
            val a = athletes.optJSONObject(i) ?: continue
            if (a.optString("id") == aid) {
                val perfs = a.optJSONObject("performances")?.optJSONArray(disc) ?: break
                val filtered = JSONArray()
                for (j in 0 until perfs.length()) {
                    val p = perfs.optJSONObject(j) ?: continue
                    if (p.optString("id") != perfId) filtered.put(p)
                }
                a.optJSONObject("performances")?.put(disc, filtered)
                break
            }
        }
        val remLogs = JSONArray()
        for (i in 1 until logs.length()) remLogs.put(logs.get(i))
        state.put("yanisLog", remLogs)
        saveStateObj(ctx, state, notifyWebView = true)
        return JSONObject().put("ok", true).put("message", "Dernier enregistrement annulé dans Yanis Handisport : $sum.")
    }

    /** Génère une séance Groupe 5 étapes illustrée (Échauffement -> Atelier 1 -> Pause goûter -> Atelier 2 -> Fin de séance). */
    fun create5StepSession(
        ctx: Context,
        nbJeunesArg: Int?,
        disciplinesArg: String?,
        rawPrompt: String?,
    ): JSONObject = synchronized(lock) {
        val state = loadOrInitState(ctx)
        val athletes = state.optJSONArray("athletes") ?: JSONArray()
        val combined = listOfNotNull(disciplinesArg, rawPrompt).joinToString(" ")
        val nCombined = norm(combined)

        val nb = nbJeunesArg?.takeIf { it in 1..30 }
            ?: Regex("""\b(\d{1,2})\s*(?:jeunes?|sportifs?|enfants?|eleves?)\b""").find(nCombined)?.groupValues?.get(1)?.toIntOrNull()
            ?: 5

        val foundDiscs = mutableListOf<String>()
        for ((key, re) in DISC_REGEXES) {
            if (re.containsMatchIn(nCombined) && key !in foundDiscs) foundDiscs.add(key)
        }
        if (foundDiscs.isEmpty()) {
            foundDiscs.add("boccia")
            foundDiscs.add("vortex")
        }
        val d1 = foundDiscs[0]
        val d2 = foundDiscs.getOrElse(1) { d1 }
        val m1 = DISCIPLINES.getValue(d1)
        val m2 = DISCIPLINES.getValue(d2)

        val sportifIds = JSONArray()
        val listA = (0 until athletes.length()).mapNotNull { athletes.optJSONObject(it) }
        val cited = listA.filter { a ->
            val p = norm(a.optString("prenom"))
            val n = norm(a.optString("nom"))
            (p.length >= 2 && Regex("""\b${Regex.escape(p)}\b""").containsMatchIn(nCombined)) ||
                (n.length >= 2 && Regex("""\b${Regex.escape(n)}\b""").containsMatchIn(nCombined))
        }
        val chosen = (if (cited.isNotEmpty()) cited else listA).take(nb)
        chosen.forEach { sportifIds.put(it.optString("id")) }
        val chosenNames = chosen.map { athleteDisplayName(it) }.filter { it.isNotBlank() }
        val labelGroupe = if (chosenNames.isNotEmpty()) {
            "$nb jeune${if (nb > 1) "s" else ""} (${chosenNames.joinToString(", ")})"
        } else {
            "Groupe de $nb jeune${if (nb > 1) "s" else ""}"
        }

        val gA = (nb + 1) / 2
        val gB = nb / 2
        val repTxt = if (nb <= 3) "Passage actif des $nb jeunes avec rotation tireur / observateur."
        else "Répartition fluide des $nb jeunes : Poste A ($gA jeunes) + Poste B ($gB jeunes), rotation à mi-atelier."

        val steps = JSONArray()
            .put(
                JSONObject()
                    .put("num", 1).put("cls", "step-warmup").put("icone", "🔥")
                    .put("titre", "1. Échauffement collectif adapté")
                    .put("dureeMin", 10).put("svgKey", "echauffement")
                    .put("organisation", "Les $nb jeunes en demi-cercle face à l'éducateur (fauteuils freins mis et debout espacés).")
                    .put("points", JSONArray()
                        .put("Mobilisations douces (4 min) : nuque, épaules, coudes, poignets et tronc.")
                        .put("Activation ludique (4 min) : passes appelées par prénom avec ballon mousse.")
                        .put("Mise en éveil spécifique (2 min) : gestes à vide et consignes de sécurité."))
                    .put("materiel", "1 ballon mousse léger, plots de repère.")
                    .put("critere", "Groupe échauffé et attentif sans douleur.")
            )
            .put(
                JSONObject()
                    .put("num", 2).put("cls", "step-atelier1").put("icone", m1.icon)
                    .put("titre", "2. Atelier 1 — ${m1.name}")
                    .put("dureeMin", 20).put("svgKey", d1).put("disc", d1)
                    .put("organisation", repTxt)
                    .put("points", JSONArray()
                        .put("Série d'apprentissage guidée (3 essais de réglage technique adapté au profil fauteuil/debout).")
                        .put("Séries actives comptées (3 à 5 essais par jeune) avec annonce immédiate du repère.")
                        .put("Rotation des rôles à mi-temps pour maintenir l'engagement de chacun."))
                    .put("materiel", "Matériel complet ${m1.name}, plots repères, fiche de cotation.")
                    .put("critere", "Valider la régularité gestuelle sur au moins 2 essais sur 3.")
            )
            .put(
                JSONObject()
                    .put("num", 3).put("cls", "step-snack").put("icone", "🍎")
                    .put("titre", "3. Pause goûter & hydratation")
                    .put("dureeMin", 15).put("svgKey", "pauseGouter")
                    .put("organisation", "Regroupement calme des $nb jeunes à l'espace repos / bancs.")
                    .put("points", JSONArray()
                        .put("Rangement du 1er poste et lavage / désinfection des mains (3 min).")
                        .put("Hydratation (150–250 ml d'eau) + goûter convivial assis au calme (8 min).")
                        .put("Valorisation positive de l'Atelier 1 et annonce visuelle du 2e atelier (4 min)."))
                    .put("materiel", "Eau fraîche individuelle, goûters adaptés, savon/gel.")
                    .put("critere", "Chaque jeune a bu, pris sa collation et repart disponible.")
            )
            .put(
                JSONObject()
                    .put("num", 4).put("cls", "step-atelier2").put("icone", m2.icon)
                    .put("titre", if (d1 == d2) "4. Atelier 2 — ${m2.name} (Défi coopératif)" else "4. Atelier 2 — ${m2.name}")
                    .put("dureeMin", 20).put("svgKey", d2).put("disc", d2)
                    .put("organisation", repTxt)
                    .put("points", JSONArray()
                        .put(if (d1 == d2) "Situation de défi collectif en équipes équilibrées sur ${m2.name}." else "Mise en place et repères techniques sur ${m2.name} (adapté fauteuil/debout).")
                        .put("3 essais mesurés par jeune avec entraide (encouragements, lecture des zones/scores).")
                        .put("Dernier essai « Défi du jour » valorisant le progrès personnel."))
                    .put("materiel", "Matériel complet ${m2.name}, plots de zones, décamètre/cibles.")
                    .put("critere", "Appliquer la consigne clé en situation active jusqu'au bout.")
            )
            .put(
                JSONObject()
                    .put("num", 5).put("cls", "step-cooldown").put("icone", "🧘")
                    .put("titre", "5. Fin de séance & retour au calme")
                    .put("dureeMin", 10).put("svgKey", "retourCalme")
                    .put("organisation", "Cercle calme avec les $nb jeunes (fauteuil ou tapis).")
                    .put("points", JSONArray()
                        .put("6 cycles de respiration lente guidée (inspirer 4 s nez / souffler 6 s bouche).")
                        .put("Étirements doux sans douleur (épaules, bras, ouverture thoracique, dos).")
                        .put("Tour de parole météo du ressenti de chaque jeune (😊 / 😐 / 😓)."))
                    .put("materiel", "Tapis si besoin, fiche de suivi.")
                    .put("critere", "Retour au calme complet et clôture positive.")
            )

        val prepa = state.optJSONObject("prepa") ?: JSONObject().also { state.put("prepa", it) }
        val seances = prepa.optJSONArray("seances") ?: JSONArray().also { prepa.put("seances", it) }
        val sid = uid()
        val discNom = (if (d1 == d2) m1.name else "${m1.name} + ${m2.name}") + " ($nb jeunes · 5 étapes)"
        val today = todayIso()
        val joursFr = listOf("Lundi", "Mardi", "Mercredi", "Jeudi", "Vendredi", "Samedi", "Dimanche")
        val jour = runCatching { joursFr[LocalDate.now().dayOfWeek.value - 1] }.getOrDefault("Mercredi")

        val seanceObj = JSONObject()
            .put("id", sid)
            .put("mode", "collectif")
            .put("sportifIds", sportifIds)
            .put("nbJeunes", nb)
            .put("labelGroupe", labelGroupe)
            .put("objectifs", JSONArray().put("technique").put("precision"))
            .put("disciplines", if (d1 == d2) JSONArray().put(d1) else JSONArray().put(d1).put(d2))
            .put("discipline", d1)
            .put("disciplineNom", discNom)
            .put("date", today)
            .put("jour", jour)
            .put("dureeCible", 75)
            .put("dureeEstimee", 75)
            .put("cycle", "Séance Groupe 5 étapes")
            .put("numSeance", seances.length() + 1)
            .put("statut", "prevu")
            .put("echauffement", JSONObject().put("duree", 10).put("items", JSONArray()
                .put(JSONObject().put("nom", "Mobilisations articulaires haut du corps").put("reps", "4 min").put("recupS", 0).put("intensite", "Faible").put("consignes", "Épaules, coudes, poignets, tronc"))
                .put(JSONObject().put("nom", "Jeu d'activation ballon mousse").put("reps", "6 min").put("recupS", 30).put("intensite", "Modérée").put("consignes", "Passes appelées par prénom"))))
            .put("exercices", JSONArray()
                .put(JSONObject().put("phase", "specifique").put("disc", d1).put("nom", "Atelier 1 — ${m1.name}").put("objectif", "Technique & précision").put("series", 2).put("reps", "3 essais").put("recupS", 60).put("intensite", "Modérée").put("materiel", "Matériel ${m1.name}").put("consignes", repTxt))
                .put(JSONObject().put("phase", "specifique").put("disc", d2).put("nom", "Atelier 2 — ${m2.name}").put("objectif", "Rotation & défi").put("series", 2).put("reps", "3 essais").put("recupS", 60).put("intensite", "Modérée").put("materiel", "Matériel ${m2.name}").put("consignes", "Après la pause goûter & hydratation (15 min)")))
            .put("retourCalme", JSONObject().put("duree", 10).put("items", JSONArray()
                .put(JSONObject().put("nom", "Respiration calme 4s/6s & étirements doux").put("duree", "7 min").put("consignes", "Sans douleur, assis fauteuil ou tapis"))
                .put(JSONObject().put("nom", "Météo du ressenti des jeunes").put("duree", "3 min").put("consignes", "Tour de parole rapide"))))
            .put("plan5Etapes", steps)

        seances.put(seanceObj)
        saveStateObj(ctx, state, notifyWebView = true)

        val wifiInfo = HandisportWifiServer.start(ctx)
        val pcUrl = wifiInfo.optString("url").takeIf { it.isNotBlank() }?.let { "$it/seance/$sid" } ?: ""
        val pcHint = if (pcUrl.isNotBlank()) " Pour la voir et l'imprimer sur ton ordinateur en Wi-Fi, ouvre : $pcUrl." else ""
        return JSONObject()
            .put("ok", true)
            .put("seanceId", sid)
            .put("pcUrl", pcUrl)
            .put("message", "Séance 5 étapes illustrée créée pour $nb jeunes ($discNom : Échauffement 10 min, Atelier 1 ${m1.name} 20 min, Pause goûter 15 min, Atelier 2 ${m2.name} 20 min, Fin de séance 10 min).$pcHint")
    }

    /** Fusion non-destructive côté serveur Android (utilisée par POST /api/merge depuis l'ordinateur). */
    fun mergeIncomingState(ctx: Context, incomingJson: String): JSONObject = synchronized(lock) {
        val local = loadOrInitState(ctx)
        val inc = runCatching { JSONObject(incomingJson) }.getOrNull() ?: return local
        val localAth = local.optJSONArray("athletes") ?: JSONArray()
        val incAth = inc.optJSONArray("athletes") ?: JSONArray()

        val hasRealLocal = (0 until localAth.length()).any { !localAth.optJSONObject(it).optBoolean("demo", false) }
        val hasRealInc = (0 until incAth.length()).any { !incAth.optJSONObject(it).optBoolean("demo", false) }
        val dropDemo = (hasRealLocal && (0 until localAth.length()).none { localAth.optJSONObject(it).optBoolean("demo", false) }) ||
            (hasRealInc && (0 until incAth.length()).none { incAth.optJSONObject(it).optBoolean("demo", false) })

        val mergedMap = linkedMapOf<String, JSONObject>()
        fun mergeOne(a: JSONObject) {
            if (dropDemo && a.optBoolean("demo", false)) return
            val id = a.optString("id").ifBlank { uid() }
            val nk = norm(a.optString("prenom") + " " + a.optString("nom"))
            val existing = mergedMap[id] ?: mergedMap.values.firstOrNull {
                nk.length >= 3 && norm(it.optString("prenom") + " " + it.optString("nom")) == nk
            }
            if (existing == null) {
                mergedMap[id] = JSONObject(a.toString())
                return
            }
            val incNewer = a.optString("dateMaj") >= existing.optString("dateMaj")
            listOf("nom", "prenom", "dateNaissance", "saison", "categorie", "profilFonctionnel", "objectifSaison", "referent", "groupe", "observations", "sexe", "poidsKg").forEach { f ->
                val v = a.opt(f)
                if (v != null && v.toString().isNotBlank() && (existing.optString(f).isBlank() || incNewer)) {
                    existing.put(f, v)
                }
            }
            val exDisc = existing.optJSONObject("disciplines") ?: JSONObject().also { existing.put("disciplines", it) }
            val inDisc = a.optJSONObject("disciplines")
            inDisc?.keys()?.forEach { k -> if (inDisc.optBoolean(k)) exDisc.put(k, true) }

            val exPerfs = existing.optJSONObject("performances") ?: JSONObject().also { existing.put("performances", it) }
            val inPerfs = a.optJSONObject("performances")
            inPerfs?.keys()?.forEach { dKey ->
                val a1 = exPerfs.optJSONArray(dKey) ?: JSONArray()
                val a2 = inPerfs.optJSONArray(dKey) ?: JSONArray()
                exPerfs.put(dKey, mergeJsonArrayById(a1, a2) { p ->
                    "${p.optString("date")}|${p.optDouble("valeur")}|${p.optString("commentaire")}"
                })
            }
            existing.put("objectifs", mergeJsonArrayById(existing.optJSONArray("objectifs"), a.optJSONArray("objectifs")) {
                "${it.optString("discipline")}|${it.optString("objectif")}|${it.optString("valeurCible")}"
            })
            existing.put("competitions", mergeJsonArrayById(existing.optJSONArray("competitions"), a.optJSONArray("competitions")) {
                "${it.optString("date")}|${it.optString("nom")}|${it.optString("resultat")}"
            })
        }

        for (i in 0 until localAth.length()) localAth.optJSONObject(i)?.let(::mergeOne)
        for (i in 0 until incAth.length()) incAth.optJSONObject(i)?.let(::mergeOne)
        val outAth = JSONArray()
        mergedMap.values.forEach { outAth.put(it) }
        local.put("athletes", outAth)

        val lPrepa = local.optJSONObject("prepa") ?: JSONObject().also { local.put("prepa", it) }
        val iPrepa = inc.optJSONObject("prepa")
        if (iPrepa != null) {
            lPrepa.put("seances", mergeJsonArrayById(lPrepa.optJSONArray("seances"), iPrepa.optJSONArray("seances")) {
                "${it.optString("date")}|${it.optString("disciplineNom")}|${it.optInt("numSeance")}"
            })
            lPrepa.put("programmations", mergeJsonArrayById(lPrepa.optJSONArray("programmations"), iPrepa.optJSONArray("programmations")) {
                "${it.optString("nom")}|${it.optString("debut")}"
            })
        }
        saveStateObj(ctx, local, notifyWebView = true)
        return local
    }

    private fun mergeJsonArrayById(a1: JSONArray?, a2: JSONArray?, sig: (JSONObject) -> String): JSONArray {
        val out = JSONArray()
        val seenIds = hashSetOf<String>()
        val seenSigs = hashSetOf<String>()
        fun addAllFrom(arr: JSONArray?) {
            if (arr == null) return
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").ifBlank { o.optString("logId") }
                val s = sig(o)
                if (id.isNotBlank() && !seenIds.add(id)) continue
                if (s.isNotBlank() && !seenSigs.add(s)) continue
                out.put(o)
            }
        }
        addAllFrom(a1)
        addAllFrom(a2)
        return out
    }
}

package com.yanis.arc.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URI
import java.text.Normalizer
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Pages comparatives préparées par Claude (voyages, forfaits…), gardées sur le téléphone et lisibles sans Internet.
 * Claude ne fournit que des textes et des liens https : YANIS dessine la page lui-même, rien de reçu n'est exécuté.
 * La date est posée par le téléphone. Ouvrir un lien n'achète et ne réserve rien.
 */
object Pages {
    data class Row(val name: String, val values: List<String>, val strong: Boolean = false)
    data class Links(val price: String = "", val book: String = "")
    data class Page(val id: Long, val section: String, val title: String, val columns: List<String>, val rows: List<Row>, val links: List<Links>, val advice: String) {
        val hasPrices get() = links.any { it.price.isNotEmpty() }
        val hasBooking get() = links.any { it.book.isNotEmpty() }
    }

    /** Page affichée ; null : aucune. */
    val open = MutableStateFlow<Page?>(null)
    /** Toutes les pages, la plus récente d'abord. */
    val all = MutableStateFlow<List<Page>>(emptyList())

    // ---- Logique pure : testable sans téléphone

    private fun clean(s: String, max: Int) = s.replace(Regex("[\\p{Cntrl}\\s]+"), " ").replace(Regex("[*`]+"), "").trim().take(max)
    private fun norm(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

    /** Seulement une adresse https ordinaire : ni identifiant caché, ni adresse chiffrée, ni port. */
    fun safeUrl(raw: String): String = runCatching {
        val u = URI(raw.trim())
        val host = u.host.orEmpty().lowercase()
        if (raw.length > 1_500 || u.scheme?.lowercase() != "https" || u.userInfo != null || u.port != -1 ||
            !Regex("([a-z0-9-]+\\.)+[a-z]{2,}").matches(host)) "" else raw.trim()
    }.getOrDefault("")

    /** Réponse de Claude -> page ; null si le tableau est inutilisable (la réponse parlée reste valable). */
    fun parse(text: String, at: Long): Page? = runCatching {
        val o = JSONObject(text.substring(text.indexOf('{'), text.lastIndexOf('}') + 1))
        val cols = strings(o.optJSONArray("colonnes"), 4, 40).filter { it.isNotEmpty() }
        if (cols.size < 2) return null
        fun fit(v: List<String>) = List(cols.size) { v.getOrElse(it) { "" }.ifEmpty { "—" } }
        val rows = ArrayList<Row>()
        val lines = o.optJSONArray("lignes") ?: JSONArray()
        for (i in 0 until minOf(lines.length(), 14)) {
            val l = lines.optJSONObject(i) ?: continue
            val name = clean(l.optString("nom"), 40)
            if (name.isNotEmpty()) rows.add(Row(name, fit(strings(l.optJSONArray("valeurs"), 4, 90))))
        }
        if (rows.isEmpty()) return null
        o.optJSONArray("total")?.let { t -> strings(t, 4, 40).takeIf { v -> v.any { it.isNotEmpty() } }?.let { rows.add(Row("Total", fit(it), true)) } }
        val raw = o.optJSONArray("liens")
        val links = List(cols.size) { i -> raw?.optJSONObject(i)?.let { Links(safeUrl(it.optString("prix")), safeUrl(it.optString("reserver"))) } ?: Links() }
        Page(at, clean(o.optString("rubrique"), 24).ifEmpty { "Comparatif" }, clean(o.optString("titre"), 80).ifEmpty { cols.joinToString(", ") }, cols, rows, links, clean(o.optString("avis"), 600))
    }.getOrNull()

    private fun strings(a: JSONArray?, max: Int, len: Int): List<String> =
        if (a == null) emptyList() else (0 until minOf(a.length(), max)).map { if (a.isNull(it)) "" else clean(a.optString(it), len) }

    fun toJson(p: Page): String = JSONObject().put("rubrique", p.section).put("titre", p.title).put("colonnes", JSONArray(p.columns)).put("avis", p.advice)
        .put("lignes", JSONArray(p.rows.filter { !it.strong }.map { JSONObject().put("nom", it.name).put("valeurs", JSONArray(it.values)) }))
        .apply { p.rows.firstOrNull { it.strong }?.let { put("total", JSONArray(it.values)) } }
        .put("liens", JSONArray(p.links.map { JSONObject().put("prix", it.price).put("reserver", it.book) })).toString()

    private val filler = setOf("page", "pages", "de", "du", "des", "la", "le", "les", "ma", "mes", "mon", "un", "une", "a", "au", "en", "et", "sur", "voyage", "voyages",
        "comparatif", "comparatifs", "derniere", "dernier", "ouvre", "montre", "affiche")
    private fun tokens(s: String) = norm(s).split(Regex("[^a-z0-9]+")).filter { it.length > 1 && it !in filler }.toSet()

    /** « l'Italie » retrouve « Été en Italie » ; sans mot précis : la plus récente. null si le mot précis n'existe nulle part. */
    fun find(query: String, list: List<Page>): Page? {
        val q = tokens(query)
        if (q.isEmpty()) return list.firstOrNull()
        return list.map { it to (tokens(it.title).count { t -> t in q } * 2 + tokens(it.columns.joinToString(" ")).count { t -> t in q }) }
            .filter { it.second > 0 }.maxByOrNull { it.second }?.first
    }

    /** Numéro de la colonne citée (« Lisbonne »), ou -1. */
    fun column(query: String, p: Page): Int {
        val q = tokens(query)
        return p.columns.indexOfFirst { c -> tokens(c).any { it in q } }
    }

    fun day(p: Page, zone: ZoneId): String = Instant.ofEpochMilli(p.id).atZone(zone).format(DateTimeFormatter.ofPattern("d MMM", Locale.FRANCE))
    fun searched(p: Page, zone: ZoneId): String = Instant.ofEpochMilli(p.id).atZone(zone).format(DateTimeFormatter.ofPattern("d MMMM yyyy 'à' HH:mm", Locale.FRANCE))

    /** La même page en texte, pour l'enregistrer dans Téléchargements ou la relire. */
    fun plain(p: Page, zone: ZoneId): String = buildString {
        append("${p.title}\nRecherche du ${searched(p, zone)}\n\n")
        p.columns.forEachIndexed { i, c ->
            append("$c\n"); p.rows.forEach { append("- ${it.name} : ${it.values[i]}\n") }
            if (p.links[i].price.isNotEmpty()) append("- Voir les prix : ${p.links[i].price}\n")
            if (p.links[i].book.isNotEmpty()) append("- Réserver : ${p.links[i].book}\n")
            append("\n")
        }
        if (p.advice.isNotEmpty()) append("Avis de Claude : ${p.advice}\n")
    }

    private val closing = Regex("^\\W*(yanis\\W+)?(stop|ferme|ferme[- ]la|(ferme|quitte|cache) (la|cette|les) pages?)(\\W+yanis)?\\W*$")
    /** « Stop » ou « ferme la page », dit seul : le téléphone ferme lui-même. */
    fun wantsClose(heard: String): Boolean = closing.matches(norm(heard))

    // ---- Téléphone

    private val lock = Any()
    private fun dir(ctx: Context) = File(ctx.applicationContext.filesDir, "pages").apply { mkdirs() }

    fun load(ctx: Context): List<Page> = synchronized(lock) {
        dir(ctx).listFiles { f -> f.name.endsWith(".json") }.orEmpty().mapNotNull { f ->
            f.name.removeSuffix(".json").toLongOrNull()?.let { at -> runCatching { parse(f.readText(), at) }.getOrNull() }
        }.sortedByDescending { it.id }.also { all.value = it }
    }

    fun save(ctx: Context, p: Page): Boolean = synchronized(lock) {
        runCatching {
            val tmp = File(dir(ctx), "${p.id}.tmp")
            tmp.writeText(toJson(p))
            tmp.renameTo(File(dir(ctx), "${p.id}.json"))
        }.getOrDefault(false)
    }.also { load(ctx) }

    fun delete(ctx: Context, p: Page): Boolean = synchronized(lock) { File(dir(ctx), "${p.id}.json").delete() }.also {
        if (open.value?.id == p.id) open.value = null
        load(ctx)
    }

    /** Page voisine : [step] 1 = plus ancienne, -1 = plus récente ; null au bout de la liste. */
    fun neighbour(current: Page?, list: List<Page>, step: Int): Page? {
        val i = list.indexOfFirst { it.id == current?.id }
        return if (i < 0) list.firstOrNull() else list.getOrNull(i + step)
    }

    fun openUrl(ctx: Context, url: String): String? {
        if (safeUrl(url).isEmpty()) return "Ce lien n'est pas utilisable."
        return runCatching {
            ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        }.fold({ null }, { "Le navigateur n'a pas pu s'ouvrir." })
    }
}

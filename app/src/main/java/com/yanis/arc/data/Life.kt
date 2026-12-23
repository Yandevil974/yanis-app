package com.yanis.arc.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Souvenirs datés (« pneus changés »), gardés sur le téléphone. La recherche regarde aussi l'agenda passé et les promesses. */
object Life {
    data class Item(val day: LocalDate, val text: String)

    // ---- Logique pure
    private val filler = setOf("mon", "ma", "mes", "le", "la", "les", "un", "une", "des", "de", "du", "dernier", "derniere", "derniers", "dernieres", "quand", "etait", "est",
        "ce", "que", "ai", "fois", "au", "aux", "et", "en", "pour", "avec", "sur", "dans", "chez", "fait", "ete", "avais", "je", "ton", "tes", "son")
    fun words(s: String): Set<String> = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        .split(Regex("[^a-z0-9]+")).filter { it.length > 1 && it !in filler }.map { if (it.length > 3) it.trimEnd('s', 'x') else it }.toSet()

    /** Les plus récents d'abord ; tous les mots demandés doivent s'y trouver, sinon au moins un. */
    fun find(query: String, items: List<Item>): List<Item> {
        val q = words(query)
        if (q.isEmpty()) return emptyList()
        val hit = items.map { it to words(it.text).count { w -> w in q } }.filter { it.second > 0 }
        val best = hit.maxOfOrNull { it.second } ?: return emptyList()
        return hit.filter { it.second == best }.map { it.first }.distinct().sortedByDescending { it.day }.take(5)
    }

    fun day(iso: String, daysAgo: Int, today: LocalDate): LocalDate? {
        val d = if (iso.isBlank()) today.minusDays(daysAgo.toLong()) else runCatching { LocalDate.parse(iso.trim()) }.getOrNull() ?: return null
        return d.takeIf { it <= today.plusYears(2) && it >= today.minusYears(100) }
    }

    fun ago(d: LocalDate, today: LocalDate): String {
        val n = ChronoUnit.DAYS.between(d, today)
        return when {
            n < 0 -> "dans ${-n} jour${if (n < -1) "s" else ""}"
            n == 0L -> "aujourd'hui"
            n == 1L -> "hier"
            n < 14 -> "il y a $n jours"
            n < 61 -> "il y a ${n / 7} semaines"
            n < 700 -> "il y a ${ChronoUnit.MONTHS.between(d, today)} mois"
            else -> "il y a ${ChronoUnit.YEARS.between(d, today)} ans"
        }
    }

    fun spoken(i: Item, today: LocalDate): String = "${i.text}, le ${i.day.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRANCE))}, ${ago(i.day, today)}"

    fun toJson(l: List<Item>): String = JSONArray(l.map { JSONObject().put("d", it.day.toString()).put("t", it.text) }).toString()
    fun parse(s: String?): List<Item> = runCatching {
        val a = JSONArray(s ?: "[]")
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }.mapNotNull { o -> runCatching { Item(LocalDate.parse(o.getString("d")), o.getString("t")) }.getOrNull() }
    }.getOrDefault(emptyList())

    // ---- Téléphone
    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("yanis_vie", Context.MODE_PRIVATE)
    @Synchronized fun all(ctx: Context): List<Item> = parse(prefs(ctx).getString("items", null))
    @Synchronized private fun save(ctx: Context, l: List<Item>) = prefs(ctx).edit().putString("items", toJson(l.takeLast(2_000))).apply()
    fun add(ctx: Context, i: Item) = save(ctx, all(ctx).filterNot { it == i } + i)
    fun remove(ctx: Context, gone: List<Item>) = save(ctx, all(ctx) - gone.toSet())

    /** Agenda des trois dernières années ; vide sans autorisation. */
    fun pastEvents(ctx: Context): List<Item> {
        if (androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.READ_CALENDAR) != android.content.pm.PackageManager.PERMISSION_GRANTED) return emptyList()
        val now = System.currentTimeMillis()
        val i = android.provider.CalendarContract.Instances.TITLE
        return runCatching {
            val out = ArrayList<Item>()
            android.provider.CalendarContract.Instances.query(ctx.contentResolver, arrayOf(i, android.provider.CalendarContract.Instances.BEGIN), now - 3L * 366 * 86_400_000L, now)?.use { c ->
                while (c.moveToNext() && out.size < 6_000) {
                    val t = c.getString(0)?.trim().orEmpty()
                    if (t.isNotEmpty()) out.add(Item(java.time.Instant.ofEpochMilli(c.getLong(1)).atZone(java.time.ZoneId.systemDefault()).toLocalDate(), t.take(80)))
                }
            }
            out
        }.getOrDefault(emptyList())
    }
}

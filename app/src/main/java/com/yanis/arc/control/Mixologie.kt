package com.yanis.arc.control

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.yanis.arc.R
import java.text.Normalizer

/**
 * Appli « YANIS — Mixologie » : retrouve une fiche par son nom (442 cocktails) et l'ouvre par un lien yanismix://.
 * La recherche est pure (testable) ; aucune donnée ne quitte le téléphone.
 */
object Mixologie {
    const val PACKAGE = "app.yanis.mixologie"
    private const val ACTIVITY = "app.yanis.mixologie.MainActivity"

    data class Cocktail(val id: String, val name: String)

    sealed class Match {
        data class One(val c: Cocktail) : Match()
        data class Several(val list: List<Cocktail>) : Match()
        object None : Match()
    }

    fun slug(s: String): String = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9]+"), "-").trim('-')

    fun parse(raw: String): List<Cocktail> = raw.lineSequence().mapNotNull { l ->
        val p = l.split('|', limit = 2)
        if (p.size == 2 && p[0].isNotBlank()) Cocktail(p[0].trim(), p[1].trim().ifEmpty { p[0].trim() }) else null
    }.toList()

    fun find(all: List<Cocktail>, spoken: String): Match {
        val s = slug(spoken).removePrefix("le-").removePrefix("la-").removePrefix("un-").removePrefix("une-")
        if (s.isEmpty()) return Match.None
        all.firstOrNull { it.id == s || slug(it.name) == s }?.let { return Match.One(it) }
        val words = s.split('-').filter { it.length > 1 }
        if (words.isEmpty()) return Match.None
        val hits = all.filter { c -> val id = c.id; words.all { id.contains(it) } }
        return when {
            hits.size == 1 -> Match.One(hits[0])
            hits.size in 2..5 -> Match.Several(hits)
            hits.size > 5 -> Match.Several(hits.sortedBy { it.id.length }.take(5))
            else -> Match.None
        }
    }

    fun all(ctx: Context): List<Cocktail> = runCatching {
        parse(ctx.resources.openRawResource(R.raw.mix_cocktails).bufferedReader().use { it.readText() })
    }.getOrDefault(emptyList())

    fun isInstalled(ctx: Context): Boolean =
        ctx.packageManager.getLaunchIntentForPackage(PACKAGE) != null

    fun openUri(id: String, play: Boolean): Uri =
        Uri.parse("yanismix://fiche?id=${Uri.encode(id)}${if (play) "&play=1" else ""}")

    fun variantUri(id: String, titre: String, texte: String): Uri =
        Uri.parse("yanismix://variante?id=${Uri.encode(id)}&titre=${Uri.encode(titre.take(120))}&texte=${Uri.encode(texte.take(1500))}")

    /** Lance le lien dans l'appli Mixologie ; renvoie null si ça a marché, sinon la raison. */
    fun launch(ctx: Context, uri: Uri): String? {
        if (!isInstalled(ctx)) return "L'appli « YANIS — Mixologie » n'est pas installée sur ce téléphone."
        return runCatching {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).setClassName(PACKAGE, ACTIVITY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            null
        }.getOrElse { "Android a refusé d'ouvrir Mixologie (${it.javaClass.simpleName})." }
    }
}

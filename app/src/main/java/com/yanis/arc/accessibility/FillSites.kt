package com.yanis.arc.accessibility

import android.content.Context
import java.util.Locale

/**
 * Liste des sites de discussion où YANIS peut écrire la recherche (réglages).
 * Les trois sites d'origine sont actifs ; les autres sont éteints tant que l'utilisateur ne les allume pas.
 * Les sites sensibles (banque, paiement, compte, mot de passe…) restent refusés, même ajoutés à la main.
 */
object FillSites {
    val baseHosts = listOf("arena.ai", "gemini.google.com", "grok.com")
    val suggestedHosts = listOf("claude.ai", "chatgpt.com", "suno.com", "perplexity.ai")

    private const val PREFS = "yanis_fill_sites"
    private const val K_OFF = "base_off"
    private const val K_ON = "extra_on"
    private const val K_CUSTOM = "custom"

    private val forbiddenParts = listOf(
        "bank", "banque", "paypal", "stripe", "payment", "paiement", "wallet", "visa", "mastercard",
        "bnp", "boursorama", "revolut", "credit", "impots", "gouv", "ameli", "secu", "account",
        "login", "signin", "auth", "password", "motdepasse", "coinbase", "binance", "crypto", "sante", "health"
    )

    /** Nom de domaine propre à partir de ce que l'utilisateur tape, ou null si le format est invalide. */
    fun normalize(raw: String): String? {
        var t = raw.trim().lowercase(Locale.ROOT)
        t = t.removePrefix("https://").removePrefix("http://")
        t = t.substringBefore('/').substringBefore('?').substringBefore('#')
        if (t.contains('@') || t.contains(':')) return null
        t = t.removePrefix("www.")
        if (!Regex("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$").matches(t)) return null
        if (t.length > 80) return null
        if (Regex("^[0-9.]+$").matches(t)) return null
        if (t.substringAfterLast('.').length < 2) return null
        return t
    }

    fun isForbidden(host: String): Boolean {
        val h = host.lowercase(Locale.ROOT)
        if (h in baseHosts) return false
        if (h == "google.com" || h.endsWith(".google.com") || h.endsWith(".gov") || h.endsWith(".mil")) return true
        return forbiddenParts.any { it in h }
    }

    data class State(val baseOff: Set<String>, val extraOn: Set<String>, val custom: Set<String>)

    fun load(ctx: Context): State {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return State(
            p.getStringSet(K_OFF, emptySet()).orEmpty().toSet(),
            p.getStringSet(K_ON, emptySet()).orEmpty().toSet(),
            p.getStringSet(K_CUSTOM, emptySet()).orEmpty().toSet()
        )
    }

    private fun save(ctx: Context, s: State) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putStringSet(K_OFF, s.baseOff).putStringSet(K_ON, s.extraOn).putStringSet(K_CUSTOM, s.custom).apply()
        apply(s)
    }

    /** Hôtes réellement autorisés (avec la variante « www. ») ; les interdits sont toujours retirés. */
    fun effective(s: State): Set<String> {
        val chosen = baseHosts.filter { it !in s.baseOff } + (suggestedHosts + s.custom).filter { it in s.extraOn }
        return chosen.filter { !isForbidden(it) }.flatMap { listOf(it, "www.$it") }.toSet()
    }

    fun apply(s: State) { ArenaSafety.fillHosts = effective(s) }
    fun apply(ctx: Context) = apply(load(ctx))

    fun isOn(s: State, host: String): Boolean =
        if (host in baseHosts) host !in s.baseOff else host in s.extraOn

    fun setOn(ctx: Context, host: String, on: Boolean) {
        val s = load(ctx)
        save(ctx, if (host in baseHosts) s.copy(baseOff = if (on) s.baseOff - host else s.baseOff + host)
        else s.copy(extraOn = if (on) s.extraOn + host else s.extraOn - host))
    }

    /** Résultat : null si ajouté, sinon la raison du refus (en français, pour l'écran). */
    fun addCustom(ctx: Context, raw: String): String? {
        val host = normalize(raw) ?: return "Adresse non valide. Exemple : exemple.com"
        if (isForbidden(host)) return "Ce type de site (banque, paiement, compte, administration) reste interdit."
        val s = load(ctx)
        if (host in baseHosts || host in suggestedHosts || host in s.custom) return "Ce site est déjà dans la liste."
        if (s.custom.size >= 20) return "20 sites ajoutés au maximum."
        save(ctx, s.copy(custom = s.custom + host, extraOn = s.extraOn + host))
        return null
    }

    fun removeCustom(ctx: Context, host: String) {
        val s = load(ctx)
        save(ctx, s.copy(custom = s.custom - host, extraOn = s.extraOn - host))
    }

    fun removeAllCustom(ctx: Context) {
        val s = load(ctx)
        save(ctx, s.copy(custom = emptySet(), extraOn = s.extraOn.filter { it in suggestedHosts }.toSet()))
    }
}

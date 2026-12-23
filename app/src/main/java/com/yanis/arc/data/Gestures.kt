package com.yanis.arc.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer

/**
 * Gestes appris : l'utilisateur montre une fois un parcours dans une appli, YANIS le refait à la demande.
 * Tout bouton qui paie, envoie, publie ou supprime devient un arrêt : YANIS n'appuie jamais dessus.
 */
object Gestures {
    enum class Kind { CLICK, TYPE, STOP }
    /** [index] sur [count] : place du bouton quand plusieurs se ressemblent. */
    data class Step(val pkg: String, val kind: Kind, val label: String, val id: String, val text: String = "", val index: Int = 0, val count: Int = 1)
    data class Gesture(val name: String, val steps: List<Step>)

    const val MAX_STEPS = 40

    // ---- Logique pure
    private fun norm(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").replace('’', '\'').trim()

    private val finalWords = setOf("payer", "paiement", "pay", "acheter", "achat", "buy", "purchase", "commander", "order", "checkout", "envoyer", "envoi", "send", "submit", "publier", "publish",
        "poster", "post", "partager", "share", "confirmer", "confirm", "valider", "validate", "reserver", "book", "virement", "transferer", "transfer", "supprimer", "delete", "effacer", "remove",
        "abonner", "subscribe", "accepter", "accept", "autoriser", "allow", "installer", "install", "appeler", "call", "connexion", "connecter", "login", "signin", "resilier", "donner", "donate", "tip")
    private val finalPhrases = listOf("passer commande", "passer la commande", "place order", "log in", "sign in")

    /** Vrai pour un bouton final, d'après son texte ou son nom technique. */
    fun isFinal(label: String, id: String): Boolean {
        val l = norm(label)
        if (finalPhrases.any { it in l }) return true
        if (l.split(Regex("[^a-z0-9]+")).any { it in finalWords }) return true
        val tech = id.substringAfterLast('/').replace(Regex("([a-z])([A-Z])"), "$1_$2").lowercase()
        return tech.split(Regex("[^a-z0-9]+")).any { it in finalWords }
    }

    /** Ajoute une étape ; après un bouton final, plus rien n'est retenu. */
    fun add(steps: List<Step>, s: Step): List<Step> {
        if (steps.lastOrNull()?.kind == Kind.STOP || steps.size >= MAX_STEPS) return steps
        if (s.kind == Kind.TYPE) {
            val last = steps.lastOrNull()
            // La saisie arrive lettre par lettre : seul le dernier texte du champ compte.
            return if (last?.kind == Kind.TYPE && last.id == s.id && last.pkg == s.pkg) steps.dropLast(1) + s else steps + s
        }
        if (s.label.isBlank() && s.id.isBlank()) return steps
        return steps + if (isFinal(s.label, s.id)) s.copy(kind = Kind.STOP) else s
    }

    fun find(name: String, list: List<Gesture>): Gesture? {
        val q = Life.words(name)
        list.firstOrNull { norm(it.name) == norm(name) }?.let { return it }
        return list.map { it to Life.words(it.name).count { w -> w in q } }.filter { it.second > 0 }.maxByOrNull { it.second }?.first
    }

    fun toJson(l: List<Gesture>): String = JSONArray(l.map { g ->
        JSONObject().put("n", g.name).put("s", JSONArray(g.steps.map { JSONObject().put("p", it.pkg).put("k", it.kind.name).put("l", it.label).put("i", it.id).put("t", it.text).put("x", it.index).put("c", it.count) }))
    }).toString()

    fun parse(s: String?): List<Gesture> = runCatching {
        val a = JSONArray(s ?: "[]")
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { o ->
            val st = o.getJSONArray("s")
            Gesture(o.getString("n"), (0 until st.length()).map { st.getJSONObject(it) }.map {
                Step(it.getString("p"), Kind.valueOf(it.getString("k")), it.optString("l"), it.optString("i"), it.optString("t"), it.optInt("x"), it.optInt("c", 1)) })
        }
    }.getOrDefault(emptyList())

    // ---- Téléphone
    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("yanis_gestes", Context.MODE_PRIVATE)
    @Synchronized fun all(ctx: Context): List<Gesture> = parse(prefs(ctx).getString("list", null))
    @Synchronized fun save(ctx: Context, g: Gesture) = prefs(ctx).edit().putString("list", toJson((all(ctx).filterNot { norm(it.name) == norm(g.name) } + g).takeLast(40))).apply()
    @Synchronized fun delete(ctx: Context, g: Gesture) = prefs(ctx).edit().putString("list", toJson(all(ctx).filterNot { it.name == g.name })).apply()
}

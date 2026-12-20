package com.yanis.arc.brain

import android.content.Context
import org.json.JSONObject

/**
 * Mémoire des préférences — LOCALE uniquement.
 *
 * Les préférences sont stockées sur le téléphone et peuvent être effacées
 * dans les réglages. Si elles sont utilisées dans une conversation avec une IA
 * en ligne, elles peuvent être transmises au fournisseur de cette IA.
 * L'utilisateur doit éviter d'y enregistrer des informations sensibles.
 */
class MemoryStore(context: Context) {

    private val prefs = context.getSharedPreferences("yanis_memory", Context.MODE_PRIVATE)

    fun remember(key: String, value: String) {
        val json = allJson()
        json.put(key.lowercase().trim(), value.trim())
        prefs.edit().putString("facts", json.toString()).apply()
    }

    fun recall(key: String): String? {
        val json = allJson()
        return if (json.has(key.lowercase().trim())) json.optString(key.lowercase().trim()) else null
    }

    fun all(): Map<String, String> {
        val json = allJson()
        val out = LinkedHashMap<String, String>()
        for (k in json.keys()) out[k] = json.optString(k, "")
        return out
    }

    /** Supprime une entrée par sa clé exacte. */
    fun remove(key: String): Boolean {
        val json = allJson()
        val k = key.lowercase().trim()
        if (!json.has(k)) return false
        json.remove(k)
        prefs.edit().putString("facts", json.toString()).apply()
        return true
    }

    /** Supprime les entrées dont la clé ou le texte contient ce sujet ; renvoie combien. */
    fun forget(topic: String): Int {
        val needle = topic.lowercase().trim()
        if (needle.length < 2) return 0
        val json = allJson()
        val doomed = json.keys().asSequence().filter { it.contains(needle) || json.optString(it, "").lowercase().contains(needle) }.toList()
        doomed.forEach { json.remove(it) }
        if (doomed.isNotEmpty()) prefs.edit().putString("facts", json.toString()).apply()
        return doomed.size
    }

    fun clear() = prefs.edit().remove("facts").apply()

    private fun allJson(): JSONObject = try {
        JSONObject(prefs.getString("facts", "{}") ?: "{}")
    } catch (_: Exception) {
        JSONObject()
    }
}

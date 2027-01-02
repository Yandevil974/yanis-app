package com.yanis.arc.voice.gemini

import org.json.JSONObject

/**
 * L'enchaînement de la séance : échauffement, musculation, étirements, fin. À chaque passage, YANIS demande une fois ;
 * le « oui » entendu par le téléphone lance la suite. Pur : testable.
 */
class SportFlow {
    enum class Kind { START, WARMUP, STRETCH, SAVE }
    /** [no] : quoi dire s'il refuse. */
    data class Ask(val kind: Kind, val summary: String, val say: String, val no: String, val resume: Boolean = false, val cardio: Boolean = false)

    private val asked = HashMap<String, Long>()
    private var last = ""
    private var finishedAt = 0L
    private fun first(key: String, now: Long): Boolean {
        if (now - (asked[key] ?: -AGAIN_MS) < AGAIN_MS) return false
        asked[key] = now; return true
    }

    /** La question à poser maintenant, ou null. */
    @Synchronized fun ask(report: JSONObject?, now: Long): Ask? {
        if (report == null || report.optJSONObject("drill") != null) return null
        val live = report.optJSONObject("live")
        if (live == null) {
            finishedAt = 0L
            report.optJSONObject("cardioDone")?.let { c ->
                if (!first("save:" + c.optString("id"), now)) return null
                return Ask(Kind.SAVE, "Enregistrer ${c.optString("name")}, ${c.optInt("minutes")} minutes",
                    say("« ${c.optString("name")} » est terminé, ${c.optInt("minutes")} minutes chronométrées.", "Félicite-le en quelques mots, puis demande si tu l'enregistres."),
                    refuse("Il n'enregistre pas pour l'instant ; le chrono reste ouvert dans Fitness."))
            }
            val todo = report.optJSONObject("todo") ?: return null
            if (now - report.optLong("openedAt", 0L) !in 0L..OPEN_MS || !first("open:" + todo.optString("id"), now)) return null
            val name = todo.optString("name")
            if (todo.optBoolean("cardio")) return Ask(Kind.START, "Lancer $name",
                say("Fitness vient de s'ouvrir, sa séance du jour est « $name ».", "Demande-lui si vous la lancez."), refuse("Il ne commence pas tout de suite."), cardio = true)
            return if (todo.optBoolean("resume")) Ask(Kind.START, "Reprendre la séance $name",
                say("Fitness vient de s'ouvrir, sa séance « $name » commencée n'est pas finie.", "Demande-lui s'il la reprend maintenant."), refuse("Il ne reprend pas tout de suite."), true)
            else Ask(Kind.START, "Commencer la séance $name par l'échauffement",
                say("Fitness vient de s'ouvrir, sa séance du jour est « $name ».", "Demande-lui si vous commencez l'échauffement."), refuse("Il ne commence pas tout de suite."))
        }
        if (!live.has("warm") || live.optBoolean("suspended")) return null
        val id = live.optString("id"); last = id
        if (!live.optBoolean("finished")) finishedAt = 0L
        if (live.optBoolean("finished")) {
            if (finishedAt == 0L) finishedAt = now
            // Le ressenti du dernier exercice passe d'abord ; sans réponse, on n'attend pas indéfiniment.
            val feel = !live.isNull("ask") && live.optString("ask").isNotEmpty()
            if (feel && now - finishedAt < FEEL_MS || live.optBoolean("stretched") || !first("stretch:$id", now)) return null
            return Ask(Kind.STRETCH, "Passer aux étirements",
                say("toutes les séries sont faites.", "Félicite-le en quelques mots, puis demande si vous passez aux étirements."),
                "[SYSTÈME] Il ne veut pas d'étirements. Demande-lui en une phrase si tu termines et enregistres la séance ; à son oui, sport_coach finish.")
        }
        if (live.optBoolean("warm") || !live.optBoolean("fresh") || !first("warm:$id", now)) return null
        return Ask(Kind.WARMUP, "Commencer l'échauffement", say("la séance « ${live.optString("name")} » est ouverte.", "Demande-lui si vous commencez l'échauffement."),
            "[SYSTÈME] Il ne fait pas l'échauffement maintenant. Dis-lui en une phrase le premier exercice : ${line(live)} N'appelle aucun outil.")
    }

    /** Séance enregistrée par Fitness à la fin des étirements, ou étirements finis avec des séries en attente. */
    @Synchronized fun news(report: JSONObject?, now: Long, voiceAt: Long): String? {
        if (report == null || report.optJSONObject("drill") != null) return null
        val live = report.optJSONObject("live")
        if (live != null) {
            val left = live.optInt("all") - live.optInt("made")
            return if (live.optBoolean("stretched") && !live.optBoolean("finished") && left > 0 && first("left:" + live.optString("id"), now))
                say("les étirements sont finis, mais $left série${if (left > 1) "s ne sont pas notées" else " n'est pas notée"}.", "Demande-lui s'il les a faites, ou si tu termines la séance ainsi. Rien n'est encore enregistré.")
            else null
        }
        val done = report.optJSONArray("history")?.optJSONObject(0) ?: return null
        if (last.isEmpty() || done.optString("id") != last) return null
        last = ""
        // Terminée à sa demande : le résultat de Fitness est déjà dit.
        if (done.optString("status") != "completed" || now - voiceAt < 30_000L) return null
        return say("la séance « ${done.optString("name")} » est terminée et enregistrée.", "Annonce-le et félicite-le, sans donner de chiffre.")
    }

    private fun line(l: JSONObject) = "${l.optString("exercise")}, série ${l.optInt("set")} sur ${l.optInt("sets")}" +
        (l.optDouble("kg").takeIf { !it.isNaN() && it > 0 }?.let { ", ${if (it == Math.rint(it)) it.toLong().toString() else it.toString().replace('.', ',')} kilos" } ?: "") +
        (if (l.isNull("seconds")) ", ${l.optString("reps")} répétitions." else ", ${l.optInt("seconds")} secondes.")
    private fun refuse(fact: String) = "[SYSTÈME] $fact Dis-lui simplement que tu es là quand il veut, sans insister, sans outil."
    private fun say(fact: String, order: String) = "[SYSTÈME] Séance de sport : $fact $order Une ou deux phrases courtes, avec tes mots et une tournure nouvelle. Puis attends sa réponse, sans outil : le téléphone entend son oui et lance la suite."

    /** Ce qu'il faut faire pour commencer : [start] null si la séance est déjà ouverte, [warm] s'il faut enchaîner sur l'échauffement. */
    data class Arrival(val start: Map<String, String>?, val warm: Boolean)

    companion object {
        /** « Je suis à la salle » : d'après le compte rendu de Fitness du jour, ou null si elle n'a pas encore été ouverte. */
        fun arrival(report: JSONObject?): Arrival {
            val live = report?.optJSONObject("live"); val todo = report?.optJSONObject("todo")
            return when {
                live != null && live.optBoolean("suspended") -> Arrival(mapOf("name" to "reprise"), false)
                live != null -> Arrival(null, toWarm(live))
                todo?.optBoolean("cardio") == true -> Arrival(mapOf("name" to "cardio"), false)
                todo?.optBoolean("resume") == true -> Arrival(mapOf("name" to "reprise"), false)
                else -> Arrival(emptyMap(), true)
            }
        }
        /** Séance ouverte, aucune série faite, échauffement pas encore fait : jamais d'échauffement au milieu d'une séance. */
        fun toWarm(live: JSONObject): Boolean = live.optBoolean("fresh") && !live.optBoolean("warm") && !live.optBoolean("finished")
        private const val OPEN_MS = 180_000L
        private const val FEEL_MS = 40_000L
        private const val AGAIN_MS = 45 * 60_000L
    }
}

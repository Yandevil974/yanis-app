package com.yanis.arc.voice.gemini

import org.json.JSONObject

/**
 * YANIS présent pendant la séance : il annonce, encourage et relance au repos, et se tait pendant l'effort.
 * Décide seulement quoi dire et quand, à partir de l'état donné par Fitness. Pur : testable.
 */
class SportPresence {
    data class Live(val id: String, val made: Int, val index: Int, val exercise: String, val cue: String, val set: Int, val sets: Int, val kg: Double?, val unit: String, val reps: String,
                    val restUntil: Long, val finished: Boolean, val suspended: Boolean, val rm: Boolean, val tip: String, val best: Double?, val lastKg: Double?, val lastReps: Int, val lastAt: Long, val next: String, val name: String, val ask: String = "", val offer: String = "", val clock: Boolean = true)

    private var id = ""
    private var made = -1
    private var index = -1
    private var stuckSaid = -1
    private var finishedSaid = false
    private var changedAt = 0L
    private var backAt = 0L

    /** Retour après une coupure : la prochaine lecture redit où il en est. */
    @Synchronized fun resume(now: Long) { backAt = now }

    /** [voiceAt] : dernière commande de séance dite à la voix ; son résultat a déjà été annoncé. */
    @Synchronized fun step(l: Live, now: Long, voiceAt: Long, tone: String): String? {
        if (backAt != 0L && now - backAt < 30_000L) {
            backAt = 0L
            id = l.id; made = l.made; index = l.index; changedAt = now
            val where = if (l.finished) "toutes les séries sont faites." else "${line(l)}"
            return say(tone, "la conversation reprend, séance toujours en cours. Il en est à : $where" + (if (l.ask.isEmpty()) "" else " Ressenti attendu pour ${l.ask}."),
                "Dis en quelques mots que tu suis toujours sa séance, puis où il en est" + (if (l.ask.isEmpty()) "." else ", et demande : « C'était comment ? Facile, juste ou dur ? »"))
        }
        if (l.id != id) {
            id = l.id; made = l.made; index = l.index; stuckSaid = -1; finishedSaid = false; changedAt = now
            return if (now - voiceAt < 15_000L) null else say(tone, "la séance « ${l.name} » est ouverte. À faire : ${line(l)}", "Annonce-le et dis-lui de commencer quand il est prêt.")
        }
        if (l.suspended) return null
        val byVoice = now - voiceAt < 12_000L
        if (l.finished && l.ask.isEmpty()) {
            if (finishedSaid) return null
            finishedSaid = true; made = l.made
            return say(tone, "toutes les séries sont faites (${l.made}).", "Félicite-le en une phrase, puis demande s'il veut terminer la séance ; sport_coach finish seulement s'il le demande.")
        }
        finishedSaid = false
        if (l.made > made) {
            val same = l.index == index
            made = l.made; index = l.index; changedAt = now
            val e = l.lastKg?.takeIf { it > 0 && l.lastReps > 0 }?.let { if (l.lastReps == 1) it else it * (1 + l.lastReps / 30.0) }
            val record = same && l.best != null && e != null && e > l.best * 1.001
            if (record) return say(tone, "RECORD : ${n(l.lastKg!!)} kilos, ${l.lastReps} fois, au-dessus de sa meilleure marque.", "Fête-le en une phrase sincère. " + if (l.ask.isNotEmpty() && !byVoice) "Puis demande : « ${l.ask}, c'était comment ? Facile, juste ou dur ? »." else rest(l, now))
            return if (byVoice) null else say(tone, "série notée à l'écran${l.lastKg?.takeIf { it > 0 }?.let { " : ${n(it)} kilos, ${l.lastReps} fois" }.orEmpty()}.", if (l.ask.isNotEmpty()) "Demande seulement : « ${l.ask}, c'était comment ? Facile, juste ou dur ? », puis sport_coach feel avec sa réponse." else "Encourage-le en quelques mots, sans répéter les chiffres. ${rest(l, now)}")
        }
        if (l.index != index) {
            index = l.index; changedAt = now
            return if (byVoice) null else say(tone, "il passe à : ${line(l)}", "Annonce-le.")
        }
        val left = l.restUntil - now
        // Les temps du repos sont dits par SportVoice.
        if (l.restUntil > 0L) changedAt = maxOf(changedAt, l.restUntil)
        // Longtemps sans série après le repos : peut-être oubliée, peut-être une pause. Une seule question par série.
        if (left <= 0L && stuckSaid != l.made && now - maxOf(changedAt, l.restUntil) > 210_000L) {
            stuckSaid = l.made
            return say(tone, "aucune série notée depuis plus de trois minutes, à : ${line(l)}", "Demande en une phrase si la série est faite, et combien.")
        }
        return null
    }
    private fun rest(l: Live, now: Long): String = ((l.restUntil - now) / 1000).let { if (it > 15) "Repos : ${it / 60} min ${it % 60} s ; dis-le." else "" }
    private fun n(v: Double) = if (v == Math.rint(v)) v.toLong().toString() else String.format(java.util.Locale.FRANCE, "%.1f", v)
    private fun line(l: Live) = "${l.exercise}, ${l.cue.ifEmpty { "série ${l.set} sur ${l.sets}" }}${l.kg?.takeIf { it > 0 }?.let { ", ${n(it)} kilos ${l.unit}".trimEnd() }.orEmpty()}, ${l.reps}." + (if (l.offer.isEmpty()) "" else " Proposition de charge, pas encore acceptée : ${l.offer} Demande s'il valide, puis sport_coach load avec yes.")
    private fun say(tone: String, facts: String, order: String) = "[SYSTÈME] Séance de sport en cours, ton $tone. Donnée de Fitness : $facts $order Deux phrases courtes au plus, avec tes mots et une autre tournure que la dernière fois, sans outil maintenant, sans chiffre inventé."

    companion object {
        fun live(report: JSONObject?): Live? {
            val o = report?.optJSONObject("live") ?: return null
            fun d(j: JSONObject?, k: String) = if (j == null || j.isNull(k)) null else j.optDouble(k).takeIf { !it.isNaN() }
            fun s(k: String) = if (o.isNull(k)) "" else o.optString(k)
            val last = o.optJSONObject("last")
            return Live(s("id"), o.optInt("made"), o.optInt("index"), s("exercise"), s("cue"), o.optInt("set"), o.optInt("sets"), d(o, "kg"), s("unit"),
                if (!o.isNull("seconds")) "${o.optInt("seconds")} secondes" else "${s("reps")} répétitions", if (o.optBoolean("restPaused")) 0L else o.optLong("restUntil", 0L), o.optBoolean("finished"), o.optBoolean("suspended"),
                o.optBoolean("rmTest"), s("tip"), d(o, "best"), d(last, "kg"), last?.optInt("reps") ?: 0, last?.optLong("at") ?: 0L, s("next"), s("name"), s("ask"), s("offer"), o.optBoolean("clock", true))
        }
    }
}

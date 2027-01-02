package com.yanis.arc.control

import org.json.JSONObject

/**
 * Résumé du jour publié par Yanis Fitness Evolution (sans photo, poids ni journal alimentaire ; le plan de repas prévu est inclus).
 * Pur Kotlin : tout est testable sans téléphone. Rien n'est inventé : une information
 * absente du résumé n'est jamais annoncée.
 */
data class SportSummary(
    val ready: Boolean,
    val date: String,
    val profile: String,
    val today: List<Ev>,
    val nextName: String?,
    val nextDate: String?,
    val nextTime: String?,
    val workoutActive: Boolean,
    val workoutName: String,
    val exDone: Int,
    val exTotal: Int,
    val setsDone: Int,
    val setsTotal: Int,
    val stopped: Boolean,
    val checkInToday: Boolean,
    val painToday: Boolean,
    val nutritionToday: Boolean,
    val daysSinceWeighIn: Int?,
    val daysSincePhoto: Int?,
    val reminders: List<String>,
    val findings: List<String>,
    val at: Long = 0L,
    val mealPlans: List<MealPlan> = emptyList()
) {
    data class Ev(val name: String, val status: String, val time: String?)
    data class Meal(val name: String, val kcal: Int, val items: List<Pair<String, Int>>)
    data class MealPlan(val date: String, val kcal: Int, val meals: List<Meal>)

    /** Séances prévues aujourd'hui et pas encore faites. */
    val plannedToday: List<Ev> get() = today.filter { it.status == "planned" }

    companion object {
        fun parse(json: String?): SportSummary? {
            if (json.isNullOrBlank()) return null
            val j = runCatching { JSONObject(json) }.getOrNull() ?: return null
            if (!j.optBoolean("ready", false)) return SportSummary(false, "", "", emptyList(), null, null, null, false, "", 0, 0, 0, 0, false, false, false, false, null, null, emptyList(), emptyList())
            val evs = j.optJSONArray("today")?.let { a ->
                (0 until a.length()).mapNotNull { i ->
                    a.optJSONObject(i)?.let { Ev(it.optString("name"), it.optString("status", "planned"), it.optString("time").takeIf { t -> t.isNotBlank() }) }
                }
            }.orEmpty()
            val next = j.optJSONObject("next")
            val w = j.optJSONObject("workout")
            fun days(key: String): Int? = if (j.isNull(key) || !j.has(key)) null else j.optInt(key, -1).takeIf { it >= 0 }
            return SportSummary(
                ready = true,
                date = j.optString("date"),
                profile = j.optString("profile"),
                today = evs,
                nextName = next?.optString("name")?.takeIf { it.isNotBlank() },
                nextDate = next?.optString("date")?.takeIf { it.isNotBlank() },
                nextTime = next?.optString("time")?.takeIf { it.isNotBlank() },
                workoutActive = w?.optBoolean("active", false) == true,
                workoutName = w?.optString("name").orEmpty(),
                exDone = w?.optInt("exercisesDone", 0) ?: 0,
                exTotal = w?.optInt("exercisesTotal", 0) ?: 0,
                setsDone = w?.optInt("setsDone", 0) ?: 0,
                setsTotal = w?.optInt("setsTotal", 0) ?: 0,
                stopped = w?.optBoolean("stopped", false) == true,
                checkInToday = j.optBoolean("checkInToday", false),
                painToday = j.optBoolean("painToday", false),
                nutritionToday = j.optBoolean("nutritionToday", false),
                daysSinceWeighIn = days("daysSinceWeighIn"),
                daysSincePhoto = days("daysSincePhoto"),
                reminders = j.optJSONArray("reminders")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }.orEmpty(),
                findings = j.optJSONArray("findings")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("title")?.takeIf { t -> t.isNotBlank() } } }.orEmpty(),
                at = j.optLong("at", 0L),
                mealPlans = parsePlans(j)
            )
        }

        private fun parsePlans(j: JSONObject): List<MealPlan> = j.optJSONArray("mealPlans")?.let { a ->
            (0 until a.length()).mapNotNull { i ->
                val o = a.optJSONObject(i) ?: return@mapNotNull null
                val date = o.optString("date").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val meals = o.optJSONArray("meals")?.let { ms ->
                    (0 until ms.length()).mapNotNull { k ->
                        val m = ms.optJSONObject(k) ?: return@mapNotNull null
                        val name = m.optString("name").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                        val items = m.optJSONArray("items")?.let { its ->
                            (0 until its.length()).mapNotNull { n ->
                                val it2 = its.optJSONArray(n) ?: return@mapNotNull null
                                val food = it2.optString(0).takeIf { f -> f.isNotBlank() } ?: return@mapNotNull null
                                food to it2.optInt(1, 0)
                            }
                        }.orEmpty()
                        Meal(name, m.optInt("kcal", 0), items)
                    }
                }.orEmpty()
                if (meals.isEmpty()) null else MealPlan(date, o.optInt("kcal", 0), meals)
            }
        }.orEmpty()

        /** « 1 » grammes en lecture naturelle : pas de décimales, pas de zéro seul. */
        private fun foodSpoken(food: String, grams: Int): String =
            if (grams > 0) "${food.lowercase(java.util.Locale.FRANCE)} $grams grammes" else food.lowercase(java.util.Locale.FRANCE)

        private fun plural(n: Int, one: String, many: String) = if (n > 1) many else one

        private fun dayLabel(date: String, todayKey: String): String = when {
            date == todayKey -> "aujourd'hui"
            else -> runCatching {
                val d = java.time.LocalDate.parse(date)
                val t = java.time.LocalDate.parse(todayKey)
                when (java.time.temporal.ChronoUnit.DAYS.between(t, d)) {
                    1L -> "demain"
                    else -> d.format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM", java.util.Locale.FRANCE))
                }
            }.getOrDefault(date)
        }
    }

    /** Le résumé date d'un autre jour : à dire, car les séances annoncées peuvent avoir changé. */
    fun isStale(todayKey: String): Boolean = ready && date != todayKey

    /** Phrase d'état pour la voix. [todayKey] au format AAAA-MM-JJ. */
    fun spoken(todayKey: String): String {
        if (!ready) return "L'appli de sport n'a encore rien partagé avec moi. Ouvrez-la une fois pour qu'elle publie votre résumé."
        val parts = ArrayList<String>()
        if (isStale(todayKey)) parts.add("Attention : le résumé de l'appli de sport date du ${dayLabel(date, todayKey)}. Ouvrez-la pour l'actualiser.")
        if (workoutActive) {
            parts.add(
                if (stopped) "Séance en cours : $workoutName, arrêtée par sécurité."
                else "Séance en cours : $workoutName, $exDone exercice${if (exDone > 1) "s" else ""} terminé${if (exDone > 1) "s" else ""} sur $exTotal, $setsDone série${if (setsDone > 1) "s" else ""} sur $setsTotal."
            )
        } else {
            val planned = plannedToday
            val done = today.filter { it.status == "completed" || it.status == "partial" }
            when {
                planned.isNotEmpty() -> parts.add("Au programme aujourd'hui : " + planned.joinToString(", ") { it.name + (it.time?.let { t -> " à $t" } ?: "") } + ".")
                done.isNotEmpty() -> parts.add("Séance déjà faite aujourd'hui : " + done.joinToString(", ") { it.name } + ".")
                else -> parts.add("Pas de séance prévue aujourd'hui.")
            }
            if (planned.isEmpty() && nextName != null && nextDate != null && nextDate != date)
                parts.add("Prochaine séance : $nextName, ${dayLabel(nextDate, todayKey)}${nextTime?.let { " à $it" } ?: ""}.")
        }
        if (painToday) parts.add("Une douleur est signalée aujourd'hui dans l'appli : mieux vaut ne pas lancer de séance.")
        if (!checkInToday) parts.add("Le bilan du jour n'est pas encore fait.")
        daysSinceWeighIn?.takeIf { it >= 7 }?.let { parts.add("Dernière pesée il y a $it jours.") }
        daysSincePhoto?.takeIf { it >= 28 }?.let { parts.add("Dernières photos de suivi il y a $it jours.") }
        if (reminders.isNotEmpty()) parts.add("À prévoir : " + reminders.joinToString(", ") + ".")
        return parts.joinToString(" ")
    }

    /**
     * Rappel proactif : un texte court à afficher, ou null s'il n'y a rien d'utile à dire.
     * [canStart] est vrai quand on peut proposer de lancer la séance (aucune douleur, rien en cours).
     */
    data class Nudge(val title: String, val text: String, val canStart: Boolean)

    fun nudge(todayKey: String): Nudge? {
        if (!ready || isStale(todayKey)) return null
        val lines = ArrayList<String>()
        var canStart = false
        var title = "YANIS — sport"
        if (workoutActive) {
            if (!stopped) lines.add("Séance en cours : $workoutName, $setsDone série${if (setsDone > 1) "s" else ""} sur $setsTotal.")
        } else if (painToday) {
            lines.add("Douleur signalée aujourd'hui : pas de séance proposée.")
        } else {
            val planned = plannedToday
            if (planned.isNotEmpty()) {
                title = "YANIS — séance du jour"
                lines.add(planned.joinToString(", ") { it.name + (it.time?.let { t -> " à $t" } ?: "") } + ". Je la lance ?")
                canStart = true
            }
        }
        if (!checkInToday) lines.add("Bilan du jour à remplir.")
        daysSinceWeighIn?.takeIf { it >= 7 }?.let { lines.add("Pesée : il y a $it jours.") }
        daysSincePhoto?.takeIf { it >= 28 }?.let { lines.add("Photos de suivi : il y a $it jours.") }
        reminders.forEach { lines.add("$it à prévoir.") }
        if (lines.isEmpty()) return null
        return Nudge(title, lines.joinToString(" "), canStart)
    }

    /** Plan prévu pour une date, ou null si le résumé ne le contient pas. */
    fun planFor(dateKey: String): MealPlan? = mealPlans.firstOrNull { it.date == dateKey }

    /**
     * Fiche de repas de demain, lue le soir. Détail complet : repas, calories, aliments et quantités.
     * Sans plan pour demain (résumé trop ancien, profil incomplet) : une phrase honnête, rien d'inventé.
     */
    fun mealsEvening(todayKey: String): String {
        val tomorrow = runCatching { java.time.LocalDate.parse(todayKey).plusDays(1).toString() }.getOrNull()
            ?: return "Je ne peux pas lire la fiche de repas de demain."
        val plan = tomorrow.let { planFor(it) }
            ?: return "Je n'ai pas la fiche de repas de demain : ouvrez l'appli de sport une fois pour qu'elle me la transmette."
        val body = plan.meals.joinToString(" ") { m ->
            "${m.name}, ${m.kcal} calories" + (if (m.items.isNotEmpty()) " : " + m.items.joinToString(", ") { foodSpoken(it.first, it.second) } else "") + "."
        }
        return "Fiche de repas de demain. $body Au total ${plan.kcal} calories."
    }

    /** Fiche de repas d'un jour (0 = aujourd'hui, 1 = demain…), avec les quantités. */
    fun mealsDay(todayKey: String, offset: Int): String {
        val key = runCatching { java.time.LocalDate.parse(todayKey).plusDays(offset.toLong().coerceIn(0, 2)).toString() }.getOrNull()
            ?: return "Je ne peux pas lire la fiche de repas."
        val plan = planFor(key)
            ?: return "Je n'ai pas la fiche de repas de ce jour : ouvrez l'appli de sport une fois pour qu'elle me la transmette."
        val body = plan.meals.joinToString(" ") { m ->
            "${m.name}, ${m.kcal} calories" + (if (m.items.isNotEmpty()) " : " + m.items.joinToString(", ") { foodSpoken(it.first, it.second) } else "") + "."
        }
        return "Fiche de repas ${dayLabel(key, todayKey)}. $body Au total ${plan.kcal} calories."
    }

    /** Version courte pour le briefing du matin : les repas du jour et le total, sans les quantités. */
    fun mealsToday(todayKey: String): String? {
        val plan = planFor(todayKey) ?: return null
        return plan.meals.joinToString(", ") { "${it.name} ${it.kcal}" } + ". Total ${plan.kcal} calories."
    }
}

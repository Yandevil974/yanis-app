package com.yanis.arc.briefing

/** Repère la prochaine séance de sport dans les rendez-vous du jour, par le titre. Pure : testable. */
object SportPlan {
    data class Ev(val title: String, val startMs: Long)

    private val keywords = listOf(
        "sport", "séance", "seance", "entraînement", "entrainement", "muscu", "fitness",
        "course", "running", "natation", "handisport", "gym", "salle"
    )

    fun isSport(title: String): Boolean {
        val t = title.lowercase()
        return keywords.any { t.contains(it) }
    }

    /** La prochaine séance qui n'a pas encore commencé, ou null. */
    fun pick(events: List<Ev>, nowMs: Long): Ev? =
        events.filter { it.startMs >= nowMs && isSport(it.title) }.minByOrNull { it.startMs }

    fun spoken(next: Ev?, timeLabel: String?): String =
        if (next == null) "Pas de séance de sport dans votre agenda aujourd'hui."
        else "Séance de sport : ${next.title}${if (timeLabel != null) ", à $timeLabel" else ""}."
}

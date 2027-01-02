package com.yanis.arc.data

/**
 * Urgence d'une notification, jugée par des règles simples et visibles (pas en devinant le contenu) :
 * appel, alarme, appel manqué ou contact prioritaire = 3 ; rappel, événement ou notification classée importante = 2 ;
 * message ou e-mail = 1 ; le reste = 0.
 */
object NotifUrgency {
    const val URGENT = 2

    fun score(category: String?, importance: Int, title: String, priorityNames: List<String>): Int {
        val cat = category?.lowercase().orEmpty()
        if (cat == "call" || cat == "alarm" || cat == "missed_call") return 3
        val t = title.lowercase()
        if (priorityNames.any { it.isNotBlank() && t.contains(it.trim().lowercase()) }) return 3
        if (cat == "reminder" || cat == "event") return 2
        if (importance >= 4) return 2
        if (cat == "msg" || cat == "email") return 1
        return 0
    }

    fun isUrgent(score: Int): Boolean = score >= URGENT

    private fun scoreOf(n: YanisNotif, names: List<String>) = score(n.category, n.importance, n.title, names)

    /** Les urgentes d'abord, puis les plus récentes. */
    fun sorted(list: List<YanisNotif>, names: List<String>): List<YanisNotif> =
        list.sortedWith(compareByDescending<YanisNotif> { scoreOf(it, names) }.thenByDescending { it.postedAt })

    private fun line(n: YanisNotif) = "${n.appLabel.lowercase()} : ${n.title.ifBlank { n.text }.ifBlank { "sans titre" }}"

    /** Phrase dite à voix haute : l'urgent d'abord, le reste résumé en une phrase. */
    fun spoken(list: List<YanisNotif>, names: List<String>, maxUrgent: Int = 3): String {
        if (list.isEmpty()) return "Aucune notification en attente."
        val urgent = list.filter { isUrgent(scoreOf(it, names)) }.sortedByDescending { it.postedAt }
        val others = list.size - urgent.size
        val tail = when {
            others <= 0 -> ""
            else -> " Et $others autre${if (others > 1) "s" else ""} notification${if (others > 1) "s" else ""}, rien d'urgent."
        }
        if (urgent.isEmpty()) {
            val top = sorted(list, names).take(2).joinToString(" ; ") { line(it) }
            return "Rien d'urgent. Vous avez ${list.size} notification${if (list.size > 1) "s" else ""}. Les plus récentes : $top."
        }
        val shown = urgent.take(maxUrgent).joinToString(" ; ") { line(it) }
        val more = if (urgent.size > maxUrgent) " Et ${urgent.size - maxUrgent} autre${if (urgent.size - maxUrgent > 1) "s" else ""} urgente${if (urgent.size - maxUrgent > 1) "s" else ""}." else ""
        return "Urgent : $shown.$more$tail"
    }
}

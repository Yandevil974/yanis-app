package com.yanis.arc.briefing

import com.yanis.arc.data.IdleLines
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Vol ou train du lendemain, repéré dans l'agenda : rappel de l'heure et des affaires. Pur : testable. */
object Trip {
    private val plane = Regex("\\b(vol|vols|avion|flight|aeroport|embarquement|decollage)\\b")
    private val train = Regex("\\b(train|tgv|gare|eurostar|ouigo)\\b")

    fun text(events: List<IdleLines.Event>, day: LocalDate, zone: ZoneId): String? {
        val e = events.filter { Instant.ofEpochMilli(it.startMs).atZone(zone).toLocalDate() == day }.sortedBy { it.startMs }.firstOrNull { kind(it.title) != null } ?: return null
        val at = Instant.ofEpochMilli(e.startMs).atZone(zone)
        fun h(t: java.time.ZonedDateTime) = "%d h %02d".format(t.hour, t.minute).removeSuffix(" 00")
        val head = "Demain vous voyagez : ${e.title.trim()}, à ${h(at)}."
        return if (kind(e.title) == plane) "$head Si c'est l'heure du décollage, visez l'aéroport vers ${h(at.minusHours(3))}, et vérifiez auprès de votre compagnie. " +
            "Pense au passeport ou à la carte d'identité, au chargeur, aux médicaments et à la valise."
        else "$head Prévoyez d'arriver une demi-heure avant, avec votre billet, votre pièce d'identité et votre chargeur."
    }

    private fun kind(title: String): Regex? {
        val t = Normalizer.normalize(title.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        return if (plane.containsMatchIn(t)) plane else if (train.containsMatchIn(t)) train else null
    }
}

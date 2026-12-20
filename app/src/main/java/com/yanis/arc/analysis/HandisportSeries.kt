package com.yanis.arc.analysis

import org.json.JSONObject

/** Un relevé d'un sportif dans une discipline. */
data class SeriesPoint(val date: String, val value: Double)

data class DisciplineSeries(val key: String, val name: String, val unit: String, val higherIsBetter: Boolean, val points: List<SeriesPoint>)

data class AthleteSeries(val id: String, val name: String, val disciplines: List<DisciplineSeries>)

object HandisportSeries {
    /** Lit la réponse de Yanis Handisport (méthode « series ») ; null si elle est illisible. */
    fun parse(json: String): List<AthleteSeries>? {
      return try {
        val root = JSONObject(json)
        val arr = root.optJSONArray("athletes") ?: return null
        val out = ArrayList<AthleteSeries>()
        for (i in 0 until arr.length()) {
            val a = arr.optJSONObject(i) ?: continue
            val ds = ArrayList<DisciplineSeries>()
            val darr = a.optJSONArray("disciplines")
            if (darr != null) for (j in 0 until darr.length()) {
                val d = darr.optJSONObject(j) ?: continue
                val pts = ArrayList<SeriesPoint>()
                val parr = d.optJSONArray("points")
                if (parr != null) for (k in 0 until parr.length()) {
                    val p = parr.optJSONObject(k) ?: continue
                    val v = p.optDouble("valeur", Double.NaN)
                    if (!v.isNaN()) pts.add(SeriesPoint(p.optString("date"), v))
                }
                ds.add(DisciplineSeries(d.optString("key"), d.optString("name"), d.optString("unit"), d.optString("dir") != "down", pts))
            }
            out.add(AthleteSeries(a.optString("id"), a.optString("name"), ds))
        }
        out
      } catch (_: Exception) { null }
    }

    /** Les relevés, dans l'ordre où ils ont été faits, avec la date comme source. */
    fun readings(d: DisciplineSeries): List<Reading> =
        d.points.mapIndexed { i, p -> Reading("Séance ${i + 1}", p.value, if (p.date.isBlank()) "relevé ${i + 1}" else "relevé du ${p.date}") }
}

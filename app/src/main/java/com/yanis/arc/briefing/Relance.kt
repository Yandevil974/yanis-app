package com.yanis.arc.briefing

import android.app.NotificationManager
import android.content.Context
import com.yanis.arc.data.Ledger
import com.yanis.arc.data.MessageAlert
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Relances automatiques (fin de l'étape 5 d'AIOS) : deux passages par jour, 12 h 30 et 18 h 30, seulement s'il y a
 * quelque chose à dire. Une même chose est relancée deux fois au plus, jamais deux fois en moins de 20 heures.
 * Rien n'est envoyé : une réponse passe toujours par l'accord à voix haute.
 * Le contenu des messages reçus n'est pas repris ici (seulement qui et sur quelle appli).
 */
object Relance {
    val WINDOWS = listOf(12 * 60 + 30, 18 * 60 + 30)
    const val MAX_ASKS = 2
    private const val HOUR = 3_600_000L
    private const val DAY = 24 * HOUR
    private const val MIN_GAP = 20 * HOUR
    private const val MESSAGE_WAIT = 4 * HOUR
    private const val PROMISE_MAX_AGE = 14 * DAY
    private const val MAX_ITEMS = 3

    private const val CHANNEL = "yanis_relance_voice"
    private const val NOTIF_ID = 7421
    private const val REQ_OPEN = 7422

    /** Moment à partir duquel une promesse peut être relancée, d'après ses mots. Pure : testable. */
    fun dueAt(text: String, at: Long, mine: Boolean, zone: ZoneId): Long {
        val t = text.lowercase()
        val said = Instant.ofEpochMilli(at).atZone(zone)
        fun on(days: Long, h: Int) = said.toLocalDate().plusDays(days).atTime(LocalTime.of(h, 0)).atZone(zone).toInstant().toEpochMilli()
        Regex("dans (\\d{1,3}|un|une|deux|trois) ?(min|h|jour|semaine)").find(t)?.let { m ->
            val n = when (val w = m.groupValues[1]) { "un", "une" -> 1L; "deux" -> 2L; "trois" -> 3L; else -> w.toLong() }
            return at + n * when (m.groupValues[2]) { "min" -> 60_000L; "h" -> HOUR; "jour" -> DAY; else -> 7 * DAY }
        }
        if ("après-demain" in t || "apres-demain" in t || "après demain" in t) return on(2, 12)
        if ("demain" in t) return on(1, if ("soir" in t) 18 else 12)
        if ("ce soir" in t) return on(0, 18).coerceAtLeast(at + HOUR)
        if ("semaine prochaine" in t) return on(7, 12)
        val names = listOf("lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche")
        names.indexOfFirst { Regex("\\b$it\\b").containsMatchIn(t) }.takeIf { it >= 0 }?.let { i ->
            val days = (DayOfWeek.of(i + 1).value - said.dayOfWeek.value + 7) % 7
            return on(if (days == 0) 7L else days.toLong(), 12)
        }
        if ("tout à l'heure" in t || "tout de suite" in t || "plus tard" in t) return at + 3 * HOUR
        return at + if (mine) DAY else 2 * DAY
    }

    data class Plan(val text: String, val state: Ledger.State)

    private fun mayAsk(asked: Int, askedAt: Long, now: Long) = asked < MAX_ASKS && now - askedAt >= MIN_GAP

    private fun clean(s: String, max: Int) = s.replace(Regex("[\\[\\]|\\s]+"), " ").trim().take(max)

    /** Ce qu'il y a à relancer maintenant et l'état du carnet mis à jour ; null s'il n'y a rien à dire. Pure : testable. */
    fun plan(st: Ledger.State, now: Long, zone: ZoneId): Plan? {
        val due = st.promises.filter { now - it.at <= PROMISE_MAX_AGE && mayAsk(it.asked, it.askedAt, now) && dueAt(it.text, it.at, it.mine, zone) <= now }
        val mine = due.filter { it.mine }.sortedBy { it.at }.take(MAX_ITEMS)
        val theirs = due.filterNot { it.mine }.sortedBy { it.at }.distinctBy { it.who.lowercase() }.take(MAX_ITEMS - mine.size)
        val open = st.open.filter { !it.opened && now - it.at in MESSAGE_WAIT..(3 * DAY) && mayAsk(it.asked, it.askedAt, now) }
            .sortedBy { it.at }.take(MAX_ITEMS - mine.size - theirs.size)
        if (mine.isEmpty() && theirs.isEmpty() && open.isEmpty()) return null
        val parts = ArrayList<String>()
        if (mine.isNotEmpty()) parts.add("Vous aviez promis : " + mine.joinToString(" ; ") { "à ${clean(it.who, 40)}, « ${clean(it.text, 90)} »" } + ".")
        if (theirs.isNotEmpty()) parts.add("Vous attendez peut-être toujours une suite de : " + theirs.joinToString(", ") { clean(it.who, 40) } + ".")
        if (open.isNotEmpty()) parts.add("Peut-être sans réponse : " + open.joinToString(", ") { "${clean(it.who, 40)} sur ${clean(it.app, 30)}" } + ".")
        val asked = (mine + theirs).toSet()
        return Plan(parts.joinToString(" "), st.copy(
            promises = st.promises.map { if (it in asked) it.copy(asked = it.asked + 1, askedAt = now) else it },
            open = st.open.map { if (it in open) it.copy(asked = it.asked + 1, askedAt = now) else it }
        ))
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("yanis_relance", Context.MODE_PRIVATE)
    fun isOn(ctx: Context) = prefs(ctx).getBoolean("on", true)
    fun setOn(ctx: Context, on: Boolean): String {
        prefs(ctx).edit().putBoolean("on", on).apply()
        return if (on) "D'accord, je vous relance à nouveau sur vos promesses et vos messages en attente."
        else "D'accord, je ne vous relance plus. Dites « tu peux me relancer » pour les remettre."
    }

    /** Passage prévu. Silencieux si coupé, en mode travail ou voiture, en Ne pas déranger, ou s'il n'y a rien à dire. */
    fun run(ctx: Context): String? {
        val app = ctx.applicationContext
        if (!isOn(app) || MessageAlert.isMuted(app, "", "", 0L) || MessageAlert.mode(app).isNotEmpty()) return null
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return null
        if (nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL) return null
        // Un passage réveillé trop tard par Android (téléphone éteint, économie d'énergie) ne parle pas la nuit.
        if (ZonedDateTime.now().hour !in 8..21) return null
        // Rien à dire : la place reste libre pour un autre rappel.
        plan(Ledger.load(app), System.currentTimeMillis(), ZoneId.systemDefault()) ?: return null
        when (val t = Pace.claim(app, Pace.Kind.RELANCE)) {
            is Pace.Turn.Later -> { SportReminder.postponeFollowup(app, t.minutes); return null }
            Pace.Turn.Drop -> return null
            Pace.Turn.Go -> {}
        }
        var text: String? = null
        Ledger.update(app) { st ->
            val p = plan(st, System.currentTimeMillis(), ZoneId.systemDefault())
            text = p?.text
            p?.state ?: st
        }
        val said = text ?: return null
        MorningBriefing.postVoice(app, CHANNEL, "Relances (lues à voix haute)", NOTIF_ID, REQ_OPEN,
            "YANIS — à ne pas oublier", said, MorningBriefing.MARK_RELANCE + said, wake = false)
        return said
    }
}

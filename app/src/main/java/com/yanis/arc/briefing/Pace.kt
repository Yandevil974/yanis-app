package com.yanis.arc.briefing

import android.content.Context
import com.yanis.arc.data.ProactivePrefs
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Un seul Yanis, un seul rythme : tous ses rappels se partagent la journée au lieu de s'empiler.
 * Une demi-heure au moins entre deux ; un rappel à heure fixe (sport, repas, bilan, briefing) garde son heure, les autres se décalent.
 * Une relance et une initiative par jour au plus : le bilan du soir redit les promesses et les messages en attente.
 * Les messages reçus, la séance qu'il a reportée et les réponses qu'il attend ne passent pas par ici. Logique pure testable : [decide].
 */
object Pace {
    /** [optional] : peut être abandonné pour aujourd'hui ; sinon il est seulement décalé. */
    enum class Kind(val optional: Boolean) { PLAN(false), AGENDA(false), SPORT_AGAIN(true), RELANCE(true), INITIATIVE(true) }
    sealed interface Turn {
        data object Go : Turn
        data object Drop : Turn
        data class Later(val minutes: Int) : Turn
    }

    const val GAP = 30
    private const val WAIT = 90
    private const val END = 21 * 60 + 45

    /**
     * [now], [last] (dernier rappel du jour, ou null) et [fixed] (rappels à heure fixe du jour) en minutes depuis minuit.
     * [done] : ce genre est déjà passé aujourd'hui. [talking] : une conversation est ouverte.
     */
    fun decide(kind: Kind, now: Int, last: Int?, fixed: List<Int>, done: Boolean, talking: Boolean = false): Turn {
        if (done && kind.optional) return Turn.Drop
        val busy = fixed + listOfNotNull(last, now.takeIf { talking })
        val at = (now..now + WAIT).firstOrNull { t -> busy.none { kotlin.math.abs(t - it) < GAP } }
        if (at == now) return Turn.Go
        // Plus de place : un rappel facultatif attend demain, un rappel choisi par lui passe quand même.
        if (at == null || at > END) return if (kind.optional) Turn.Drop else Turn.Go
        return Turn.Later(at - now)
    }

    // ---- téléphone
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("yanis_rythme", Context.MODE_PRIVATE)
    fun lastAt(ctx: Context): Long = prefs(ctx).getLong("last", 0L)

    private fun fixed(ctx: Context, now: ZonedDateTime): List<Int> {
        val out = arrayListOf(Evening.MINUTES)
        if (ProactivePrefs.sportNudges(ctx) && com.yanis.arc.control.SportBridge.isInstalled(ctx)) {
            if (ProactivePrefs.sportQuietDay(ctx) != now.toLocalDate().toString()) out += ProactivePrefs.sportNudgeMinutes(ctx)
            out += SportReminder.MEALS_MINUTES
        }
        MorningBriefing.load(ctx).let { if (it.enabled && it.days and (1 shl now.dayOfWeek.ordinal) != 0) out += it.hour * 60 + it.minute }
        return out
    }

    /** Un rappel à heure fixe vient de partir. */
    @Synchronized fun posted(ctx: Context) { prefs(ctx).edit().putLong("last", System.currentTimeMillis()).apply() }

    /** À demander juste avant d'afficher, quand il y a vraiment quelque chose à dire. [Turn.Go] réserve la place. */
    @Synchronized fun claim(ctx: Context, kind: Kind): Turn {
        val now = ZonedDateTime.now(); val today = now.toLocalDate()
        val p = prefs(ctx)
        val last = p.getLong("last", 0L).takeIf { it > 0L }?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()) }?.takeIf { it.toLocalDate() == today }
        val turn = decide(kind, now.hour * 60 + now.minute, last?.let { it.hour * 60 + it.minute }, fixed(ctx, now), p.getString("day_${kind.name}", "") == today.toString(),
            com.yanis.arc.voice.gemini.GeminiForegroundService.running)
        if (turn == Turn.Go) p.edit().putLong("last", now.toInstant().toEpochMilli()).putString("day_${kind.name}", today.toString()).apply()
        return turn
    }
}

package com.yanis.arc.voice.gemini

import android.content.Context
import com.yanis.arc.briefing.AgendaThursday
import com.yanis.arc.briefing.Evening
import com.yanis.arc.briefing.MorningBriefing
import com.yanis.arc.briefing.Plan2027Reminder
import com.yanis.arc.control.PhoneCalendar
import com.yanis.arc.control.SportBridge
import com.yanis.arc.control.SportCoach
import com.yanis.arc.data.AgendaBook
import com.yanis.arc.data.Plan2027
import com.yanis.arc.data.Plan2027Store
import java.time.LocalDate

/** Ce que « Mon 2027 » à la voix demande au téléphone. Séparé pour rejouer de vraies conversations dans les tests, à chaque compilation. */
interface PlanDesk {
    val today: LocalDate
    var view: String?
    fun load(): Plan2027.State
    fun update(change: (Plan2027.State) -> Plan2027.State): Plan2027.State
    /** Vrai si Fitness vient de répondre. */
    fun sync(): Boolean = false
    /** Enregistre dans Fitness une séance déjà faite. null : Fitness n'est pas là. */
    fun completeSession(name: String, date: String): SportCoach.Reply? = null
    fun schedule() {}
    fun later(minutes: Int) {}
    /** null : Fitness n'est pas là. */
    fun sendGoal(json: String): SportCoach.Reply? = null
    fun month(): String? = null
    fun rdv(days: Int): List<AgendaBook.Rdv> = emptyList()
    fun routines(): List<Plan2027.Routine> = emptyList()
}

class PhoneDesk(private val context: Context) : PlanDesk {
    override val today: LocalDate get() = LocalDate.now()
    override var view: String?
        get() = Plan2027Store.view.value
        set(v) { Plan2027Store.view.value = v }
    override fun load() = Plan2027Store.load(context)
    override fun update(change: (Plan2027.State) -> Plan2027.State) = Plan2027Store.update(context, change)
    override fun sync(): Boolean = runCatching { Plan2027Store.syncSport(context, SportBridge.coach(context, 5_000L)) }.getOrDefault(false)
    override fun completeSession(name: String, date: String): SportCoach.Reply? = if (!SportBridge.isInstalled(context)) null
        else SportBridge.coachCommand(context, "complete", mapOf("name" to name, "date" to date))
    override fun schedule() = Plan2027Reminder.schedule(context)
    override fun later(minutes: Int) = Plan2027Reminder.later(context, minutes)
    override fun sendGoal(json: String): SportCoach.Reply? = if (!SportBridge.isInstalled(context)) null
        else SportBridge.coachCommand(context, "edit", mapOf("json" to json)).also { if (it.ok) Plan2027Store.goalAt = System.currentTimeMillis() }
    override fun month() = com.yanis.arc.briefing.MonthPointData.read(context, today)
    override fun rdv(days: Int) = if (PhoneCalendar.canRead(context)) PhoneCalendar.upcoming(context, today, days) else emptyList()
    override fun routines() = routines(context)

    companion object {
        /** Les rendez-vous de YANIS avec lui, à leur heure réelle : ils se lisent dans les réglages, jamais recopiés. */
        fun routines(ctx: Context): List<Plan2027.Routine> = runCatching {
            val m = MorningBriefing.load(ctx); val r = Plan2027Store.load(ctx).reminder
            listOfNotNull(
                Plan2027.Routine("Briefing du matin", m.hour * 60 + m.minute, (1..7).filter { m.days shr (it - 1) and 1 == 1 }.toSet()).takeIf { m.enabled },
                Plan2027.Routine("Check du jour", r.minutes, r.days).takeIf { r.on },
                Plan2027.Routine("Bilan du soir", Evening.MINUTES, (1..7).toSet()),
                Plan2027.Routine("Point agenda", AgendaThursday.minutes(ctx), setOf(4), AgendaBook.FIRST_THURSDAY).takeIf { AgendaThursday.on(ctx) }
            )
        }.getOrDefault(emptyList())
    }
}

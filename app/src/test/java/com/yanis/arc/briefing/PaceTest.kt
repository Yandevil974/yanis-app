package com.yanis.arc.briefing

import com.yanis.arc.briefing.Pace.Kind
import com.yanis.arc.briefing.Pace.Turn
import org.junit.Assert.assertEquals
import org.junit.Test

class PaceTest {
    private fun h(hour: Int, min: Int = 0) = hour * 60 + min
    private val fixed = listOf(h(21), h(17, 30), h(20, 30))

    @Test fun alone() = assertEquals(Turn.Go, Pace.decide(Kind.RELANCE, h(12, 30), null, fixed, false))

    @Test fun theYearCheckLeavesTheSportReminderItsHour() {
        assertEquals(Turn.Later(30), Pace.decide(Kind.PLAN, h(17, 30), null, fixed, false))
        assertEquals(Turn.Go, Pace.decide(Kind.PLAN, h(18), h(17, 30), fixed, false))
    }

    @Test fun anotherReminderJustBeforePushesTheNext() {
        assertEquals(Turn.Later(30), Pace.decide(Kind.SPORT_AGAIN, h(18), h(18), fixed, false))
        assertEquals(Turn.Later(20), Pace.decide(Kind.INITIATIVE, h(19), h(18, 50), fixed, false))
    }

    @Test fun anOptionalOneComesOnceADayAndNeverLate() {
        assertEquals(Turn.Drop, Pace.decide(Kind.RELANCE, h(18, 30), null, fixed, true))
        assertEquals(Turn.Drop, Pace.decide(Kind.INITIATIVE, h(21, 20), h(21, 20), fixed, false))
        assertEquals(Turn.Go, Pace.decide(Kind.PLAN, h(21, 20), h(21, 20), fixed, true)) // choisi par lui : jamais perdu
    }

    @Test fun neverOverAConversation() = assertEquals(Turn.Later(30), Pace.decide(Kind.AGENDA, h(9), null, fixed, false, talking = true))

    @Test fun aWholeEveningStaysSpaced() {
        var last = h(17, 30)
        for (k in listOf(Kind.PLAN to h(17, 30), Kind.SPORT_AGAIN to h(18), Kind.RELANCE to h(18, 30), Kind.INITIATIVE to h(19))) {
            val at = when (val t = Pace.decide(k.first, k.second, last, fixed, false)) { is Turn.Later -> k.second + t.minutes; Turn.Go -> k.second; Turn.Drop -> continue }
            for (b in fixed + last) assert(kotlin.math.abs(at - b) >= Pace.GAP) { "$k à $at" }
            last = at
        }
    }
}

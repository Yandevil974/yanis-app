package com.yanis.arc.accessibility

import org.junit.Assert.assertEquals
import org.junit.Test

class ArenaFieldTraceTest {
    @Test fun diagnosticOnlyExposesBooleanIndicators() {
        val trace = ArenaFieldTrace(click = true, inputFocus = true, scanLimit = true)
        assertEquals("C1 E0 F1 T0 M0 H0 L1 X- K0", trace.code())
    }
    @Test fun detailsExposeOnlyCappedCounts() {
        val trace = ArenaFieldTrace(editableCount = 1, actionCount = 10, filledCount = 1,
            promptCount = 0, sendCount = 0, unlabeledNearbyCount = 8, scanLimit = true, sendScanCompleted = true)
        assertEquals("E1 A2 N1 H0 P0 X- L1", trace.fieldDetails())
        assertEquals("S0 U2 L1", trace.sendDetails())
        assertEquals("S- U- L-", ArenaFieldTrace().sendDetails())
    }
}

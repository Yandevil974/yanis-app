package com.yanis.arc.analysis

import org.junit.Assert.*
import org.junit.Test

class PhoneAnalysisTest {
    @Test fun lowBatteryNotChargingWarns() {
        val f = PhoneAnalysis.judge(PhoneMeasures(10, false, 30.0, 50, 40))
        assertTrue(f.first { it.label == "Batterie" }.warn)
    }

    @Test fun lowBatteryWhileChargingIsFine() {
        assertFalse(PhoneAnalysis.judge(PhoneMeasures(10, true, 30.0, 50, 40)).first { it.label == "Batterie" }.warn)
    }

    @Test fun hotFullStorageAndLowRamWarn() {
        val f = PhoneAnalysis.judge(PhoneMeasures(80, false, 42.0, 10, 95))
        assertTrue(f.first { it.label.startsWith("Température") }.warn)
        assertTrue(f.first { it.label.startsWith("Mémoire") }.warn)
        assertTrue(f.first { it.label.startsWith("Stockage") }.warn)
    }

    @Test fun missingMeasuresAreSkippedAndLimitIsStated() {
        val f = PhoneAnalysis.judge(PhoneMeasures(null, null, null, 50, null))
        assertEquals(1, f.size)
        assertTrue(PhoneAnalysis.spoken(f).contains("Un seul relevé"))
    }
}

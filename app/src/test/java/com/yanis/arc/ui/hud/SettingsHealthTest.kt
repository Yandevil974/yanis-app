package com.yanis.arc.ui.hud

import org.junit.Assert.*
import org.junit.Test

class SettingsHealthTest {
    @Test fun blockingProblemsComeFirst() {
        assertEquals(2, SettingsHealth.of(false, false, true, null).first)
        assertTrue(SettingsHealth.of(false, true, true, null).second.contains("illisible"))
        assertTrue(SettingsHealth.of(false, false, false, "x").second.contains("micro"))
    }
    @Test fun recentTroubleThenAllGood() {
        assertEquals(1 to "Dernier souci à 09:00.", SettingsHealth.of(true, true, true, "Dernier souci à 09:00."))
        assertEquals(0, SettingsHealth.of(true, true, true, null).first)
    }
}

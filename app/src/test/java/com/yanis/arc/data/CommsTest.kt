package com.yanis.arc.data

import org.junit.Assert.*
import org.junit.Test

class CommsTest {
    @Test fun onlyRealMessagesCount() {
        assertTrue(Comms.isReal("com.whatsapp", "msg", false, false)); assertTrue(Comms.isReal("com.google.android.gm", "", false, false))
        assertTrue(Comms.isReal("com.samsung.android.dialer", "missed_call", false, false)); assertTrue(Comms.isReal("com.samsung.android.dialer", "call", true, false))
        assertFalse(Comms.isReal("com.android.systemui", "sys", true, false)); assertFalse(Comms.isReal("com.whatsapp", "msg", false, true))
        assertFalse(Comms.isReal("com.yanis.arc", "reminder", false, false)); assertFalse(Comms.isReal("com.spotify.music", "transport", true, false))
    }

    @Test fun lastCityOnlyWhenStillNearby() {
        assertEquals("LE TAMPON", knownCity("Le Tampon", -21.278, 55.515, -21.30, 55.50))
        assertEquals("TA POSITION", knownCity("Le Tampon", -21.278, 55.515, -20.88, 55.45)); assertEquals("TA POSITION", knownCity("", 0.0, 0.0, 0.0, 0.0))
    }
}

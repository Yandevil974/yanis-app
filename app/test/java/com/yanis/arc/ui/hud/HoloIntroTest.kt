package com.yanis.arc.ui.hud

import org.junit.Assert.assertEquals
import org.junit.Test

class HoloIntroTest {
    @Test fun reacteursPuisPhotoCoucheePuisHologramme() {
        assertEquals(0f, HoloIntroTime.tilt(2f), 0f)
        assertEquals(0f, HoloIntroTime.rise(3.5f), 0f)
        assertEquals(1f, HoloIntroTime.tilt(3.6f), .001f)
        assertEquals(1f, HoloIntroTime.rise(6f), 0f)
    }
}

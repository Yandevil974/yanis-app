package com.yanis.arc.ui.hud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class HoloIntroTest {
    @Test fun reacteursPuisPhotoCoucheePuisHologramme() {
        assertEquals(0f, HoloIntroTime.tilt(2f), 0f)
        assertEquals(0f, HoloIntroTime.rise(3.5f), 0f)
        assertEquals(1f, HoloIntroTime.tilt(3.6f), .001f)
        assertEquals(1f, HoloIntroTime.rise(6f), 0f)
    }

    @Test fun fermetureHologrammePuisPhotoPuisAccueil() {
        assertEquals(0f, HoloIntroTime.holoLeft(1f), .001f)
        assertEquals(1f, HoloIntroTime.photoLeft(1f), .001f)
        assertEquals(0f, HoloIntroTime.photoLeft(2.2f), .001f)
        assertEquals(1f, HoloIntroTime.screenLeft(2.2f), .001f)
        assertEquals(0f, HoloIntroTime.screenLeft(HoloIntroTime.CLOSE_LENGTH), .001f)
    }

    @Test fun uneCoupureDUnInstantNeRejouePasLOuverture() {
        val c = HoloClock()
        c.update(true, 1_000_000_000L)
        c.update(false, 5_000_000_000L)
        c.update(true, 5_100_000_000L)
        assertEquals(1_000_000_000L, c.start)
        assertEquals(0L, c.end)
        c.update(false, 6_000_000_000L)
        c.update(true, 9_000_000_000L)
        assertNotEquals(1_000_000_000L, c.start)
    }
}

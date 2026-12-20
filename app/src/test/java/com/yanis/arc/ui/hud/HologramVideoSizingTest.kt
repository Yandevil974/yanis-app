package com.yanis.arc.ui.hud

import org.junit.Assert.assertEquals
import org.junit.Test

class HologramVideoSizingTest {
    @Test fun fitInWideViewKeepsVideoProportions() {
        val (x, y) = HologramVideoSizing.fit(640, 640, 360, 640)
        assertEquals(0.5625f, x, 0.0001f)
        assertEquals(1f, y, 0.0001f)
    }
    @Test fun fitInTallViewKeepsVideoProportions() {
        val (x, y) = HologramVideoSizing.fit(360, 1280, 360, 640)
        assertEquals(1f, x, 0.0001f)
        assertEquals(0.5f, y, 0.0001f)
    }
    @Test fun invalidDimensionsAreSafe() {
        assertEquals(1f to 1f, HologramVideoSizing.fit(0, 640, 360, 640))
    }
}

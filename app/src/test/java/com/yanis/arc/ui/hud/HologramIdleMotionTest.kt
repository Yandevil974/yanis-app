package com.yanis.arc.ui.hud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HologramIdleMotionTest {
    @Test fun idleMotionHasBoundedVisibleExtremes() {
        val low = HologramIdleMotion.pose(0f, -1f)
        val high = HologramIdleMotion.pose(1f, 1f)
        assertEquals(1f, low.scaleX, 0.0001f)
        assertEquals(1.018f, high.scaleX, 0.0001f)
        assertEquals(1.022f, high.scaleY, 0.0001f)
        assertEquals(-6f, low.riseDp, 0.0001f)
        assertEquals(6f, high.riseDp, 0.0001f)
        assertTrue(low.coreAlpha < high.coreAlpha)
        assertEquals(0.42f, high.coreAlpha, 0.0001f)
    }

    @Test fun heartLocationAccountsForLetterboxing() {
        val point = HologramIdleMotion.corePosition(620f, 1000f, 500f, 1000f)
        assertEquals(282.5f, point.x, 0.001f)
        assertEquals(284f, point.y, 0.001f)
        val wide = HologramIdleMotion.corePosition(500f, 1200f, 500f, 1000f)
        assertEquals(222.5f, wide.x, 0.001f)
        assertEquals(384f, wide.y, 0.001f)
    }

    @Test fun inputsAreClampedToSafeRange() {
        assertEquals(HologramIdleMotion.pose(0f, -1f), HologramIdleMotion.pose(-3f, -9f))
        assertEquals(HologramIdleMotion.pose(1f, 1f), HologramIdleMotion.pose(8f, 12f))
    }
}

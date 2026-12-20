package com.yanis.arc.ar

import org.junit.Assert.*
import org.junit.Test

class ArMathNewTest {
    private val pi = Math.PI.toFloat()

    @Test fun angleDiffTakesTheShortWay() {
        assertEquals(0.2f, ArMath.angleDiff(0.1f, -0.1f), 1e-4f)
        assertEquals(-0.2f, ArMath.angleDiff(pi - 0.1f, -pi + 0.1f), 1e-4f)
    }

    @Test fun easeMovesTowardTargetWithoutOvershoot() {
        val a = ArMath.easeAngle(0f, 1f, 0.1f, 0.7f)
        assertTrue(a > 0f && a < 1f)
        assertEquals(0f, ArMath.easeAngle(0f, 1f, 0f, 0.7f), 1e-6f)
        var x = 0f
        repeat(200) { x = ArMath.easeAngle(x, 1f, 0.05f, 0.7f) }
        assertEquals(1f, x, 0.01f)
    }

    @Test fun easeGoesAcrossTheSeam() {
        val a = ArMath.easeAngle(pi - 0.1f, -pi + 0.1f, 0.2f, 0.5f)
        assertTrue(a > pi - 0.1f)
    }

    @Test fun turnScaleIsFullWhenFacingAndNeverBelowThirtyPercent() {
        assertEquals(1f, ArMath.turnScale(0f), 1e-6f)
        assertEquals(0.3f, ArMath.turnScale(pi), 1e-6f)
        assertEquals(0.3f, ArMath.turnScale(pi / 2f), 1e-6f)
        assertTrue(ArMath.turnScale(0.5f) in 0.3f..1f)
    }

    @Test fun bearingPointsFromAnchorToCamera() {
        assertEquals(0f, ArMath.bearing(0f, 2f, 0f, 0f), 1e-5f)
        assertEquals(pi / 2f, ArMath.bearing(2f, 0f, 0f, 0f), 1e-5f)
    }

    @Test fun flexIsHalfFoldedOnly() {
        assertFalse(ArMath.isFlex(10f)); assertTrue(ArMath.isFlex(90f)); assertTrue(ArMath.isFlex(130f)); assertFalse(ArMath.isFlex(180f))
    }

    @Test fun horizontalRightIsNormalizedWithFallback() {
        val r = ArMath.horizontalRight(3f, 4f)
        assertEquals(0.6f, r.first, 1e-5f); assertEquals(0.8f, r.second, 1e-5f)
        assertEquals(1f, ArMath.horizontalRight(0f, 0f).first, 1e-6f)
    }

    @Test fun panelsSitLeftRightAndAboveTheFigure() {
        val l = ArMath.panelWorld(1f, 0f, 2f, 1f, 0f, 0)
        val r = ArMath.panelWorld(1f, 0f, 2f, 1f, 0f, 1)
        val t = ArMath.panelWorld(1f, 0f, 2f, 1f, 0f, 2)
        assertTrue(l.x < 1f && r.x > 1f)
        assertEquals(1f, t.x, 1e-6f)
        assertTrue(t.y > l.y)
        assertEquals(2f, l.z, 1e-6f)
    }

    @Test fun segmentPointsAreSpacedAndInsideTheMargins() {
        val pts = ArMath.segmentPoints(ArMath.P3(0f, 0f, 0f), ArMath.P3(1f, 0f, 0f), 0.25f, 0.1f)
        assertEquals(4, pts.size)
        assertEquals(0.1f, pts.first().x, 1e-5f)
        assertEquals(0.85f, pts.last().x, 1e-5f)
        assertTrue(ArMath.segmentPoints(ArMath.P3(0f, 0f, 0f), ArMath.P3(0.1f, 0f, 0f), 0.25f, 0.2f).isEmpty())
        assertTrue(ArMath.segmentPoints(ArMath.P3(0f, 0f, 0f), ArMath.P3(0f, 0f, 0f), 0.25f, 0.1f).isEmpty())
    }

    @Test fun occlusionNeedsAClearlyCloserRealObject() {
        assertTrue(ArMath.isOccluded(800, 2f))
        assertFalse(ArMath.isOccluded(1900, 2f))
        assertFalse(ArMath.isOccluded(3000, 2f))
        assertFalse(ArMath.isOccluded(0, 2f))
    }

    @Test fun lightScalesGlowAndShadow() {
        assertTrue(ArMath.glowAlpha(0f) < ArMath.glowAlpha(1f))
        assertTrue(ArMath.shadowAlpha(0f) < ArMath.shadowAlpha(1f))
        assertEquals(1f, ArMath.glowAlpha(5f), 1e-6f)
        assertEquals(0.15f, ArMath.shadowAlpha(-1f), 1e-6f)
    }

    @Test fun guideLabelIsHumanNumbered() {
        assertEquals("Étape 2 sur 4", ArMath.guideLabel(1, 4))
    }
}

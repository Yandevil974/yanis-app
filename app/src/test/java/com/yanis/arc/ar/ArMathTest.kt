package com.yanis.arc.ar

import org.junit.Assert.*
import org.junit.Test

class ArMathTest {
    private val identity = floatArrayOf(1f,0f,0f,0f, 0f,1f,0f,0f, 0f,0f,1f,0f, 0f,0f,0f,1f)

    /** Projection simple : x' = x, y' = y, w = -z (caméra regardant vers -z). */
    private val proj = floatArrayOf(1f,0f,0f,0f, 0f,1f,0f,0f, 0f,0f,1f,-1f, 0f,0f,0f,0f)

    @Test fun centerPointLandsInTheMiddle() {
        val s = ArMath.project(proj, identity, 0f, 0f, -2f, 1000, 2000)!!
        assertEquals(500f, s.x, 0.01f); assertEquals(1000f, s.y, 0.01f)
    }

    @Test fun pointBehindTheCameraIsHidden() {
        assertNull(ArMath.project(proj, identity, 0f, 0f, 2f, 1000, 2000))
    }

    @Test fun higherPointIsHigherOnScreen() {
        val low = ArMath.project(proj, identity, 0f, 0f, -2f, 1000, 2000)!!
        val high = ArMath.project(proj, identity, 0f, 0.5f, -2f, 1000, 2000)!!
        assertTrue(high.y < low.y)
    }

    @Test fun figureGetsSmallerWhenFarther() {
        val near = ArMath.figure(proj, identity, 0f, -0.2f, -1f, 0.5f, 1000, 2000)!!
        val far = ArMath.figure(proj, identity, 0f, -0.2f, -3f, 0.5f, 1000, 2000)!!
        assertTrue(near.heightPx > far.heightPx)
    }

    @Test fun absurdSizesAreRejected() {
        assertNull(ArMath.figure(proj, identity, 0f, 0f, -0.0005f, 0.5f, 1000, 2000))
    }

    @Test fun distanceIsEuclidean() {
        assertEquals(5f, ArMath.distance(0f, 0f, 0f, 3f, 4f, 0f), 1e-5f)
    }
}

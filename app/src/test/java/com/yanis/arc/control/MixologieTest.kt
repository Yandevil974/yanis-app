package com.yanis.arc.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MixologieTest {
    private val all = Mixologie.parse("mojito|Mojito\nvirgin-mojito-nojito|Virgin Mojito (Nojito)\ncoconut-mojito|Coconut Mojito\nmargarita|Margarita\nafter-eight|After Eight\nalexander-gin|Alexander (gin)")

    @Test fun exactNameWinsOverSimilarOnes() {
        assertEquals("mojito", (Mixologie.find(all, "le mojito") as Mixologie.Match.One).c.id)
    }

    @Test fun accentsAndCaseAreIgnored() {
        assertEquals("after-eight", (Mixologie.find(all, "After  Eight") as Mixologie.Match.One).c.id)
    }

    @Test fun partialNameWithSeveralHitsAsksWhich() {
        val m = Mixologie.find(all, "alexander")
        assertEquals("alexander-gin", (m as Mixologie.Match.One).c.id)
        assertTrue(Mixologie.find(all, "mojitos") is Mixologie.Match.None)
    }

    @Test fun unknownNameIsNone() {
        assertTrue(Mixologie.find(all, "zzz") is Mixologie.Match.None)
    }
}

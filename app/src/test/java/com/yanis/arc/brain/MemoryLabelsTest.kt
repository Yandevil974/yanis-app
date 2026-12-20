package com.yanis.arc.brain

import org.junit.Assert.*
import org.junit.Test

class MemoryLabelsTest {
    @Test fun noDuplicateWhenTextRepeatsTheLabel() {
        assertEquals("", MemoryLabels.label("Emilie est", "Emilie est ma compagne."))
        assertEquals("Emilie est ma compagne.", MemoryLabels.text("Emilie est", "Emilie est ma compagne."))
    }

    @Test fun labelIsUppercasedOtherwise() {
        assertEquals("SPORT", MemoryLabels.label("sport", "Handisport le mardi."))
        assertEquals("Handisport le mardi.", MemoryLabels.text("sport", "Handisport le mardi."))
    }

    @Test fun blankValueFallsBackToKey() {
        assertEquals("note", MemoryLabels.text("note", ""))
    }
}

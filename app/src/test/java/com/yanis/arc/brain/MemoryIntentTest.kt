package com.yanis.arc.brain

import org.junit.Assert.*
import org.junit.Test

class MemoryIntentTest {
    @Test fun recognizesExplicitLocalRecall() {
        for (text in listOf("Yanis, qu'as-tu retenu de moi ?", "Quelles sont mes préférences ?", "lis mes préférences")) {
            assertTrue(text, MemoryIntent.isRecallRequest(text))
        }
    }

    @Test fun doesNotInterceptOtherRequests() {
        for (text in listOf("retiens que j'aime le jazz", "efface mes préférences", "que sais-tu de la NBA ?", "ouvre mes préférences")) {
            assertFalse(text, MemoryIntent.isRecallRequest(text))
        }
    }
}

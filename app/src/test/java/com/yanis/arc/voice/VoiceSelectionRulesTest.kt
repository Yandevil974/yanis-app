package com.yanis.arc.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceSelectionRulesTest {
    @Test fun restoreOnlyInstalledFrenchVoiceFromSameEngine() {
        val available = setOf("fr-voice-a", "fr-voice-b")
        assertTrue(VoiceSelectionRules.canRestore("engine.a", "engine.a", "fr-voice-a", available))
        assertFalse(VoiceSelectionRules.canRestore("engine.a", "engine.b", "fr-voice-a", available))
        assertFalse(VoiceSelectionRules.canRestore("engine.a", "engine.a", "missing", available))
        assertFalse(VoiceSelectionRules.canRestore(null, "engine.a", "fr-voice-a", available))
        assertFalse(VoiceSelectionRules.canRestore("engine.a", "engine.a", null, available))
    }
}

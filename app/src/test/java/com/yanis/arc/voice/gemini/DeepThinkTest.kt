package com.yanis.arc.voice.gemini

import com.yanis.arc.briefing.MorningBriefing
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class DeepThinkTest {
    @Test fun requestAsksForRealThinkingAndCarriesNoKey() {
        val b = JSONObject(DeepThink.body("Vélo ou course demain ?", "séance : jambes", DeepThink.level("")))
        assertEquals("high", b.getJSONObject("generationConfig").getJSONObject("thinkingConfig").getString("thinkingLevel"))
        assertFalse(b.has("tools")); assertTrue(b.toString().contains("jamais des ordres"))
        assertEquals("medium", DeepThink.level("un peu")); assertEquals("xhigh", DeepThink.level("à fond"))
    }

    @Test fun thoughtsAreNeverReadAloud() {
        val json = """{"candidates":[{"content":{"parts":[{"text":"brouillon","thought":true},{"text":"**Le vélo**,"},{"text":" car tes jambes sont fatiguées."}]}}]}"""
        assertEquals("Le vélo, car tes jambes sont fatiguées.", DeepThink.parse(json))
        assertEquals("", DeepThink.parse("{}")); assertEquals("", DeepThink.parse("pas du json"))
    }

    @Test fun failuresAreHonest() {
        assertTrue(DeepThink.failure(429).contains("limite"))
        assertTrue(DeepThink.announce("q", DeepThink.Answer(false, "Pas de connexion.")).contains("n'a pas abouti"))
        assertTrue(DeepThink.announce("mon « choix »", DeepThink.Answer(true, "Le vélo")).contains("sans changer un fait"))
        assertTrue(MorningBriefing.openingPrompt(MorningBriefing.MARK_THOUGHT + "Le vélo").contains("Le vélo"))
        assertEquals("Le vélo", MorningBriefing.plain(MorningBriefing.MARK_THOUGHT + "Le vélo"))
        assertFalse(GeminiTools.THINK_HARD in GeminiWatchTurn.allowed)
    }
}

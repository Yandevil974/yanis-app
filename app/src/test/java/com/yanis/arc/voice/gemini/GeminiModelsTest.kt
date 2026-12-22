package com.yanis.arc.voice.gemini

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GeminiModelsTest {
    private fun setup(model: String) = JSONObject(GeminiLiveProtocol.setup(model, "Charon", tools = GeminiTools.declarations(), instruction = "x")).getJSONObject("setup")

    @Test fun newModelWaitsForToolsAndDropsTheOldThinkingField() {
        val s = setup(GeminiModels.NEW)
        assertEquals("models/gemini-4-live", s.getString("model"))
        assertFalse(s.getJSONObject("generationConfig").has("thinkingConfig"))
        val f = s.getJSONArray("tools").getJSONObject(0).getJSONArray("functionDeclarations")
        for (i in 0 until f.length()) assertEquals("BLOCKING", f.getJSONObject(i).getString("behavior"))
    }

    @Test fun yanisKnowsWhichBrainItUses() {
        val text = GeminiTools.instruction(java.time.ZonedDateTime.now(), engine = GeminiModels.label(GeminiModels.NEW))
        assertTrue(text.contains("Gemini 4 Live") && text.contains("Ton nom est YANIS"))
        assertTrue(GeminiModels.label(GeminiModels.CURRENT).contains("2.5"))
        for (s in listOf("Quel Gemini tu utilises ?", "tu utilises quel Gemini", "Yanis, est-ce que tu utilises Gemini ?", "quel modèle utilises-tu", "tu utilises Gemini"))
            assertEquals(s, "voice_engine", com.yanis.arc.brain.QuickIntents.match(s)?.single()?.tool)
        assertNull(com.yanis.arc.brain.QuickIntents.match("quel modèle de voiture est le mieux"))
    }

    @Test fun newModelBecomesTheDefault() {
        assertEquals(GeminiModels.NEW, GeminiModels.afterUpdate(""))
        assertEquals(GeminiModels.NEW, GeminiModels.afterUpdate(GeminiModels.CURRENT))
        assertEquals("gemini-4-live", GeminiModels.afterUpdate("gemini-4-live"))
    }

    @Test fun currentModelIsUnchanged() {
        val s = setup(GeminiModels.CURRENT)
        assertEquals(0, s.getJSONObject("generationConfig").getJSONObject("thinkingConfig").getInt("thinkingBudget"))
        assertFalse(s.getJSONArray("tools").getJSONObject(0).getJSONArray("functionDeclarations").getJSONObject(0).has("behavior"))
        assertFalse(GeminiModels.isFour(GeminiModels.CURRENT))
    }

    @Test fun goingBackIsUnderstoodByThePhone() {
        for (s in listOf("reviens à l'ancien Gemini", "Yanis, repasse sur l'ancien Gemini", "retourne à l'ancienne version")) assertTrue(s, HangUp.wantsOldModel(s))
        assertFalse(HangUp.wantsOldModel("reviens à l'ancien restaurant")); assertFalse(HangUp.wantsOldModel("passe au nouveau Gemini"))
        assertEquals("what_happened", com.yanis.arc.brain.QuickIntents.match("Qu'est-ce qui s'est passé ?")!!.single().tool)
        assertEquals("watch_access", com.yanis.arc.brain.QuickIntents.match("autorise la montre")!!.single().tool)
        for (n in listOf(GeminiTools.WATCH_ACCESS, GeminiTools.VOICE_MODEL)) assertFalse(n in GeminiWatchTurn.allowed)
    }
}

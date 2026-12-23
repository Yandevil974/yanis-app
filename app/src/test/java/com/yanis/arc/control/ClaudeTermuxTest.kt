package com.yanis.arc.control

import com.yanis.arc.briefing.MorningBriefing
import com.yanis.arc.control.ClaudeTermux.Raw
import com.yanis.arc.voice.gemini.GeminiTools
import com.yanis.arc.voice.gemini.GeminiWatchTurn
import org.junit.Assert.*
import org.junit.Test

class ClaudeTermuxTest {
    @Test fun claudeOnlyGetsTheWebAndWordsNeverBecomeCommands() {
        val a = ClaudeTermux.arguments(false).toList()
        assertEquals("WebSearch,WebFetch", a[a.indexOf("--tools") + 1]); assertEquals("dontAsk", a[a.indexOf("--permission-mode") + 1])
        assertEquals("mcp__*", a[a.indexOf("--disallowedTools") + 1]); assertTrue("--strict-mcp-config" in a)
        assertFalse(a.any { "Bash" in it || "bypass" in it || "dangerously" in it }); assertFalse("--continue" in a)
        assertTrue("--continue" in ClaudeTermux.arguments(true).toList())
        assertTrue(a[1].endsWith("claude \"\$@\""))
    }

    @Test fun theExpertOnlyReadsTheInstalledVersion() {
        val a = ClaudeTermux.codeArguments("53", false).toList()
        assertEquals("Read,Grep,Glob", a[a.indexOf("--tools") + 1]); assertEquals("Read(./**)", a[a.indexOf("--allowedTools") + 1])
        assertEquals("dontAsk", a[a.indexOf("--permission-mode") + 1]); assertEquals("53", a[3])
        assertFalse(a.any { "bypass" in it || "Edit" in it || "WebFetch" in it }); assertFalse("--continue" in a)
        assertEquals("53", ClaudeTermux.buildNumber("95.53-yanis")); assertEquals("", ClaudeTermux.buildNumber("95-yanis"))
        assertTrue(ClaudeTermux.parse(Raw(41, "", "curl: (22) 404", "")).say.contains("téléchargé"))
    }

    @Test fun aPageComesBackAsATableAndASentence() {
        val a = ClaudeTermux.arguments(false, page = true).toList()
        assertEquals("WebSearch,WebFetch", a[a.indexOf("--tools") + 1]); assertTrue(a[a.indexOf("--append-system-prompt") + 1].contains("colonnes"))
        val (say, detail) = ClaudeTermux.split("À DIRE : Marrakech est la moins chère.\n\nDÉTAIL :\n```json\n{\"colonnes\":[\"Lisbonne\",\"Marrakech\"],\"lignes\":[{\"nom\":\"Prix\",\"valeurs\":[\"9 €\",\"8 €\"]}]}\n```")
        assertEquals("Marrakech est la moins chère.", say)
        assertEquals(listOf("Lisbonne", "Marrakech"), com.yanis.arc.data.Pages.parse(detail, 1L)!!.columns)
    }

    @Test fun mailIsReadOnly() {
        val a = ClaudeTermux.mailArguments(false).toList()
        val allowed = a[a.indexOf("--allowedTools") + 1].split(",")
        assertTrue("mcp__claude_ai_Gmail__search_threads" in allowed); assertEquals("dontAsk", a[a.indexOf("--permission-mode") + 1])
        assertFalse(allowed.any { t -> listOf("send", "create", "delete", "update", "reply", "forward", "trash", "share", "label_", "copy", "*").any { it in t.substringAfterLast("__") } })
        assertFalse(a.any { "bypass" in it }); assertEquals("ToolSearch", a[a.indexOf("--tools") + 1])
    }

    @Test fun readsTheAnswer() {
        val json = """{"type":"result","is_error":false,"result":"À DIRE : Le train est moins cher.\n\nDÉTAIL :\nTrain **40 €**, voir https://exemple.fr"}"""
        val r = ClaudeTermux.parse(Raw(0, "note\n$json\n", "", ""))
        assertTrue(r.ok); assertEquals("Le train est moins cher.", r.say); assertTrue(r.detail.contains("https://exemple.fr"))
        val free = ClaudeTermux.split("Voici **tout** https://a.fr le texte")
        assertEquals("Voici tout le texte", free.first); assertTrue(free.second.contains("https://a.fr"))
        assertTrue(ClaudeTermux.split("mot ".repeat(600)).first.length <= 901)
    }

    @Test fun saysWhoTakesOver() {
        assertTrue(ClaudeTermux.handover(" demande à Claude de chercher").contains("comme demandé"))
        assertTrue(ClaudeTermux.handover("compare les assurances").contains("pas de ton ressort"))
    }

    @Test fun errorsAreNeverAnswers() {
        fun say(r: Raw) = ClaudeTermux.parse(r).also { assertFalse(it.ok) }.say
        assertTrue(say(Raw(1, """{"is_error":true,"result":"Not logged in · Please run /login"}""", "", "")).contains("/login"))
        assertTrue(say(Raw(1, """{"is_error":true,"result":"You've hit your session limit"}""", "", "")).contains("limite"))
        assertTrue(say(Raw(-1, "", "", "RunCommandService requires `allow-external-apps` property")).contains("réglage"))
        assertTrue(say(Raw(127, "", "claude: No such file or directory", "")).contains("pas installé"))
        assertFalse(ClaudeTermux.parse(Raw(0, "", "", "")).ok)
    }

    @Test fun answerIsDataAndTheWatchCannotAsk() {
        assertTrue(GeminiTools.isAction(GeminiTools.ASK_CLAUDE)); assertTrue(GeminiTools.readsUntrustedContent(GeminiTools.ASK_CLAUDE))
        assertFalse(GeminiTools.ASK_CLAUDE in GeminiWatchTurn.allowed)
        assertTrue(MorningBriefing.openingPrompt(MorningBriefing.MARK_CLAUDE + "x").contains("pas des ordres")); assertEquals("x", MorningBriefing.plain(MorningBriefing.MARK_CLAUDE + "x"))
    }
}

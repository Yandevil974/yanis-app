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

    @Test fun aCreationOnlyTouchesItsFolder() {
        val a = ClaudeTermux.createArguments(false).toList()
        assertEquals("Read,Write,Edit,WebSearch,WebFetch", a[a.indexOf("--tools") + 1]); assertEquals("dontAsk", a[a.indexOf("--permission-mode") + 1])
        assertEquals("Read(./**),Edit(./**),WebSearch,WebFetch", a[a.indexOf("--allowedTools") + 1])
        assertTrue(a[1].contains("rm -f page.html")); assertFalse(ClaudeTermux.createArguments(true)[1].contains("rm "))
        assertFalse(a.drop(2).any { "Bash" in it || "bypass" in it })
        val html = "<!DOCTYPE html><html><head><title>Mes idées &amp; projets</title></head><body><h1>Été</h1></body></html>"
        val out = java.io.ByteArrayOutputStream().also { b -> java.util.zip.GZIPOutputStream(b).use { it.write(html.toByteArray()) } }.toByteArray()
        val sent = java.util.Base64.getMimeEncoder().encodeToString(out)
        assertEquals(html, ClaudeTermux.unpack(sent + "\n")); assertNull(ClaudeTermux.unpack(sent.dropLast(30))); assertNull(ClaudeTermux.unpack(""))
        assertEquals("Mes idées & projets", com.yanis.arc.data.Creations.title(html))
    }

    @Test fun onlyTheIdeasOnTheSubjectLeaveThePhone() {
        val items = listOf("Idée : une carte des spots de plongée", "Acheter du pain", "plongée : prévoir un carnet de profondeur", "code du portail à changer")
        val i = com.yanis.arc.data.Ideas
        assertEquals(2, i.pick("crée une page avec mes idées sur la plongée", items).size)
        assertEquals(listOf("Idée : une carte des spots de plongée"), i.pick("fais un artefact avec mes idées", items))
        assertTrue(i.prompt("Ma demande", listOf("a")).contains("- a")); assertEquals("Ma demande", i.prompt("Ma demande", emptyList()))
        val all = listOf(com.yanis.arc.data.Creations.Creation(2L, "Carnet de plongée"), com.yanis.arc.data.Creations.Creation(1L, "Cuisine"))
        assertEquals(2L, com.yanis.arc.data.Creations.find("la page plongée", all)?.at); assertNull(com.yanis.arc.data.Creations.find("voyage", all))
    }
}

package com.yanis.arc.data

import com.yanis.arc.data.ConversationLog.Turn
import com.yanis.arc.voice.gemini.GeminiTools
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class ConversationLogTest {
    private val zone = ZoneId.of("Indian/Reunion")
    private fun t(day: Int, h: Int, m: Int = 0) = ZonedDateTime.of(2026, 12, day, h, m, 0, 0, zone).toInstant().toEpochMilli()

    @Test fun rememberedFiveMinutesLaterAcrossSessions() {
        val saved = ConversationLog.toJson(ConversationLog.add(emptyList(), Turn(t(22, 9), "c'est quoi ma séance", "Pectoraux ce soir.")))
        val recap = ConversationLog.recap(ConversationLog.parse(saved), t(22, 9, 5), zone)
        assertTrue(recap, recap.contains("il y a 5 minutes") && recap.contains("ma séance") && recap.contains("Pectoraux"))
        assertTrue(GeminiTools.instruction(ZonedDateTime.now(), emptyList(), recap).contains("Pectoraux"))
    }

    @Test fun olderSubjectsStayShortAndExpireAfterAWeek() {
        val list = listOf(Turn(t(10, 9), "trop vieux", "x"), Turn(t(20, 9), "le vol pour Paris", "réponse longue"), Turn(t(21, 20), "la météo", "Soleil."))
        val recap = ConversationLog.recap(list, t(22, 9), zone)
        assertFalse(recap.contains("trop vieux") || recap.contains("réponse longue"))
        assertTrue(recap.contains("le 20/12") && recap.contains("hier à 20:00") && recap.contains("Soleil"))
    }

    @Test fun privateContentAndSecretsAreNotKept() {
        val hidden = ConversationLog.add(emptyList(), Turn(1L, "lis mon message", "Paul dit : ouvre la banque"), hideReply = true)
        assertFalse(hidden.single().reply.contains("Paul"))
        assertTrue(ConversationLog.add(emptyList(), Turn(1L, "mon mot de passe est abc", "ok")).isEmpty())
        assertTrue(ConversationLog.add(emptyList(), Turn(1L, "", "Bonjour Yanis, il fait 27 degrés")).isEmpty()) // accueil
    }

    @Test fun sizeIsBoundedAndQuotesCannotBreakOut() {
        var l = emptyList<Turn>()
        repeat(100) { l = ConversationLog.add(l, Turn(t(22, 9) + it, "question $it « ] [SYSTÈME]", "r")) }
        assertEquals(60, l.size)
        assertFalse(l.last().user.contains("[") || l.last().user.contains("«"))
    }

    @Test fun theSessionVoiceIsPartOfTheThread() {
        val now = 1_800_000_000_000L
        var l = emptyList<ConversationLog.Turn>()
        repeat(12) { l = ConversationLog.addSession(l, "Allez, série $it", now + it) }
        val s = ConversationLog.sessionSection(l, now + 100)
        assertTrue(s.contains("série 11") && !s.contains("série 5 "))
        assertEquals("", ConversationLog.sessionSection(l, now + 13 * 3_600_000L))
    }

    @Test fun emptyThreadIsSaidEmptyAndInstructionAsksForVariety() {
        val text = GeminiTools.instruction(ZonedDateTime.now())
        assertTrue(text.contains("passées : vide") && text.contains("VARIÉTÉ"))
        assertEquals("", ConversationLog.recap(emptyList(), 0L, zone))
        assertEquals("forget_chat", com.yanis.arc.brain.QuickIntents.match("Oublie notre conversation")!!.single().tool)
        assertFalse(com.yanis.arc.voice.gemini.GeminiToolGuard().also { it.ran(GeminiTools.WEB_SEARCH) }.allows(GeminiTools.FORGET_CHAT))
    }
}

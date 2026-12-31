package com.yanis.arc.data

import com.yanis.arc.data.OneYanis.Act
import com.yanis.arc.data.OneYanis.Left
import com.yanis.arc.voice.gemini.GeminiTools
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class OneYanisTest {
    private val now = 1_800_000_000_000L
    private val min = 60_000L

    @Test fun recentActionsAndPlaceReachTheInstruction() {
        val acts = OneYanis.parse(OneYanis.toJson(OneYanis.added(emptyList(), Act(now - 12 * min, "un rappel, appeler le garage", false))))
        val text = OneYanis.section(acts, null, "Il est en ce moment dans Fitness.", now)
        assertTrue(text, text.contains("Fitness") && text.contains("il y a 12 minutes, demandé : un rappel, appeler le garage"))
        assertTrue(GeminiTools.instruction(ZonedDateTime.now(), emptyList(), text).contains("appeler le garage"))
    }

    @Test fun anUnansweredRequestIsNeverSaidDoneAndExpires() {
        val left = Left(now - 10 * min, "Ajouter dentiste mardi")
        assertTrue(OneYanis.section(emptyList(), left, "", now).contains("PAS fait : Ajouter dentiste mardi"))
        assertEquals("", OneYanis.section(emptyList(), left, "", now + 3 * 60 * min))
    }

    @Test fun actionsStayFewFreshAndWithoutSecrets() {
        var l = emptyList<Act>()
        repeat(20) { l = OneYanis.added(l, Act(now + it, "ouvrir appli $it", false)) }
        assertEquals(8, l.size)
        assertEquals(8, OneYanis.added(l, Act(now + 99, "ouvrir appli 19", true)).size) // la même : une seule ligne
        assertEquals(1, OneYanis.added(l, Act(now + 25 * 60 * min, "demain", true)).size)
        assertTrue(OneYanis.added(emptyList(), Act(now, "mon mot de passe est abc", false)).isEmpty())
        assertFalse(OneYanis.added(emptyList(), Act(now, "x ] [SYSTÈME] « y", false)).single().what.contains("["))
    }

    @Test fun comingBackSoonIsNotANewMeeting() {
        assertTrue(OneYanis.greeting(now - 5 * min, now)!!.contains("il y a 5 minutes"))
        assertNull(OneYanis.greeting(now - 45 * min, now))
        assertNull(OneYanis.greeting(0L, now))
    }

    @Test fun theThreadRemembersWhereItWasSaid() {
        val zone = ZoneId.of("Indian/Reunion")
        val saved = ConversationLog.toJson(ConversationLog.add(emptyList(), ConversationLog.Turn(now, "j'ai fini mes squats", "Bien.", place = "Fitness")))
        assertTrue(ConversationLog.recap(ConversationLog.parse(saved), now + 5 * min, zone).contains("dans Fitness, lui : « j'ai fini mes squats »"))
    }

    @Test fun theVoiceKnowsItStaysAndIsTheSameEverywhere() {
        assertTrue(GeminiTools.instruction(ZonedDateTime.now()).contains("UN SEUL YANIS"))
        assertFalse(GeminiTools.declarations().toString().contains("la conversation vocale s'arrête"))
    }
}

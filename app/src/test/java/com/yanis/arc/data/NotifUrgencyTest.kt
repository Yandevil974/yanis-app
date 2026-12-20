package com.yanis.arc.data

import org.junit.Assert.*
import org.junit.Test

class NotifUrgencyTest {
    private fun n(app: String, title: String, at: Long, cat: String = "", imp: Int = 0) =
        YanisNotif("k$at", "pkg", app, title, "", at, category = cat, importance = imp)

    @Test fun callAlarmAndMissedCallAreTop() {
        assertEquals(3, NotifUrgency.score("call", 0, "x", emptyList()))
        assertEquals(3, NotifUrgency.score("alarm", 0, "x", emptyList()))
        assertEquals(3, NotifUrgency.score("missed_call", 0, "x", emptyList()))
    }

    @Test fun priorityContactIsTopEvenForAMessage() {
        assertEquals(3, NotifUrgency.score("msg", 3, "Emilie : coucou", listOf("emilie")))
        assertEquals(1, NotifUrgency.score("msg", 3, "Paul : coucou", listOf("emilie")))
    }

    @Test fun reminderEventAndHighImportanceAreUrgentButMessagesAreNot() {
        assertTrue(NotifUrgency.isUrgent(NotifUrgency.score("reminder", 0, "", emptyList())))
        assertTrue(NotifUrgency.isUrgent(NotifUrgency.score("event", 0, "", emptyList())))
        assertTrue(NotifUrgency.isUrgent(NotifUrgency.score("", 4, "", emptyList())))
        assertFalse(NotifUrgency.isUrgent(NotifUrgency.score("msg", 3, "", emptyList())))
        assertEquals(0, NotifUrgency.score("promo", 2, "pub", emptyList()))
    }

    @Test fun blankPriorityNameNeverMatches() {
        assertEquals(1, NotifUrgency.score("msg", 3, "n'importe qui", listOf("", "  ")))
    }

    @Test fun urgentComesFirstThenTheRestIsSummarized() {
        val list = listOf(n("Pub", "Promo", 3000), n("Téléphone", "Appel manqué : Emilie", 1000, "missed_call"), n("Chat", "Salut", 2000, "msg"))
        val s = NotifUrgency.spoken(list, emptyList())
        assertTrue(s.startsWith("Urgent : "))
        assertTrue(s.contains("appel manqué"))
        assertTrue(s.contains("Et 2 autres notifications, rien d'urgent."))
        assertFalse(s.contains("promo"))
    }

    @Test fun saysNothingUrgentWhenNothingIs() {
        val s = NotifUrgency.spoken(listOf(n("Pub", "Promo", 3000), n("Chat", "Salut", 2000, "msg")), emptyList())
        assertTrue(s.startsWith("Rien d'urgent."))
        assertTrue(s.contains("2 notifications"))
    }

    @Test fun emptyListIsReportedPlainly() {
        assertEquals("Aucune notification en attente.", NotifUrgency.spoken(emptyList(), emptyList()))
    }

    @Test fun moreThanThreeUrgentAreCounted() {
        val list = (1..5).map { n("Tel", "Appel $it", it * 100L, "call") }
        val s = NotifUrgency.spoken(list, emptyList())
        assertTrue(s.contains("Et 2 autres urgentes."))
    }
}

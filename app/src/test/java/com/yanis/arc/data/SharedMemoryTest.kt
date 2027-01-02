package com.yanis.arc.data

import com.yanis.arc.ai.YanisPrompt
import com.yanis.arc.data.Portrait.Kind
import com.yanis.arc.data.SharedMemory.Part
import org.junit.Assert.*
import org.junit.Test

class SharedMemoryTest {
    @Test fun aLongPartNeverHidesTheNext() {
        val t = SharedMemory.join(listOf(Part("Fil", "mot ".repeat(900), 100), Part("Vide", " ", 50), Part("Actions", "un rappel, le garage", 100)))
        assertTrue(t, t.contains("Actions") && t.contains("le garage") && !t.contains("Vide") && t.length < 300)
    }

    @Test fun theLatestTraitsOfEveryKindAreKept() {
        var s = Portrait.State()
        for (i in 1..20) s = Portrait.add(s, Portrait.Trait(Kind.TASTE, "Aime le plat numero$i cuisine$i", "2027-01-02"))
        s = Portrait.add(s, Portrait.Trait(Kind.PEOPLE, "Son frère Paul habite Lyon", "2027-01-02"))
        val b = Portrait.brief(s)
        assertTrue(b, b.contains("numero20") && !b.contains("numero1 ") && b.contains("Paul"))
    }

    @Test fun whatWasSaidToTheWatchIsInTheThread() {
        val now = 1_800_000_000_000L
        val saved = ConversationLog.toJson(ConversationLog.add(emptyList(), ConversationLog.Turn(now, "rappelle-moi le pain", "C'est noté.", place = ConversationLog.WATCH)))
        assertTrue(ConversationLog.recap(ConversationLog.parse(saved), now + 300_000, java.time.ZoneId.of("Indian/Reunion")).contains("depuis sa montre, lui : « rappelle-moi le pain »"))
    }

    @Test fun theBackupSaysVous() {
        val p = YanisPrompt.system("samedi", "10:00", 80, false)
        assertTrue(p.contains("Tu vouvoies Yanis") && !p.contains("Tu tutoies") && !p.contains("Tu confirmes"))
    }
}

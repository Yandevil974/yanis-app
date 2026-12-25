package com.yanis.arc.voice.gemini

import com.yanis.arc.voice.gemini.VoiceRoute.Kind
import com.yanis.arc.voice.gemini.VoiceRoute.Port
import org.junit.Assert.*
import org.junit.Test

class VoiceRouteTest {
    private val phone = Port(1, 2, "SM-F946B")
    private val musicBuds = Port(10, 8, "Galaxy Buds2 Pro"); private val callBuds = Port(11, 7, "Galaxy Buds2 Pro")
    private val watch = Port(12, 7, "Gear S3 (1A2B)")

    @Test fun aHeadsetTakesSoundAndMicrophone() {
        assertEquals(VoiceRoute(Kind.CALL, callBuds), VoiceRoute.choose(listOf(phone, musicBuds, callBuds, watch), listOf(phone, watch, callBuds)))
        assertTrue(VoiceRoute(Kind.CALL, callBuds).wireless)
    }

    @Test fun aSpeakerWithoutMicrophonePlaysLikeMusic() {
        val box = Port(20, 8, "Enceinte")
        assertEquals(VoiceRoute(Kind.MEDIA, box), VoiceRoute.choose(listOf(phone, box, watch), listOf(phone, watch)))
        // Le lien d'appel n'a pas marché : le casque reste utilisé par le son des médias.
        assertEquals(VoiceRoute(Kind.MEDIA, musicBuds), VoiceRoute.choose(listOf(phone, musicBuds, callBuds), listOf(phone, callBuds), setOf(11)))
    }

    @Test fun aWatchNeverCatchesTheVoice() {
        assertEquals(Kind.SPEAKER, VoiceRoute.choose(listOf(phone, watch), listOf(phone, watch)).kind)
        assertTrue(VoiceRoute.isWatch("Galaxy Watch6 Classic")); assertFalse(VoiceRoute.isWatch("Gear IconX")); assertFalse(VoiceRoute.isWatch("JBL Flip 6"))
        assertEquals(Kind.SPEAKER, VoiceRoute.choose(listOf(phone), listOf(phone)).kind)
    }

    @Test fun aWiredHeadsetWinsAndNamesStayOutOfTheJournal() {
        val wired = Port(30, 3, "Casque")
        assertEquals(wired, VoiceRoute.choose(listOf(phone, musicBuds, callBuds, wired), listOf(phone, callBuds, wired)).port)
        assertFalse(VoiceRoute(Kind.CALL, callBuds).label.contains("Buds"))
    }

    @Test fun yanisDoesNotInterruptItselfOnASpeaker() {
        fun tone(v: Int) = ByteArray(1280) { i -> if (i % 2 == 0) (v and 0xff).toByte() else (v shr 8).toByte() }
        val gate = GeminiNoiseGate(); gate.echoPath = true
        repeat(60) { n -> assertTrue(gate.process(tone(if (n % 3 == 0) 4_000 else 3_000), true).all { c -> c.all { it == 0.toByte() } }) }
        val loud = (1..6).flatMap { gate.process(tone(9_000), true) }
        assertTrue(loud.any { c -> c.any { it != 0.toByte() } })
    }
}

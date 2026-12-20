package com.yanis.arc.voice.gemini

import org.junit.Assert.assertEquals
import org.junit.Test

class CommunicationSpeakerRouteTest {
    private var selected = 0
    private var restored = 0

    private fun route(external: Boolean = false, select: () -> Boolean = { true }) =
        CommunicationSpeakerRoute({ external }, { selected++; select() }, { restored++ })

    @Test fun selectsSpeakerAndRestoresOnce() {
        val route = route()
        assertEquals(CommunicationSpeakerRoute.Result.SPEAKER, route.enter())
        route.release()
        route.release()
        assertEquals(1, selected)
        assertEquals(1, restored)
    }

    @Test fun leavesExternalOutputUntouched() {
        val route = route(external = true)
        assertEquals(CommunicationSpeakerRoute.Result.EXTERNAL, route.enter())
        route.release()
        assertEquals(0, selected)
        assertEquals(0, restored)
    }

    @Test fun cleansUpWhenSelectionIsRefused() {
        assertEquals(CommunicationSpeakerRoute.Result.FAILED, route(select = { false }).enter())
        assertEquals(1, restored)
    }

    @Test fun cleansUpWhenSelectionThrows() {
        assertEquals(CommunicationSpeakerRoute.Result.FAILED, route(select = { error("refus") }).enter())
        assertEquals(1, restored)
    }
}

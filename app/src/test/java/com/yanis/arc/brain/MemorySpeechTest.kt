package com.yanis.arc.brain

import org.junit.Assert.assertEquals
import org.junit.Test

class MemorySpeechTest {
    @Test fun existingBasketPreferenceIsReadNaturally() {
        assertEquals("Je me souviens que vous aimez le basket.", MemorySpeech.format(mapOf("j'aime" to "j'aime le basket")))
    }

    @Test fun unknownPhrasingAndPerspectiveRemainVerbatim() {
        assertEquals("Vous m'avez demandé de retenir : j'aime ma famille.", MemorySpeech.format(mapOf("j'aime" to "j'aime ma famille")))
        assertEquals("Vous m'avez demandé de retenir : musique : Spotify.", MemorySpeech.format(mapOf("musique" to "Spotify")))
    }

    @Test fun severalMemoriesRetainContextWithoutRepeatingKeys() {
        assertEquals("Voici ce que vous m'avez demandé de retenir : j'aime le basket ; musique : Spotify.",
            MemorySpeech.format(linkedMapOf("j'aime" to "j'aime le basket", "musique" to "Spotify")))
        assertEquals("Je n'ai rien mémorisé pour l'instant.", MemorySpeech.format(emptyMap()))
    }
}

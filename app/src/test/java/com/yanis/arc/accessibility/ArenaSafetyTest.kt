package com.yanis.arc.accessibility

import org.junit.Assert.*
import org.junit.Test

class ArenaSafetyTest {
    @Test fun acceptsOnlyOfficialHttpsHosts() {
        for (address in listOf("arena.ai", "\u200earena.ai\u200e", "\u200fhttps://arena.ai/\u200f", "https://arena.ai/chat/123", "https://www.arena.ai/"))
            assertTrue(address, ArenaSafety.isArenaAddress(address))
        for (address in listOf("http://arena.ai", "are\u200ena.ai", "arena.ai.example.com", "https://arena.ai@evil.example", "https://evil.example/arena.ai", "https://arena.ai:8443", "arena.ai est super", ""))
            assertFalse(address, ArenaSafety.isArenaAddress(address))
    }
    @Test fun onlyKnownExactPlaceholderMayBeReplacedWithExplicitConsent() {
        assertTrue(ArenaSafety.replaceableArenaPlaceholder("Ask anything..."))
        assertTrue(ArenaSafety.replaceableArenaPlaceholder("Ask anything…"))
        assertTrue(ArenaSafety.replaceableArenaPlaceholder("ask anything..."))
        assertTrue(ArenaSafety.replaceableArenaPlaceholder(" Ask anything... "))
        assertTrue(ArenaSafety.replaceableArenaPlaceholder(" ASK ANYTHING…\n"))
        for (text in listOf("Ask anything... continue", "Ask  anything...", "Ask anything", "Mon brouillon", ""))
            assertFalse(text, ArenaSafety.replaceableArenaPlaceholder(text))
        assertFalse(ArenaSafety.replaceableArenaPlaceholder(null))
    }
    @Test fun existingDraftRequiresExactMatchAndCompleteUnambiguousScan() {
        assertTrue(ArenaSafety.mayReuseMatchingDraft(30, 1, "la météo", "la météo"))
        assertFalse(ArenaSafety.mayReuseMatchingDraft(501, 1, "la météo", "la météo"))
        assertFalse(ArenaSafety.mayReuseMatchingDraft(30, 2, "la météo", "la météo"))
        assertFalse(ArenaSafety.mayReuseMatchingDraft(30, 1, "la météo", "les Spurs"))
        assertFalse(ArenaSafety.mayReuseMatchingDraft(30, 1, "", ""))
        assertFalse(ArenaSafety.mayReuseMatchingDraft(30, 1, "la météo", "la météo "))
    }
    @Test fun automaticPlaceholderRequiresUniquenessAndFullScan() {
        assertTrue(ArenaSafety.maySelectUniquePlaceholder(500, 0, 1))
        assertFalse(ArenaSafety.maySelectUniquePlaceholder(501, 0, 1))
        assertFalse(ArenaSafety.maySelectUniquePlaceholder(20, 0, 2))
        assertFalse(ArenaSafety.maySelectUniquePlaceholder(20, 1, 1))
        assertFalse(ArenaSafety.maySelectUniquePlaceholder(20, 0, 0))
    }
    @Test fun replacingIdentifiedDraftRequiresUniquePromptAndEditableField() {
        assertTrue(ArenaSafety.mayReplaceIdentifiedDraft(500, 1, 1))
        assertFalse(ArenaSafety.mayReplaceIdentifiedDraft(501, 1, 1))
        assertFalse(ArenaSafety.mayReplaceIdentifiedDraft(30, 2, 1))
        assertFalse(ArenaSafety.mayReplaceIdentifiedDraft(30, 1, 0))
        assertFalse(ArenaSafety.mayReplaceIdentifiedDraft(30, 1, 2))
    }
    @Test fun fillMustBeReadBackExactlyBeforeSend() {
        assertTrue(ArenaSafety.isVerifiedFill(true, false, "les Spurs", "les Spurs"))
        assertFalse(ArenaSafety.isVerifiedFill(true, false, "ancien texte", "les Spurs"))
        assertFalse(ArenaSafety.isVerifiedFill(true, false, null, "les Spurs"))
        assertFalse(ArenaSafety.isVerifiedFill(false, false, "les Spurs", "les Spurs"))
        assertFalse(ArenaSafety.isVerifiedFill(true, true, "les Spurs", "les Spurs"))
        assertFalse(ArenaSafety.isVerifiedFill(true, false, "", ""))
    }
    @Test fun sendButtonsRequireExplicitLabelsAndProximity() {
        for (label in listOf("Send", "Send message", "Envoyer", "Envoyer la demande")) assertTrue(label, ArenaSafety.isSendLabel(label))
        for (label in listOf("", "Send payment", "Envoyer le paiement", "Resend", "Stop", "Envoyer le message à Pierre")) assertFalse(label, ArenaSafety.isSendLabel(label))
        val field = listOf(10, 100, 400, 160)
        assertTrue(ArenaSafety.nearComposer(field, listOf(360, 110, 390, 145)))
        assertFalse(ArenaSafety.nearComposer(field, listOf(10, 800, 90, 850)))
        assertFalse(ArenaSafety.nearComposer(field, listOf(0, 0, 0, 0)))
        assertFalse(ArenaSafety.nearComposer(field, listOf(10, 0, 400, 500)))
    }
    @Test fun clickableParentMustCloselySurroundTheField() {
        assertTrue(ArenaSafety.tightContainer(listOf(0, 0, 100, 60), listOf(5, 5, 95, 55)))
        assertFalse(ArenaSafety.tightContainer(listOf(0, 0, 1000, 2000), listOf(0, 1800, 1000, 1900)))
        assertFalse(ArenaSafety.tightContainer(listOf(0, 0, 50, 50), listOf(0, 0, 100, 50)))
        assertFalse(ArenaSafety.tightContainer(listOf(0, 0, 0, 50), listOf(0, 0, 0, 50)))
    }
    @Test fun selectedFieldRequiresEverySafetyCondition() {
        fun eligible(same: Boolean = true, window: Boolean = true, focus: Boolean = true,
                     visible: Boolean = true, password: Boolean = false, empty: Boolean = true,
                     supports: Boolean = true, address: Boolean = false) =
            ArenaSafety.mayUseSelectedField(same, window, focus, visible, password, empty, supports, address)
        assertTrue(eligible())
        assertFalse(eligible(same = false))
        assertFalse(eligible(window = false))
        assertFalse(eligible(focus = false))
        assertFalse(eligible(visible = false))
        assertFalse(eligible(password = true))
        assertFalse(eligible(empty = false))
        assertEquals('B', ArenaSafety.selectedFieldBlock(true, true, true, true, false, false, true, false))
        assertEquals('W', ArenaSafety.selectedFieldBlock(true, false, true, true, false, true, true, false))
        assertFalse(eligible(supports = false))
        assertFalse(eligible(address = true))
    }
    @Test fun recognizesPromptHintsNotPasswords() {
        assertTrue(ArenaSafety.isPromptHint("Ask anything"))
        assertTrue(ArenaSafety.isPromptHint("Message Arena"))
        assertFalse(ArenaSafety.isPromptHint("Password"))
        assertFalse(ArenaSafety.isPromptHint("Email"))
    }
}

class ArenaSafetyExtraTest {
    @Test fun otherChatSitesAreAllowedOnlyExactly() {
        for (a in listOf("gemini.google.com", "https://gemini.google.com/app", "https://grok.com/", "arena.ai"))
            assertTrue(a, ArenaSafety.isAllowedAddress(a))
        for (a in listOf("http://grok.com", "grok.com.evil.fr", "https://google.com", "https://gemini.google.com@evil.fr", "https://evil.fr/grok.com", ""))
            assertFalse(a, ArenaSafety.isAllowedAddress(a))
        assertTrue(ArenaSafety.replaceablePlaceholder("Ask Gemini"))
        assertFalse(ArenaSafety.replaceablePlaceholder("mon brouillon"))
    }
}

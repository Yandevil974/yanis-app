package com.yanis.arc.data

import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId

class PagesTest {
    private val json = """{"rubrique":"Voyage","titre":"Week-end au soleil","colonnes":["Barcelone","Lisbonne","Marrakech"],
        "lignes":[{"nom":"Trajet","valeurs":["1 h 50","2 h 30"]},{"nom":"","valeurs":["x"]}],"total":["270 €","280 €","220 €"],
        "liens":[{"prix":"https://www.exemple.fr/a?b=1","reserver":"http://exemple.fr"},{"prix":"javascript:alert(1)","reserver":"https://user@exemple.fr"}],"avis":"Marrakech est la moins chère."}"""
    private val page = Pages.parse(json, 1_798_000_000_000L)!!

    @Test fun readsAndKeepsThePage() {
        assertEquals(listOf("1 h 50", "2 h 30", "—"), page.rows[0].values)
        assertTrue(page.rows.last().strong); assertEquals(2, page.rows.size)
        assertEquals(page, Pages.parse(Pages.toJson(page), page.id))
        assertTrue(Pages.plain(page, ZoneId.of("UTC")).contains("Recherche du"))
    }

    @Test fun onlyOrdinaryLinksSurvive() {
        assertEquals("https://www.exemple.fr/a?b=1", page.links[0].price)
        assertEquals("", page.links[0].book); assertEquals(Pages.Links(), page.links[1]); assertEquals(3, page.links.size)
        listOf("https://192.168.1.1/x", "https://exemple.fr:8443/", "intent://x", "").forEach { assertEquals("", Pages.safeUrl(it)) }
    }

    @Test fun unusableAnswersMakeNoPage() {
        assertNull(Pages.parse("désolé", 1)); assertNull(Pages.parse("""{"colonnes":["Seul"],"lignes":[]}""", 1)); assertNull(Pages.parse("""{"colonnes":["A","B"]}""", 1))
    }

    @Test fun findsPagesAndChoicesByVoice() {
        val other = page.copy(id = 5, title = "Été en Italie", columns = listOf("Rome", "Naples", "Milan"))
        val list = listOf(page, other)
        assertEquals(page, Pages.find("les pages de voyage", list)); assertEquals(other, Pages.find("l'Italie", list)); assertNull(Pages.find("Japon", list))
        assertEquals(1, Pages.column("les prix de Lisbonne", page)); assertEquals(-1, Pages.column("Rome", page))
        assertEquals(other, Pages.neighbour(page, list, 1)); assertNull(Pages.neighbour(other, list, 1))
    }

    @Test fun stopClosesOnlyWhenSaidAlone() {
        assertTrue(Pages.wantsClose(" Stop.")); assertTrue(Pages.wantsClose("ferme la page")); assertFalse(Pages.wantsClose("stop la musique dans dix minutes"))
    }
}

package com.fwisn.onelibrary.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoversTest {

    @Test
    fun normalisesIsbns() {
        assertEquals("9788327160089", Covers.normalizeIsbn("978-83-271-6008-9"))
        assertEquals("837327944X", Covers.normalizeIsbn("83-7327-944-x (oprawa)"))
        // Digits in the qualifier are not part of the ISBN.
        assertEquals("9788324589845", Covers.normalizeIsbn("9788324589845 (t. 2)"))
        assertNull(Covers.normalizeIsbn("12345"))
        assertNull(Covers.normalizeIsbn("97883271600X9"))
        assertNull(Covers.normalizeIsbn("X123456789"))
    }

    @Test
    fun buildsLookupUrls() {
        assertEquals(
            "https://covers.openlibrary.org/b/isbn/9788327160089-M.jpg?default=false",
            Covers.openLibrary("9788327160089"),
        )
        assertEquals(
            "https://books.google.com/books?jscmd=viewapi&callback=c&bibkeys=ISBN:9780099551744,ISBN:9788327160089",
            Covers.googleLookupUrl(listOf("9780099551744", "9788327160089")),
        )
    }

    @Test
    fun readsGoogleThumbnails() {
        // Shape of the live reply on 2026-12-05: one ISBN with a cover, one without, one unknown.
        val body = """c({"ISBN:9780099551744":{"bib_key":"ISBN:9780099551744","info_url":"https://books.google.com/books?id=HxUdWV9dof8C\u0026source=gbs_ViewAPI","preview":"partial","thumbnail_url":"http://books.google.com/books/content?id=HxUdWV9dof8C\u0026printsec=frontcover\u0026img=1\u0026zoom=5"},
            "ISBN:9788327160089":{"bib_key":"ISBN:9788327160089","preview":"noview","embeddable":false}});"""
        assertEquals(
            mapOf("9780099551744" to "https://books.google.com/books/content?id=HxUdWV9dof8C&printsec=frontcover&img=1&zoom=1"),
            Covers.parseGoogle(body),
        )
        assertTrue(Covers.parseGoogle("c({});").isEmpty())
        assertTrue(Covers.parseGoogle("").isEmpty())
    }

    @Test
    fun googleCoverGoesFirst() {
        fun result(id: String, isbns: List<String>) = SearchResult(
            id = id, title = id, author = null, year = null, type = null,
            availability = Availability.UNKNOWN, availabilityText = null, holdings = emptyList(), url = "",
            isbns = isbns, coverUrls = isbns.map(Covers::openLibrary),
        )
        val results = Covers.withGoogleCovers(
            listOf(result("a", listOf("1111111111", "2222222222")), result("b", listOf("3333333333")), result("c", emptyList())),
            mapOf("2222222222" to "https://g/2"),
        )
        assertEquals(listOf("https://g/2", Covers.openLibrary("1111111111"), Covers.openLibrary("2222222222")), results[0].coverUrls)
        assertEquals(listOf(Covers.openLibrary("3333333333")), results[1].coverUrls)
        assertTrue(results[2].coverUrls.isEmpty())
    }
}

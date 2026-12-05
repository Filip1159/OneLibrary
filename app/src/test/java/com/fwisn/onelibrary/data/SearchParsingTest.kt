package com.fwisn.onelibrary.data

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fixtures follow the shapes the live catalogues returned for "lalka" on 2026-12-05. */
class SearchParsingTest {

    @Test
    fun parsesPrimoSearch() {
        val body = """{"info":{"totalResultsLocal":23,"total":23,"first":1,"last":10},"docs":[{
          "pnx":{"display":{"title":["Lalka / Bolesław Prus ; oprac. Anna Popławska."],
                            "creator":["Prus, Bolesław (1847-1912)${'$'}${'$'}QPrus, Bolesław"],
                            "creationdate":["cop. 2009"],"type":["book"]},
                 "control":{"recordid":["alma990001945720207662"]},
                 "addata":{"date":["2009"],"isbn":["978-83-7327-944-5","9788373279445","83-7327-944-X (oprawa)","9788373279001"]}},
          "delivery":{"availability":["available_in_library"],"holding":[
             {"mainLocation":"19 - Sołtysowicka","availabilityStatus":"available","callNumber":"","stackMapUrl":"https://maps.app.goo.gl/JGVv76Knp3MyzN2L6"},
             {"mainLocation":"57 - Szewska","availabilityStatus":"unavailable","callNumber":"821-3"}]}}]}"""
        val page = PrimoSearchParser.parse(body, page = 0, pageSize = 20)

        assertEquals(23, page.total)
        assertTrue(page.hasMore)
        val r = page.results.single()
        assertEquals("Lalka", r.title)
        assertEquals("Prus, Bolesław", r.author)
        assertEquals("2009", r.year)
        assertEquals("Book", r.type)
        assertEquals(Availability.AVAILABLE, r.availability)
        assertEquals("Available at 1 of 2 branches", r.availabilityText)
        assertEquals(listOf(true, false), r.holdings.map { it.available })
        assertTrue(r.url.contains("docid=alma990001945720207662"))
        // Duplicates dropped, at most two ISBNs, each tried on Open Library.
        assertEquals(listOf("9788373279445", "837327944X"), r.isbns)
        assertEquals(
            listOf(
                "https://covers.openlibrary.org/b/isbn/9788373279445-M.jpg?default=false",
                "https://covers.openlibrary.org/b/isbn/837327944X-M.jpg?default=false",
            ),
            r.coverUrls,
        )
        // The catalogue's own pin, else the bundled one for the branch (57 = Szewska).
        assertEquals(
            listOf("https://maps.app.goo.gl/JGVv76Knp3MyzN2L6", "https://maps.app.goo.gl/wvsK2QE3jEDawGaY8"),
            r.holdings.map { it.mapUrl },
        )
    }

    @Test
    fun personNamesLoseDatesAndRoles() {
        // Real creator value seen in Wrocław search results.
        assertEquals("Prus, Bolesław", cleanPersonName("Prus, Bolesław (1847-1912) Autor${'$'}${'$'}QPrus, Bolesław"))
        assertEquals("Popławska, Anna", cleanPersonName("Popławska, Anna (literatura). Opracowanie"))
    }

    @Test
    fun primoLastPageHasNoMore() {
        val page = PrimoSearchParser.parse("""{"info":{"total":3},"docs":[]}""", page = 0, pageSize = 20)
        assertFalse(page.hasMore)
        assertTrue(page.results.isEmpty())
    }

    private fun makHit(id: String, title: String, author: String, year: String, icon: String, counts: String, cover: String? = null) = """
        <div class="row">
          <div class="col-auto">${cover?.let { "<img class=\"img-cover\" alt=\"okładka\" src=\"/SkNewWeb/pictures/get_cover_local.jpg?id=$it&idAuthorize=1349\"/>" }.orEmpty()}</div>
          <div class="col pl-0">
            <div><p class="h4"><span class="f_firas_EXC"><a href="/SkNewWeb/record/523002892/$id">$title</a></span></p></div>
            <div><p class="h5 text-uppercase"><span class="f_firas_EXCL"><a href="/SkNewWeb/record/523002892/$id">$author</a></span></p></div>
            <div><p class="h6"><span class="text-secondary f_raleway_M">Rok wydania: $year</span></p></div>
            <div><p class="h6"><span class="text-secondary f_raleway_M">Prus, Bolesław (1847-1912). , Powieść</span></p></div>
            <div class="row mb-2"><div class="col-auto elements-icons"><span class="$icon fs-60p"></span></div></div>
            <div class="row">
              <div class="col-2 my-auto"><div class="row"><div class="col-auto mx-auto">dostępne</div></div>
                <div class="row"><div class="col-auto mx-auto">$counts</div></div></div>
              <div class="col-2 my-auto"><a class="btn btn-primary" href="/SkNewWeb/record/523002892/$id">sprawdź</a></div>
            </div>
          </div>
          <div class="col-auto"></div>
        </div>
        <div class="mt-2 collapse" id="biblioteki_$id"><div class="col-12"><div class="row even">
          <div class="col-auto my-auto pr-0"><span class="ski-marker-white fs-45p cpointer"></span></div>
          <div class="col-7"><div class="row"><div class="col-12 my-auto f_raleway_M">
            <p class="f_raleway_M adres-bib my-2"><a href="/SkNewWeb/bstart/523002892">Miejska i Gminna Biblioteka Publiczna w Trzebnicy</a><br/>
            <small><a href="/SkNewWeb/bstart/523002892">ul. Henryka Pobożnego 12a</a></small></p></div></div></div>
          <div class="col-2 my-auto"><div class="row"><div class="col-auto mx-auto">dostępne</div></div>
            <div class="row"><div class="col-auto mx-auto">$counts</div></div></div>
          <div class="col-2 my-auto"><a class="btn btn-primary" href="/SkNewWeb/record/523002892/$id">sprawdź</a></div>
        </div></div></div>
        <div class="row"><div class="col-12"><hr/></div></div>
    """

    @Test
    fun parsesMakSearch() {
        val html = """<html><body>
            <p class="h5"><span class="f_raleway_XB wyniki-header">Wyszukiwanie:</span> Znaleziono: 44 wyników .</p>
            ${makHit("6693865", "Lalka", "Prus, Bolesław", "[2001].", "ski-ksi", "0 z 1", cover = "31615")}
            ${makHit("2441326", "Lalka", "Stevens, Taylor", "2014.", "ski-aud", "2 z 3")}
        </body></html>"""
        val doc = Jsoup.parse(html, "https://xn--szukamksiki-4kb16m.pl/SkNewWeb/search")

        assertEquals(44, MakParser.searchTotal(doc))
        val results = MakParser.parseSearch(doc)
        assertEquals(2, results.size)

        val prus = results[0]
        assertEquals("6693865", prus.id)
        assertEquals("Lalka", prus.title)
        assertEquals("Prus, Bolesław", prus.author)
        assertEquals("2001", prus.year)
        assertEquals("Book", prus.type)
        assertEquals(Availability.UNAVAILABLE, prus.availability)
        // No copy counts for Trzebnica: the card says just "Available" / "On loan".
        assertNull(prus.availabilityText)
        assertEquals("Trzebnica", prus.holdings.single().location)
        assertEquals("https://xn--szukamksiki-4kb16m.pl/SkNewWeb/record/523002892/6693865", prus.url)
        assertEquals(
            listOf("https://xn--szukamksiki-4kb16m.pl/SkNewWeb/pictures/get_cover_local.jpg?id=31615&idAuthorize=1349"),
            prus.coverUrls,
        )

        val stevens = results[1]
        assertEquals("Audiobook", stevens.type)
        assertEquals(Availability.AVAILABLE, stevens.availability)
        assertNull(stevens.availabilityText)
        assertEquals(true, stevens.holdings.single().available)
        assertNull(stevens.holdings.single().detail)
        // A hit without a cover image, and the cover of the hit before it is not borrowed.
        assertTrue(stevens.coverUrls.isEmpty())
        assertTrue(prus.holdings.single().mapUrl!!.startsWith("https://www.google.com/maps/search/?api=1&query=Miejska+i+Gminna"))
    }
}

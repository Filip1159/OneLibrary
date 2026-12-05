package com.fwisn.onelibrary.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

/** Small shared helpers: availability, name cleanup, URL encoding, hours translation, MAK replies. */
class HelpersTest {

    private fun holding(available: Boolean?) = Holding(location = "x", available = available, detail = null)

    @Test
    fun availabilityOfHoldings() {
        assertEquals(Availability.AVAILABLE, availabilityOf(listOf(holding(false), holding(null), holding(true))))
        assertEquals(Availability.UNAVAILABLE, availabilityOf(listOf(holding(false), holding(false))))
        assertEquals(Availability.UNKNOWN, availabilityOf(listOf(holding(false), holding(null))))
        assertEquals(Availability.UNKNOWN, availabilityOf(emptyList()))
    }

    @Test
    fun personNameCleanup() {
        assertEquals("Nesbø, Jo", cleanPersonName("Nesbø, Jo"))
        assertEquals("Zimnicka, Iwona", cleanPersonName("Zimnicka, Iwona tłumaczenie"))
        assertEquals("Lem, Stanisław", cleanPersonName("Lem,   Stanisław (1921-2006)."))
        // A role word inside the name is not a trailing role.
        assertEquals("Autorka, Anna", cleanPersonName("Autorka, Anna"))
    }

    @Test
    fun encodesFormsWithRepeatedKeysAndPolishLetters() {
        assertEquals(
            "q=Kr%C3%B3lestwo+Nesb%C3%B8&f=a&f=b%26c",
            Http.encodePairs(listOf("q" to "Królestwo Nesbø", "f" to "a", "f" to "b&c")),
        )
        assertEquals("a=1&b=%3D", Http.encodeForm(linkedMapOf("a" to "1", "b" to "=")))
        assertEquals(
            "https://www.google.com/maps/search/?api=1&query=ul.+Henryka+Pobo%C5%BCnego+12a%2C+Trzebnica",
            LibraryMaps.search("ul. Henryka Pobożnego 12a, Trzebnica"),
        )
    }

    @Test
    fun translatesPolishOpeningHours() {
        assertEquals("12–19", BranchHoursParser.translate("12 - 19"))
        assertEquals("10–18, break 14–14:20", BranchHoursParser.translate("10-18,  Przerwa 14 -14:20"))
        assertEquals(BranchHours.CLOSED, BranchHoursParser.translate("Nieczynne"))
    }

    @Test
    fun shortensTrzebnicaLibraryName() {
        assertEquals("Trzebnica", MakParser.shortLibraryName("Miejska i Gminna Biblioteka Publiczna w Trzebnicy"))
        assertEquals("Filia w Ujeźdźcu", MakParser.shortLibraryName("Filia w Ujeźdźcu"))
    }

    @Test
    fun cleansMakAuthorLists() {
        // The example from the function's documentation.
        assertEquals(
            "Hjorth, Michael; Rosenfeldt, Hans",
            MakParser.cleanAuthors("Hjorth, Michael (1963- ). , Rosenfeldt, Hans (1964- ). Autor , Muszalski, Maciej Tłumaczenie"),
        )
        assertNull(MakParser.cleanAuthors("   "))
    }

    @Test
    fun unexpectedMakRenewReplies() {
        for (body in listOf("<html>Session expired</html>", """{"status":"ok"}""")) {
            try {
                MakParser.parseRenew(body)
                fail("Expected a LibraryException for $body")
            } catch (e: LibraryException) {
                assertEquals("Unexpected reply to the renewal.", e.message)
            }
        }
    }
}

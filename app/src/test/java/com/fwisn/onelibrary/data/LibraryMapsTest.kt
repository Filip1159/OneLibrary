package com.fwisn.onelibrary.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryMapsTest {
    @Test
    fun knownBranchUsesTheLibrarysOwnPin() {
        assertEquals("https://maps.app.goo.gl/4R2jL1LLniJJsGWGA", LibraryMaps.wroclawBranch("26 - Olszewskiego"))
        // Single-digit codes are written "01 - Sztabowa" by the catalogue; accept both.
        assertEquals("https://maps.app.goo.gl/2cLPPTm7KZFKfYD3A", LibraryMaps.wroclawBranch("1 - Sztabowa"))
    }

    @Test
    fun unknownBranchFallsBackToAMapsSearch() {
        val url = LibraryMaps.wroclawBranch("99 - Nowa")!!
        assertTrue(url, url.startsWith("https://www.google.com/maps/search/?api=1&query="))
        assertTrue(url, url.contains("filia+nr+99%2C+Nowa"))
    }

    @Test
    fun nonBranchNamesHaveNoLink() {
        assertNull(LibraryMaps.wroclawBranch("Miejska Biblioteka Publiczna"))
        assertNull(LibraryMaps.wroclawBranch(null))
    }

    @Test
    fun primoLoanGetsItsBranchLink() {
        val loan = LoansParser.parseLoan(org.json.JSONObject("""{"title":"Pierwszy śnieg","mainlocationname":"26 - Olszewskiego"}"""))
        assertEquals("https://maps.app.goo.gl/4R2jL1LLniJJsGWGA", loan.mapUrl)
    }
}

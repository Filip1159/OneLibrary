package com.fwisn.onelibrary.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate
import java.util.Base64

class ParsingTest {

    private fun jwt(payload: String): String {
        val enc = Base64.getUrlEncoder().withoutPadding()
        return "eyJhbGciOiJFUzI1NiJ9." + enc.encodeToString(payload.toByteArray()) + ".sig"
    }

    @Test
    fun guestTokenIsNotPatron() {
        // Claims copied from a real guest token served by the library.
        val info = Jwt.decode(jwt("""{"exp":1796512740,"userName":"anonymous-1204_231900","userGroup":"GUEST","signedIn":null}"""))!!
        assertFalse(info.isPatron)
        assertEquals(1796512740L, info.expiresAt)
    }

    @Test
    fun signedInTokenIsPatron() {
        val info = Jwt.decode(jwt("""{"exp":4102444800,"userName":"123","displayName":"Jan K","userGroup":"01","signedIn":true}"""))!!
        assertTrue(info.isPatron)
        assertFalse(info.isExpired())
        assertEquals("Jan K", info.displayName)
    }

    @Test
    fun loginResponseYieldsToken() {
        val token = jwt("""{"userGroup":"01","signedIn":true}""")
        assertEquals(token, PrimoClient().extractJwt("""{"jwtData":"$token","redirectUrl":"x"}"""))
        assertEquals(token, PrimoClient().extractJwt("\"$token\""))
        assertNull(PrimoClient().extractJwt("<html>error</html>"))
    }

    @Test
    fun parsesNestedLoanList() {
        val page = LoansParser.parse(
            """{"status":"ok","data":{"loans":{"loan":[
              {"title":"Lalka /","author":"Prus, Bolesław","duedate":"20261215","loandate":"20261115",
               "mainlocationname":"Filia nr 1","renew":"Y","itemid":7}
            ]},"totalCount":1}}"""
        )
        assertEquals(1, page.totalCount)
        val loan = page.loans.single()
        assertEquals("Lalka", loan.title)
        assertEquals("Prus, Bolesław", loan.author)
        assertEquals(LocalDate.of(2026, 12, 15), loan.dueDate)
        assertEquals(LocalDate.of(2026, 11, 15), loan.loanDate)
        assertEquals("Filia nr 1", loan.location)
        assertEquals(true, loan.renewable)
        assertTrue(loan.raw.contains("itemid" to "7"))
    }

    @Test
    fun parsesSingleLoanObjectAndOtherDateFormats() {
        val page = LoansParser.parse("""{"status":"ok","data":{"loans":{"loan":{"title":"Solaris","dueDate":"15/01/2027"}}}}""")
        assertEquals(LocalDate.of(2027, 1, 15), page.loans.single().dueDate)
        assertEquals(LocalDate.of(2027, 1, 15), LoansParser.parseDate("2027-01-15T23:59:00Z"))
        assertEquals(LocalDate.of(2027, 1, 15), LoansParser.parseDate("15.01.2027"))
    }

    @Test
    fun findsLoansUnderUnexpectedKeys() {
        val page = LoansParser.parse("""{"data":{"items":{"list":[{"Title":"Wiedźmin"}]}}}""")
        assertEquals("Wiedźmin", page.loans.single().title)
    }

    @Test
    fun titleDropsStatementOfResponsibility() {
        // Real title format seen in the Wrocław loan history.
        assertEquals("Pierwszy śnieg", LoansParser.shortTitle("Pierwszy śnieg / Jo Nesbø ; przeł. Iwona Zimnicka. (1)"))
        assertEquals("Solaris", LoansParser.shortTitle("Solaris"))
    }

    @Test
    fun emptyListIsFine() {
        assertTrue(LoansParser.parse("""{"status":"ok","data":{"loans":{"loan":[]},"totalCount":0}}""").loans.isEmpty())
    }

    @Test
    fun guestReplyMeansSessionExpired() {
        // Exact reply the server gives to a guest token.
        try {
            LoansParser.parse("""{"beaconO22":"0","status":"failed","reply-code":"0002","reply-text":"The patron ID is invalid","data":null}""")
            fail()
        } catch (e: LibraryException) {
            assertTrue(e.sessionExpired)
        }
    }

    @Test
    fun primoLoanKeepsLoanIdForRenewing() {
        val loan = LoansParser.parseLoan(org.json.JSONObject("""{"title":"Lalka","loanid":"1@2345","renew":"Y"}"""))
        assertEquals("1@2345", loan.renewId)
        assertEquals(true, loan.renewable)
    }

    @Test
    fun parsesPrimoRenewSuccess() {
        val r = LoansParser.parseRenew(
            """{"status":"ok","data":{"loans":{"loan":[{"id":"1@2345","renewed":"Y","duedate":"20270105","duehour":"2359"}]}}}""",
        )
        assertEquals(RenewOutcome.RENEWED, r.outcome)
        assertEquals(LocalDate.of(2027, 1, 5), r.newDueDate)
    }

    @Test
    fun parsesPrimoRenewRefusal() {
        val r = LoansParser.parseRenew(
            """{"data":{"loans":{"loan":{"id":"1","renewed":"N","renewstatuses":{"renewstatus":["Item is requested by another patron"]}}}}}""",
        )
        assertEquals(RenewOutcome.REFUSED, r.outcome)
        assertEquals("Item is requested by another patron", r.message)
    }
}

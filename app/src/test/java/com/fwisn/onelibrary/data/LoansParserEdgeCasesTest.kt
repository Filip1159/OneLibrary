package com.fwisn.onelibrary.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate

/** Error replies and less common shapes of the Primo loan and renewal replies. */
class LoansParserEdgeCasesTest {

    private inline fun expectLibraryException(block: () -> Unit): LibraryException {
        try {
            block()
        } catch (e: LibraryException) {
            return e
        }
        fail("Expected a LibraryException")
        throw AssertionError()
    }

    @Test
    fun otherFailuresDoNotEndTheSession() {
        val e = expectLibraryException {
            LoansParser.parse("""{"status":"failed","reply-text":"Service temporarily unavailable"}""")
        }
        assertEquals("Service temporarily unavailable", e.message)
        assertFalse(e.sessionExpired)
    }

    @Test
    fun failureWithoutTextGetsADefaultMessage() {
        val e = expectLibraryException { LoansParser.parse("""{"status":"FAILED","reply-text":null}""") }
        assertEquals("The library server refused the request.", e.message)
    }

    @Test
    fun findsNestedTotal() {
        val page = LoansParser.parse("""{"data":{"loans":{"loan":[]},"meta":{"total_count":"12"}}}""")
        assertEquals(12, page.totalCount)
        assertNull(LoansParser.parse("""{"data":{"loans":[]}}""").totalCount)
    }

    @Test
    fun readsLoanFieldsLeniently() {
        val loan = LoansParser.parseLoan(
            JSONObject(
                """{"itemTitle":"Lalka","creator":"Prus","due_date":"2027-01-15","returnedDate":"20270110",
                   "mainLocationName":"26 - Olszewskiego","secondaryLocationName":"Wypożyczalnia",
                   "callNumber":"821.162.1","loanStatus":"Active","isRenewable":"false","empty":"  ","nothing":null}""",
            ),
        )
        assertEquals("Lalka", loan.title)
        assertEquals("Prus", loan.author)
        assertEquals(LocalDate.of(2027, 1, 15), loan.dueDate)
        assertEquals(LocalDate.of(2027, 1, 10), loan.returnDate)
        assertEquals("26 - Olszewskiego · Wypożyczalnia", loan.location)
        assertEquals("821.162.1", loan.callNumber)
        assertEquals("Active", loan.status)
        assertEquals(false, loan.renewable)
        assertNull(loan.renewId)
        // The branch has a known map pin.
        assertTrue(loan.mapUrl!!.startsWith("https://maps.app.goo.gl/"))
        // Blank and null values are left out of the details view.
        assertFalse(loan.raw.any { it.first == "empty" || it.first == "nothing" })
    }

    @Test
    fun sameLocationIsNotRepeated() {
        val loan = LoansParser.parseLoan(JSONObject("""{"title":"X","libraryName":"Filia","secondaryLocationName":"Filia"}"""))
        assertEquals("Filia", loan.location)
    }

    @Test
    fun loanWithoutTitleOrRenewFlag() {
        val loan = LoansParser.parseLoan(JSONObject("""{"author":"Anon"}"""))
        assertEquals("(untitled)", loan.title)
        assertNull(loan.renewable)
        assertNull(loan.location)
        assertNull(loan.mapUrl)
    }

    @Test
    fun unparseableDatesAreNull() {
        assertNull(LoansParser.parseDate(null))
        assertNull(LoansParser.parseDate("   "))
        assertNull(LoansParser.parseDate("soon"))
        assertNull(LoansParser.parseDate("2027-13-40"))
        assertEquals(LocalDate.of(2027, 1, 15), LoansParser.parseDate(" 20270115 "))
        assertEquals(LocalDate.of(2027, 1, 15), LoansParser.parseDate("15-01-2027"))
        assertEquals(LocalDate.of(2027, 1, 15), LoansParser.parseDate("2027-01-15 23:59"))
    }

    @Test
    fun shortTitleKeepsTitlesMadeOnlyOfPunctuation() {
        assertEquals("Lalka", LoansParser.shortTitle("Lalka :"))
        assertEquals("/", LoansParser.shortTitle(" / "))
    }

    @Test
    fun renewalWaitingForStaff() {
        val r = LoansParser.parseRenew("""{"data":{"loans":[{"renewed":"p","duedate":"20270105"}]}}""")
        assertEquals(RenewOutcome.PENDING, r.outcome)
        assertEquals(LocalDate.of(2027, 1, 5), r.newDueDate)
    }

    @Test
    fun refusalReasonsFromObjectsAreJoined() {
        val r = LoansParser.parseRenew(
            """{"data":{"loans":{"loan":{"renewed":"N","renewstatuses":{"renewstatus":[
                {"value":"Limit reached"},{"desc":"Item requested"},{"code":"  "}]}}}}}""",
        )
        assertEquals(RenewOutcome.REFUSED, r.outcome)
        assertEquals("Limit reached; Item requested", r.message)
    }

    @Test
    fun refusalWithoutReasonsFallsBackToLoanStatus() {
        val r = LoansParser.parseRenew("""{"data":{"loans":{"loan":{"renewed":"N","loanstatus":"Overdue"}}}}""")
        assertEquals("Overdue", r.message)
        val single = LoansParser.parseRenew(
            """{"data":{"loans":{"loan":{"renewed":"N","renewstatuses":{"renewstatus":{"value":"Blocked"}}}}}}""",
        )
        assertEquals("Blocked", single.message)
    }

    @Test
    fun renewalErrors() {
        val expired = expectLibraryException {
            LoansParser.parseRenew("""{"status":"failed","reply-text":"The patron ID is invalid"}""")
        }
        assertTrue(expired.sessionExpired)

        val empty = expectLibraryException { LoansParser.parseRenew("""{"status":"ok","data":{"loans":[]}}""") }
        assertEquals("Unexpected reply to the renewal.", empty.message)
        assertFalse(empty.sessionExpired)
    }
}

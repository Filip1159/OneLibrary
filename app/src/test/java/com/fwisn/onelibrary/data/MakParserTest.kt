package com.fwisn.onelibrary.data

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Markup mirrors the real szukamksiążki.pl account page and history fragment; the books are made up. */
class MakParserTest {

    private fun item(title: String, authors: String, labels: Pair<String, String>, dates: Pair<String, String>, renew: Boolean) = """
        <div class="row">
          <div class="col-auto d-print-none"><img class="img-cover" alt="" src="/SkNewWeb/images/x.png"></div>
          <div class="col pl-0">
            <p class="h4"><span class="f_firas_EXC"><a href="/SkNewWeb/record/523002892/111">$title</a></span></p>
            <p class="h5 text-uppercase"><span class="f_firas_EXCL"><a href="/SkNewWeb/x">$authors</a></span></p>
            <p class="h6"><span class="text-secondary f_raleway_M"><a href="/SkNewWeb/y">Powieść polska</a></span></p>
            <div class="row mb-2"><div class="col elements-icons"><span class="ski-ksi fs-60p"></span></div></div>
          </div>
          <div class="col-4 pl-0">
            <div>
              <div class="row"><div class="col-6 small text-center">${labels.first}</div><div class="col-6 small text-center">${labels.second}</div></div>
              <div class="row mt-2"><div class="col-6 text-center my-auto">${dates.first}</div><div class="col-6 text-center my-auto">${dates.second}</div></div>
              <div class="row mt-4 d-print-none">
                <div class="col-auto my-auto" onclick="pokazMape(1)"><span class="ski-marker-white fs-45p cpointer"></span></div>
                <div class="col"><p>Miejska i Gminna Biblioteka Publiczna w Trzebnicy<br><small>ul. Henryka Pobożnego 12a</small><br><small>55-100 Trzebnica</small></p></div>
              </div>
            </div>
          </div>
          ${if (renew) """<div class="col-auto pl-0"><button class="btn btn-primary" onclick="przedluz(-5,77)">przedłuż</button></div>""" else ""}
        </div>
        <div class="row"><div class="col-12"><hr></div></div>
    """

    @Test
    fun parsesCurrentLoansFromAccountPage() {
        val html = """<html><body><div class="tab-content">
            <div id="wypozyczone" class="tab-pane active">
              ${item("Test book one /", "Kowalska, Anna (1970- ).\n , \n Nowak, Jan (1980- ). Autor\n , \n Wiśniewski, Piotr Tłumaczenie", "wypożyczone:" to "do zwrotu:", "03.12.2026" to "11.01.2027", renew = true)}
            </div>
            <div id="historia" class="tab-pane">
              ${item("Old book", "Zieliński, Adam", "wypożyczone:" to "zwrócone:", "01.10.2026" to "20.10.2026", renew = false)}
            </div>
        </div></body></html>"""
        val doc = Jsoup.parse(html, "https://xn--szukamksiki-4kb16m.pl/SkNewWeb/account")
        val loans = MakParser.parseItems(doc.getElementById("wypozyczone")!!)

        val loan = loans.single()
        assertEquals("Test book one", loan.title)
        assertEquals("Kowalska, Anna; Nowak, Jan", loan.author)
        assertEquals(LocalDate.of(2026, 12, 3), loan.loanDate)
        assertEquals(LocalDate.of(2027, 1, 11), loan.dueDate)
        assertNull(loan.returnDate)
        assertEquals("Trzebnica", loan.location)
        assertEquals(true, loan.renewable)
        assertEquals("-5,77", loan.renewId)
        assertTrue(loan.raw.contains("Rekord" to "https://xn--szukamksiki-4kb16m.pl/SkNewWeb/record/523002892/111"))
    }

    @Test
    fun parsesHistoryFragment() {
        val fragment = item("Old book", "Zieliński, Adam", "wypożyczone:" to "zwrócone:", "01.10.2026" to "20.10.2026", renew = false) +
            item("Another", "", "wypożyczone:" to "zwrócone:", "02.09.2026" to "15.09.2026", renew = false) +
            """<ul class="pagination"><li class="page-item active"><a class="page-link">1</a></li></ul>"""
        val loans = MakParser.parseItems(Jsoup.parse(fragment))

        assertEquals(2, loans.size)
        assertEquals(LocalDate.of(2026, 10, 20), loans[0].returnDate)
        assertNull(loans[0].dueDate)
        assertFalse(loans[0].renewable!!)
        assertNull(loans[0].renewId)
        assertNull(loans[1].author)
    }

    @Test
    fun keepsContributorsWhenNoneIsAnAuthor() {
        assertEquals("Wiśniewski, Piotr", MakParser.cleanAuthors("Wiśniewski, Piotr Tłumaczenie"))
    }

    @Test
    fun parsesMakRenewReplies() {
        val ok = MakParser.parseRenew("""{"extendedTo":"2027-02-08"}""")
        assertEquals(RenewOutcome.RENEWED, ok.outcome)
        assertEquals(LocalDate.of(2027, 2, 8), ok.newDueDate)

        assertEquals(LocalDate.of(2027, 2, 8), MakParser.parseRenew("""{"extendedTo":"08.02.2027"}""").newDueDate)

        val refused = MakParser.parseRenew("""{"error":"Przekroczono limit prolongat"}""")
        assertEquals(RenewOutcome.REFUSED, refused.outcome)
        assertEquals("Przekroczono limit prolongat", refused.message)
    }
}

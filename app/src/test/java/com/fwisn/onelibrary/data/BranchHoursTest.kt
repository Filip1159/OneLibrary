package com.fwisn.onelibrary.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

/** Fixture follows the markup of https://biblioteka.wroc.pl/filie/ on 2026-12-05. */
class BranchHoursTest {

    private fun branch(title: String, rows: String, alert: String) = """
        <div class="branch-item js-branch-item">
          <div class="branch-item__box js-branch-item__box" aria-expanded="false" role="button" tabindex="0">
            <h2 class="branch-item__branch-number js-branch-title">$title</h2>
            <h3 class="branch-item__branch-address">ul. Przykładowa 1</h3>
            <div class="branch-item__alert-container"><p class="branch-item__alert">Uwaga zmiana. Zobacz alert.</p></div>
          </div>
          <div id="branch-item__dropdown-1" class="branch-item__dropdown js-branch-item-dropdown">
            <div class="branch-item__box"><div class="branch-item__dropdown-content">
              <div class="branch-item__alert-container"><p class="branch-item__alert">$alert</p></div>
              <div class="branch-item__dropdown-column js-hours">
                <h4 class="branch-item__column-title">Godziny otwarcia:</h4>
                <table class="opening-hours" style="margin-left: -3px;">$rows</table>
              </div>
            </div></div>
          </div>
        </div>"""

    private fun row(day: String, hours: String) = """<tr> <th scope="row">$day</th> <td>$hours</td> </tr>"""

    private val html = "<html><body>" +
        branch(
            "Filia nr 1",
            row("Poniedziałek", "10-19") + row("Wtorek", "10-19") + row("Środa", "12-16") +
                row("Czwartek", "10-19") + row("Piątek", "10-19") + row("Sobota", "9-15"),
            "16 grudnia (środa) biblioteka będzie nieczynna.",
        ) +
        branch(
            "Filia nr 19",
            row("Poniedziałek", "12-19, przerwa 15-15:20") + row("Sobota", "9 - 15, (1 i 3 sobota w miesiącu), przerwa 13-13:20"),
            "27 listopada (piątek) biblioteka będzie nieczynna. 16 grudnia (środa) biblioteka będzie nieczynna.",
        ) +
        branch(
            "Filia nr 26",
            row("Poniedziałek", "12-19") + row("Sobota", "nieczynne"),
            "We wtorki 1.12 oraz 8.12 filia będzie czynna od godz. 11.30.",
        ) +
        branch("Centrum Aktywności Lokalnej Jagodno", row("Poniedziałek", "8-15"), "") +
        "</body></html>"

    @Test
    fun parsesHoursByBranchNumber() {
        val hours = BranchHoursParser.parse(html)
        // Branches without a number (CAL Jagodno) can't be matched to catalogue locations.
        assertEquals(setOf("01", "19", "26"), hours.keys)

        val f1 = hours.getValue("01")
        assertEquals("Filia nr 1", f1.title)
        assertEquals("12–16", f1.week[DayOfWeek.WEDNESDAY])
        assertEquals("9–15", f1.week[DayOfWeek.SATURDAY])
        assertNull(f1.week[DayOfWeek.SUNDAY])
        assertEquals("https://biblioteka.wroc.pl/filie/filia-nr-1/", f1.pageUrl)
        // The "see the alert" teaser is dropped, the alert itself kept.
        assertEquals(listOf("16 grudnia (środa) biblioteka będzie nieczynna."), f1.notices)

        val f19 = hours.getValue("19")
        assertEquals("12–19, break 15–15:20", f19.week[DayOfWeek.MONDAY])
        assertEquals("9–15 (1st & 3rd Saturday of the month), break 13–13:20", f19.week[DayOfWeek.SATURDAY])

        assertEquals(BranchHours.CLOSED, hours.getValue("26").week[DayOfWeek.SATURDAY])
    }

    @Test
    fun noticesCloseSpecificDays() {
        val hours = BranchHoursParser.parse(html)
        val f19 = hours.getValue("19")
        val dec16 = LocalDate.of(2026, 12, 16) // a Wednesday
        val dec9 = LocalDate.of(2026, 12, 9)
        assertTrue(f19.isClosedOn(dec16))
        assertTrue(f19.isClosedOn(LocalDate.of(2026, 11, 27)))
        assertFalse(f19.closedByNotice(dec9))
        // "1 grudnia" must not match "16 grudnia" or "11 grudnia".
        assertFalse(f19.closedByNotice(LocalDate.of(2026, 12, 1)))
        assertFalse(f19.closedByNotice(LocalDate.of(2026, 12, 6)))

        assertEquals("12–16", hours.getValue("01").hoursOn(LocalDate.of(2026, 12, 2)))
        assertEquals(BranchHours.CLOSED, hours.getValue("01").hoursOn(LocalDate.of(2026, 12, 6))) // Sunday
        // A notice about shorter hours does not mark the day closed.
        assertFalse(hours.getValue("26").closedByNotice(LocalDate.of(2026, 12, 1)))
    }

    @Test
    fun trzebnicaOpensOnListedSaturdaysOnly() {
        val h = TrzebnicaHours.HOURS
        assertEquals("9–16", h.hoursOn(LocalDate.of(2026, 12, 7))) // Monday
        assertEquals("11–18", h.hoursOn(LocalDate.of(2026, 12, 8))) // Tuesday
        assertTrue(h.isClosedOn(LocalDate.of(2026, 12, 9))) // Wednesday: internal work
        assertEquals("9–13", h.hoursOn(LocalDate.of(2026, 12, 12))) // listed Saturday
        assertTrue(h.isClosedOn(LocalDate.of(2026, 11, 14))) // unlisted Saturday
        assertTrue(h.isClosedOn(LocalDate.of(2026, 12, 13))) // Sunday
        // After the list ends the app can't know which Saturdays are open.
        assertEquals("9–13 (selected Saturdays)", h.hoursOn(LocalDate.of(2027, 1, 9)))
    }

    @Test
    fun branchCodeFromCatalogueLocation() {
        assertEquals("26", LibraryMaps.wroclawBranchCode("26 - Olszewskiego"))
        assertEquals("01", LibraryMaps.wroclawBranchCode("1 - Sztabowa"))
        assertNull(LibraryMaps.wroclawBranchCode("Miejska i Gminna Biblioteka Publiczna w Trzebnicy"))
        assertNull(LibraryMaps.wroclawBranchCode(null))
    }
}

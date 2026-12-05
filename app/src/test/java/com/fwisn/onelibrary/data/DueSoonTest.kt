package com.fwisn.onelibrary.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class DueSoonTest {
    private val today = LocalDate.of(2026, 12, 5)

    private fun loan(title: String, due: LocalDate?) = Loan(
        title = title, author = null, dueDate = due, loanDate = null, returnDate = null,
        status = null, location = null, callNumber = null, renewable = null, raw = emptyList(),
    )

    @Test
    fun picksBooksDueInUnderAWeekAndOverdueOnes() {
        val items = DueSoon.select(
            mapOf(
                Library.WROCLAW to listOf(
                    loan("In a week", today.plusDays(7)),
                    loan("In six days", today.plusDays(6)),
                    loan("No date", null),
                ),
                Library.TRZEBNICA to listOf(loan("Overdue", today.minusDays(2)), loan("Later", today.plusDays(37))),
            ),
            today,
        )
        assertEquals(listOf("Overdue", "In six days"), items.map { it.title })
        assertEquals(listOf(-2L, 6L), items.map { it.daysLeft })
    }

    @Test
    fun wordsTheNotification() {
        assertNull(DueSoon.notice(emptyList()))

        val one = DueSoon.notice(listOf(DueItem(Library.TRZEBNICA, "Lalka", today.plusDays(1), 1)))!!
        assertEquals("“Lalka” is due tomorrow", one.title)
        assertEquals(listOf("Lalka — due tomorrow · Trzebnica"), one.lines)

        val two = DueSoon.notice(
            listOf(
                DueItem(Library.WROCLAW, "A", today.minusDays(3), -3),
                DueItem(Library.TRZEBNICA, "B", today.plusDays(4), 4),
            ),
        )!!
        assertEquals("2 books due soon (1 overdue)", two.title)
        assertEquals(listOf("A — 3 days overdue · Wrocław", "B — due in 4 days · Trzebnica"), two.lines)
    }
}

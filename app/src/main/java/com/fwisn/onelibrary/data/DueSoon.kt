package com.fwisn.onelibrary.data

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** One shared client per library, used by the screens and the background reminder alike. */
object Backends {
    private val clients: Map<Library, LibraryBackend> = mapOf(
        Library.WROCLAW to PrimoClient(),
        Library.TRZEBNICA to MakClient(),
    )

    fun of(lib: Library): LibraryBackend = clients.getValue(lib)
}

data class DueItem(val library: Library, val title: String, val dueDate: LocalDate, val daysLeft: Long)

data class DueNotice(val title: String, val lines: List<String>)

object DueSoon {
    /** Remind when a book is due in fewer than this many days (overdue books included). */
    const val WINDOW_DAYS = 7L

    fun select(loans: Map<Library, List<Loan>>, today: LocalDate): List<DueItem> =
        loans.flatMap { (lib, list) ->
            list.mapNotNull { loan ->
                val due = loan.dueDate ?: return@mapNotNull null
                val days = ChronoUnit.DAYS.between(today, due)
                if (days < WINDOW_DAYS) DueItem(lib, loan.title, due, days) else null
            }
        }.sortedWith(compareBy({ it.dueDate }, { it.title }))

    /** Text of the notification, or null when nothing is due soon. */
    fun notice(items: List<DueItem>): DueNotice? {
        if (items.isEmpty()) return null
        val overdue = items.count { it.daysLeft < 0 }
        val title = when {
            items.size == 1 -> "“${items[0].title}” ${whenText(items[0].daysLeft, sentence = true)}"
            overdue == items.size -> "${items.size} books are overdue"
            overdue > 0 -> "${items.size} books due soon ($overdue overdue)"
            else -> "${items.size} books due within a week"
        }
        val lines = items.map { "${it.title} — ${whenText(it.daysLeft, sentence = false)} · ${it.library.shortName}" }
        return DueNotice(title, lines)
    }

    private fun whenText(days: Long, sentence: Boolean): String {
        val prefix = if (sentence) "is " else ""
        return when {
            days < -1 -> "$prefix${-days} days overdue"
            days == -1L -> "${prefix}1 day overdue"
            days == 0L -> "${prefix}due today"
            days == 1L -> "${prefix}due tomorrow"
            else -> "${prefix}due in $days days"
        }
    }
}

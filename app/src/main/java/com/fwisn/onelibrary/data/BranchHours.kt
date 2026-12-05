package com.fwisn.onelibrary.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month

/** Opening hours of one Wrocław branch, as published on biblioteka.wroc.pl. */
data class BranchHours(
    /** Branch number as the catalogue writes it, e.g. "26" or "01". */
    val code: String,
    /** The website's name for it, e.g. "Filia nr 26". */
    val title: String,
    /** Hours per weekday, translated: "12–19", "12–19, break 15–15:20", "closed". Missing days are closed. */
    val week: Map<DayOfWeek, String>,
    /** The library's current notices for the branch (in Polish), e.g. one-off closures. */
    val notices: List<String>,
    /** The library's page with these hours. */
    val pageUrl: String = "https://biblioteka.wroc.pl/filie/filia-nr-${code.trimStart('0')}/",
    /** Where the hours come from, shown under them. */
    val source: String = "biblioteka.wroc.pl",
    /** A weekday that is open only on listed dates (Trzebnica's Saturdays). */
    val listedDays: ListedDays? = null,
) {
    /** Hours for [date], or "closed" (also when a notice says the branch is closed that day). */
    fun hoursOn(date: LocalDate): String {
        if (closedByNotice(date)) return CLOSED
        listedDays?.takeIf { it.day == date.dayOfWeek }?.let { listed ->
            if (date in listed.dates) return listed.hours
            // Past the end of the list we can't tell; the week table says "selected Saturdays".
            if (!date.isAfter(listed.dates.max())) return CLOSED
        }
        return week[date.dayOfWeek] ?: CLOSED
    }

    fun isClosedOn(date: LocalDate): Boolean = hoursOn(date) == CLOSED

    /** True when a notice says e.g. "16 grudnia (środa) biblioteka będzie nieczynna". */
    fun closedByNotice(date: LocalDate): Boolean {
        val day = Regex("""(?<!\d)${date.dayOfMonth}\s+${BranchHoursParser.monthGenitive(date.month)}(?![a-ząćęłńóśźż])""", RegexOption.IGNORE_CASE)
        return notices.flatMap { it.split('.') }.any { sentence ->
            day.containsMatchIn(sentence) && sentence.contains("nieczynn", ignoreCase = true)
        }
    }

    companion object {
        const val CLOSED = "closed"
    }
}

/** A weekday a library opens only on the listed [dates], with [hours] on those days. */
data class ListedDays(val day: DayOfWeek, val hours: String, val dates: Set<LocalDate>)

/**
 * Opening hours of the Trzebnica library (Miejska i Gminna Biblioteka Publiczna, ul. Henryka
 * Pobożnego 12a), as published by its operator GCKiS on 2026-12-05: weekly hours on
 * https://gckis.trzebnica.pl/53/kontakt.html, open Saturdays as an image on the hours page. The
 * site has no machine-readable feed, so these are copied here; update them when the list changes.
 */
object TrzebnicaHours {
    const val PAGE_URL = "https://gckis.trzebnica.pl/297/godziny-pracy-biblioteki.html"

    val HOURS = BranchHours(
        code = "TRZ",
        title = Library.TRZEBNICA.shortName,
        week = mapOf(
            DayOfWeek.MONDAY to "9–16",
            DayOfWeek.TUESDAY to "11–18",
            DayOfWeek.WEDNESDAY to BranchHours.CLOSED,
            DayOfWeek.THURSDAY to "11–18",
            DayOfWeek.FRIDAY to "9–16",
            DayOfWeek.SATURDAY to "9–13 (selected Saturdays)",
        ),
        notices = emptyList(),
        pageUrl = PAGE_URL,
        source = "gckis.trzebnica.pl",
        listedDays = ListedDays(
            DayOfWeek.SATURDAY,
            "9–13",
            listOf(
                "2026-09-05", "2026-09-19", "2026-09-26", "2026-10-03", "2026-10-17", "2026-10-24",
                "2026-11-07", "2026-11-21", "2026-11-28", "2026-12-05", "2026-12-12",
            ).map(LocalDate::parse).toSet(),
        ),
    )
}

/** Reads the branch list page https://biblioteka.wroc.pl/filie/ (one `div.branch-item` per branch). */
object BranchHoursParser {
    private val BRANCH_NUMBER = Regex("""Filia\s+nr\s+(\d+)""", RegexOption.IGNORE_CASE)
    private const val ALERT_SUMMARY = "Zobacz alert"

    private val DAYS = listOf(
        "pon" to DayOfWeek.MONDAY,
        "wt" to DayOfWeek.TUESDAY,
        "śr" to DayOfWeek.WEDNESDAY,
        "sr" to DayOfWeek.WEDNESDAY,
        "czw" to DayOfWeek.THURSDAY,
        "pi" to DayOfWeek.FRIDAY,
        "sob" to DayOfWeek.SATURDAY,
        "niedz" to DayOfWeek.SUNDAY,
    )

    private val MONTHS = mapOf(
        Month.JANUARY to "stycznia", Month.FEBRUARY to "lutego", Month.MARCH to "marca",
        Month.APRIL to "kwietnia", Month.MAY to "maja", Month.JUNE to "czerwca",
        Month.JULY to "lipca", Month.AUGUST to "sierpnia", Month.SEPTEMBER to "września",
        Month.OCTOBER to "października", Month.NOVEMBER to "listopada", Month.DECEMBER to "grudnia",
    )

    fun monthGenitive(month: Month): String = MONTHS.getValue(month)

    fun parse(html: String): Map<String, BranchHours> {
        val doc = Jsoup.parse(html)
        return doc.select("div.branch-item").mapNotNull { item ->
            val title = item.selectFirst(".js-branch-title")?.text()?.trim() ?: return@mapNotNull null
            val code = BRANCH_NUMBER.find(title)?.groupValues?.get(1)?.padStart(2, '0') ?: return@mapNotNull null
            val week = item.select("table.opening-hours tr").mapNotNull { row ->
                val day = dayOf(row.selectFirst("th")?.text().orEmpty()) ?: return@mapNotNull null
                val hours = row.selectFirst("td")?.text()?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                day to translate(hours)
            }.toMap()
            if (week.isEmpty()) return@mapNotNull null
            val notices = item.select(".branch-item__dropdown-content .branch-item__alert")
                .map { it.text().trim() }
                .filter { it.isNotEmpty() && !it.contains(ALERT_SUMMARY, ignoreCase = true) }
                .distinct()
            BranchHours(code, BRANCH_NUMBER.find(title)!!.value, week, notices)
        }.associateBy { it.code }
    }

    private fun dayOf(label: String): DayOfWeek? {
        val l = label.trim().lowercase()
        if (l.isEmpty()) return null
        return DAYS.firstOrNull { l.startsWith(it.first) }?.second
    }

    /** "12 - 19, przerwa 15-15:20 (1 i 3 sobota w miesiącu)" becomes "12–19, break 15–15:20 (1st & 3rd Saturday of the month)". */
    internal fun translate(raw: String): String {
        if (raw.contains("nieczynn", ignoreCase = true)) return BranchHours.CLOSED
        return raw
            .replace(Regex("""(\d)\s*-\s*(\d)"""), "$1–$2")
            .replace(Regex("""przerwa""", RegexOption.IGNORE_CASE), "break")
            .replace(Regex("""\(?\s*1\s*i\s*3\s*sobota\s+w\s+miesiącu\s*\)?""", RegexOption.IGNORE_CASE), "(1st & 3rd Saturday of the month)")
            .replace(Regex("""\s*,\s*\("""), " (")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }
}

/**
 * Opening hours of all Wrocław branches, downloaded from the library website at most every
 * [MAX_AGE_MS] and kept on the phone, so they also show offline.
 */
class BranchHoursRepository(context: Context) {
    private val file = File(context.filesDir, "branch_hours.json")

    /** The saved hours, however old; empty before the first download. */
    fun cached(): Map<String, BranchHours> = read()?.second.orEmpty()

    fun isStale(): Boolean = read()?.let { System.currentTimeMillis() - it.first > MAX_AGE_MS } ?: true

    /** Downloads and saves the current hours. Blocking; throws [LibraryException] on failure. */
    fun refresh(): Map<String, BranchHours> {
        val res = Http.request(URL, headers = mapOf("Accept" to "text/html"))
        if (res.code != 200) throw LibraryException("Could not load opening hours (HTTP ${res.code}).")
        val hours = BranchHoursParser.parse(res.body)
        if (hours.isEmpty()) throw LibraryException("No opening hours found on the library website.")
        write(System.currentTimeMillis(), hours)
        return hours
    }

    private fun read(): Pair<Long, Map<String, BranchHours>>? = try {
        val root = JSONObject(file.readText())
        val branches = root.getJSONArray("branches")
        root.getLong("fetchedAt") to (0 until branches.length()).map { i ->
            val o = branches.getJSONObject(i)
            val week = o.getJSONObject("week")
            val notices = o.getJSONArray("notices")
            BranchHours(
                code = o.getString("code"),
                title = o.getString("title"),
                week = week.keys().asSequence().associate { DayOfWeek.valueOf(it) to week.getString(it) },
                notices = (0 until notices.length()).map(notices::getString),
            )
        }.associateBy { it.code }
    } catch (e: Exception) {
        null
    }

    private fun write(fetchedAt: Long, hours: Map<String, BranchHours>) {
        val branches = JSONArray()
        hours.values.forEach { b ->
            branches.put(
                JSONObject()
                    .put("code", b.code)
                    .put("title", b.title)
                    .put("week", JSONObject().also { w -> b.week.forEach { (d, h) -> w.put(d.name, h) } })
                    .put("notices", JSONArray(b.notices)),
            )
        }
        file.writeText(JSONObject().put("fetchedAt", fetchedAt).put("branches", branches).toString())
    }

    companion object {
        const val URL = "https://biblioteka.wroc.pl/filie/"
        private const val MAX_AGE_MS = 12 * 60 * 60 * 1000L
    }
}

package com.fwisn.onelibrary.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class Loan(
    val title: String,
    val author: String?,
    val dueDate: LocalDate?,
    val loanDate: LocalDate?,
    val returnDate: LocalDate?,
    val status: String?,
    val location: String?,
    val callNumber: String?,
    val renewable: Boolean?,
    /** Every primitive field the server sent, for the details view. */
    val raw: List<Pair<String, String>>,
    /** What the library needs to renew this loan; null when it cannot be renewed from the app. */
    val renewId: String? = null,
    /** Google Maps link to [location]. */
    val mapUrl: String? = null,
)

enum class RenewOutcome { RENEWED, PENDING, REFUSED }

data class RenewResult(
    val outcome: RenewOutcome,
    val newDueDate: LocalDate? = null,
    /** The library's own explanation, mostly for refusals. */
    val message: String? = null,
)

data class LoansPage(val loans: List<Loan>, val totalCount: Int?)

open class LibraryException(message: String, val sessionExpired: Boolean = false) : Exception(message)

/** The server could not be reached; says nothing about the session. */
class NetworkException(message: String) : LibraryException(message)

/**
 * Parses the reply of GET /primaws/rest/priv/myaccount/loans.
 *
 * The expected shape is {"status":"ok","data":{"loans":{"loan":[{...}]},"totalCount":n}},
 * but field names are looked up leniently because the format is undocumented.
 */
object LoansParser {

    fun parse(body: String): LoansPage {
        val root = JSONObject(body)
        if (root.optString("status").equals("failed", ignoreCase = true)) {
            val text = root.optStringOrNull("reply-text") ?: "The library server refused the request."
            // A guest or stale token gets "The patron ID is invalid".
            val expired = text.contains("patron", ignoreCase = true)
            throw LibraryException(text, sessionExpired = expired)
        }
        val data = root.optJSONObject("data") ?: root
        val items = findLoanArray(data) ?: JSONArray()
        val loans = (0 until items.length()).mapNotNull { items.optJSONObject(it)?.let(::parseLoan) }
        return LoansPage(loans, findTotal(data))
    }

    private fun findLoanArray(data: JSONObject): JSONArray? {
        val loans = data.opt("loans")
        when (loans) {
            is JSONArray -> return loans
            is JSONObject -> when (val loan = loans.opt("loan")) {
                is JSONArray -> return loan
                is JSONObject -> return JSONArray().put(loan)
            }
        }
        return searchArrayWithTitles(data, depth = 0)
    }

    private fun searchArrayWithTitles(node: Any?, depth: Int): JSONArray? {
        if (depth > 5) return null
        when (node) {
            is JSONArray -> {
                val first = node.optJSONObject(0)
                if (first != null && first.keys().asSequence().any { it.equals("title", true) }) return node
                for (i in 0 until node.length()) searchArrayWithTitles(node.opt(i), depth + 1)?.let { return it }
            }
            is JSONObject -> for (key in node.keys()) {
                searchArrayWithTitles(node.opt(key), depth + 1)?.let { return it }
            }
        }
        return null
    }

    private fun findTotal(node: JSONObject, depth: Int = 0): Int? {
        if (depth > 3) return null
        for (key in node.keys()) {
            if (key.contains("total", ignoreCase = true)) {
                node.opt(key).toString().toIntOrNull()?.let { return it }
            }
        }
        for (key in node.keys()) {
            (node.opt(key) as? JSONObject)?.let { findTotal(it, depth + 1) }?.let { return it }
        }
        return null
    }

    internal fun parseLoan(o: JSONObject): Loan {
        val raw = o.keys().asSequence().sorted().mapNotNull { k ->
            val v = o.opt(k)
            if (v == null || v == JSONObject.NULL) null else k to v.toString()
        }.filter { it.second.isNotBlank() }.toList()
        val map = raw.associate { it.first.lowercase() to it.second }
        fun field(vararg keys: String) = keys.firstNotNullOfOrNull { map[it.lowercase()] }

        val location = listOfNotNull(
            field("mainlocationname", "libraryname", "location", "ilsinstitutionname"),
            field("secondarylocationname"),
        ).distinct().joinToString(" · ").ifBlank { null }

        return Loan(
            title = field("title", "itemtitle", "item_title")?.let(::shortTitle) ?: "(untitled)",
            author = field("author", "creator"),
            dueDate = parseDate(field("duedate", "due_date")),
            loanDate = parseDate(field("loandate", "loan_date")),
            returnDate = parseDate(field("returndate", "return_date", "returneddate")),
            status = field("loanstatus", "status"),
            location = location,
            callNumber = field("callnumber", "call_number"),
            renewable = field("renew", "renewable", "isrenewable")?.let {
                it.equals("Y", true) || it.equals("true", true)
            },
            raw = raw,
            renewId = field("loanid"),
            mapUrl = listOf("mainlocationname", "secondarylocationname", "libraryname", "location")
                .firstNotNullOfOrNull { LibraryMaps.wroclawBranch(field(it)) },
        )
    }

    /**
     * Parses the reply of POST /primaws/rest/priv/myaccount/renew_loans: the renewed loan, with
     * `renewed` = Y (done), P (waiting for staff approval) or N (refused, reasons in `renewstatuses`).
     */
    fun parseRenew(body: String): RenewResult {
        val root = JSONObject(body)
        if (root.optString("status").equals("failed", ignoreCase = true)) {
            val text = root.optStringOrNull("reply-text") ?: "The library refused the renewal."
            throw LibraryException(text, sessionExpired = text.contains("patron", ignoreCase = true))
        }
        val data = root.optJSONObject("data") ?: root
        val loan = findLoanArray(data)?.optJSONObject(0)
            ?: throw LibraryException("Unexpected reply to the renewal.")
        val reasons = when (val statuses = loan.optJSONObject("renewstatuses")?.opt("renewstatus")) {
            is JSONArray -> (0 until statuses.length()).mapNotNull { statusText(statuses.opt(it)) }
            null -> emptyList()
            else -> listOfNotNull(statusText(statuses))
        }
        return RenewResult(
            outcome = when (loan.optString("renewed").uppercase()) {
                "Y" -> RenewOutcome.RENEWED
                "P" -> RenewOutcome.PENDING
                else -> RenewOutcome.REFUSED
            },
            newDueDate = parseDate(loan.optStringOrNull("duedate")),
            message = reasons.joinToString("; ").ifBlank { null } ?: loan.optStringOrNull("loanstatus"),
        )
    }

    private fun statusText(v: Any?): String? = when (v) {
        is String -> v
        is JSONObject -> v.optStringOrNull("value") ?: v.optStringOrNull("desc") ?: v.optStringOrNull("code")
        else -> null
    }?.trim()?.takeIf { it.isNotEmpty() }

    /** "Pierwszy śnieg / Jo Nesbø ; przeł. Iwona Zimnicka. (1)" becomes "Pierwszy śnieg". */
    fun shortTitle(full: String): String =
        full.substringBefore(" / ").trim().trimEnd(' ', '/', ':', ';', '.').ifEmpty { full.trim() }

    private val datePatterns = listOf("yyyyMMdd", "yyyy-MM-dd", "dd/MM/yyyy", "dd.MM.yyyy", "dd-MM-yyyy")
        .map { DateTimeFormatter.ofPattern(it) }

    internal fun parseDate(value: String?): LocalDate? {
        val v = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val candidates = listOf(v, v.take(10), v.substringBefore(' '), v.substringBefore('T'))
        for (c in candidates) for (f in datePatterns) {
            try {
                return LocalDate.parse(c, f)
            } catch (_: Exception) {
            }
        }
        return null
    }
}

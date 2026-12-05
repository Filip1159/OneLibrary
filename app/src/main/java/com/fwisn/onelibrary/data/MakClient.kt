package com.fwisn.onelibrary.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

/**
 * Client for SzukamKsiążki.pl, the shared catalogue of MAK+ libraries (used by the Trzebnica library).
 * There is no API: the site is server-rendered HTML behind a Spring Security form login.
 *
 *  1. GET  any page                → JSESSIONID cookie + CSRF token (<meta name="_csrf">)
 *  2. POST /SkNewWeb/form_login     (_csrf, logowanie_login, logowanie_haslo)
 *  3. GET  /SkNewWeb/account        → 200 with the loans when logged in, a redirect when not
 *  4. GET  /SkNewWeb/history?szukaj=&offset=0&max=N → HTML fragment with the loan history
 *
 * The session token is the cookie header ("JSESSIONID=...; ...").
 */
class MakClient(
    private val libraryId: String = "523002892",
    /** The library's MAK+ instance id, sent by the site's own search form. */
    private val authorizeId: String = "1349",
) : LibraryBackend {

    companion object {
        /** szukamksiążki.pl in punycode. */
        const val BASE_URL = "https://xn--szukamksiki-4kb16m.pl/SkNewWeb"
        private const val HISTORY_MAX = 1000
        private val CSRF = Regex("""name="_csrf"\s+(?:content|value)="([^"]+)"""")
        private val HEADERS = mapOf("Accept" to "text/html,application/xhtml+xml")
        private const val SEARCH_PAGE_SIZE = 20

        /** Document types ("sekcja") the site's form searches by default; without any, nothing is found. */
        private val SECTIONS = listOf("k", "b", "f", "w", "d", "s", "i", "g", "n", "e", "m")
    }

    override val pageSize: Int = Int.MAX_VALUE

    override fun login(username: String, password: String): String {
        val jar = mutableMapOf<String, String>()
        val start = Http.request("$BASE_URL/bstart/$libraryId", headers = HEADERS, cookies = jar)
        val csrf = CSRF.find(start.body)?.groupValues?.get(1)
            ?: throw LibraryException("Could not open the SzukamKsiążki.pl login form (HTTP ${start.code}).")

        Http.request(
            "$BASE_URL/form_login",
            method = "POST",
            headers = HEADERS + ("Referer" to "$BASE_URL/bstart/$libraryId"),
            form = mapOf("_csrf" to csrf, "logowanie_login" to username, "logowanie_haslo" to password),
            cookies = jar,
        )
        // The login reply redirects to the start page whether or not it worked; the account page tells.
        val account = Http.request("$BASE_URL/account", headers = HEADERS, cookies = jar)
        if (account.code != 200) {
            throw LibraryException("Login failed. Check your SzukamKsiążki.pl login and password.")
        }
        return cookieHeader(jar)
    }

    override fun loans(token: String, type: LoanType, offset: Int): LoansPage {
        val jar = parseCookieHeader(token)
        val url = when (type) {
            LoanType.ACTIVE -> "$BASE_URL/account"
            LoanType.HISTORY -> "$BASE_URL/history?szukaj=&offset=0&max=$HISTORY_MAX"
        }
        val res = Http.request(url, headers = HEADERS, cookies = jar)
        if (res.isRedirect || res.code == 401 || res.code == 403) {
            throw LibraryException("Your session has expired. Please log in again.", sessionExpired = true)
        }
        if (res.code != 200) throw LibraryException("Library server error (HTTP ${res.code}).")

        val doc = Jsoup.parse(res.body, url)
        val root = when (type) {
            LoanType.ACTIVE -> doc.getElementById("wypozyczone")
                ?: throw LibraryException("Could not find the loans on the account page.")
            LoanType.HISTORY -> doc
        }
        val loans = MakParser.parseItems(root)
        return LoansPage(loans, totalCount = loans.size)
    }

    /**
     * The catalogue has separate title and author fields and no "any field" search, so one phrase
     * becomes several searches, most specific first, merged without duplicates:
     * for 2-3 words each word as author with the rest as title ("lalka prus"), then the whole
     * phrase as title, then as author.
     */
    override suspend fun search(query: String, page: Int): SearchPage = coroutineScope {
        val phrase = query.trim().replace(Regex("\\s+"), " ")
        val words = phrase.split(' ')
        val subQueries = buildList {
            if (words.size in 2..3) {
                words.indices.forEach { i ->
                    add(listOf("autor" to words[i], "tytul" to words.filterIndexed { j, _ -> j != i }.joinToString(" ")))
                }
            }
            add(listOf("tytul" to phrase))
            add(listOf("autor" to phrase))
        }
        val pages = subQueries.map { params ->
            async(Dispatchers.IO) { searchOnce(params, page) }
        }.awaitAll()

        val merged = LinkedHashMap<String, SearchResult>()
        pages.forEach { (results, _) -> results.forEach { merged.putIfAbsent(it.id, it) } }
        val totals = pages.map { it.second }
        val nonEmpty = totals.filter { it > 0 }
        SearchPage(
            results = merged.values.toList(),
            // With several non-empty sub-searches the union size is unknown; the largest is a lower bound.
            total = totals.maxOrNull() ?: 0,
            totalIsExact = nonEmpty.size <= 1,
            hasMore = totals.any { it > (page + 1) * SEARCH_PAGE_SIZE },
        )
    }

    private fun searchOnce(params: List<Pair<String, String>>, page: Int): Pair<List<SearchResult>, Int> {
        val query = params + listOf(
            "id_biblioteka" to libraryId,
            "id_authorize" to authorizeId,
            "order" to "accuracy",
            "offset" to (page * SEARCH_PAGE_SIZE).toString(),
            "max" to SEARCH_PAGE_SIZE.toString(),
        ) + SECTIONS.map { "sekcja" to it }
        val url = "$BASE_URL/search?" + Http.encodePairs(query)
        val res = Http.request(url, headers = HEADERS)
        if (res.code != 200) throw LibraryException("Trzebnica search failed (HTTP ${res.code}).")
        val doc = Jsoup.parse(res.body, url)
        return MakParser.parseSearch(doc) to MakParser.searchTotal(doc)
    }

    /**
     * Same call as the account page's "przedłuż" button: POST /extension with the loan and library
     * ids and the page's CSRF token in an X-CSRF-TOKEN header. The JSON reply holds either
     * `extendedTo` (the new due date) or `error`.
     */
    override fun renew(token: String, loan: Loan): RenewResult {
        val (loanId, loanLibrary) = loan.renewId?.split(',')?.takeIf { it.size == 2 }
            ?: throw LibraryException("This loan cannot be renewed from the app.")
        val jar = parseCookieHeader(token)
        val account = Http.request("$BASE_URL/account", headers = HEADERS, cookies = jar)
        if (account.isRedirect || account.code == 401 || account.code == 403) {
            throw LibraryException("Your session has expired. Please log in again.", sessionExpired = true)
        }
        val csrf = CSRF.find(account.body)?.groupValues?.get(1)
            ?: throw LibraryException("Could not open the account page (HTTP ${account.code}).")

        val res = Http.request(
            "$BASE_URL/extension",
            method = "POST",
            headers = mapOf(
                "Accept" to "application/json, text/javascript, */*; q=0.01",
                "X-Requested-With" to "XMLHttpRequest",
                "X-CSRF-TOKEN" to csrf,
                "Referer" to "$BASE_URL/account",
            ),
            form = mapOf("wypozyczenieId" to loanId, "idBiblioteka" to loanLibrary),
            cookies = jar,
        )
        // Spring answers a lost session or a stale CSRF token with a redirect or 403.
        if (res.isRedirect || res.code == 401 || res.code == 403) {
            throw LibraryException("Your session has expired. Please log in again.", sessionExpired = true)
        }
        if (res.code != 200) throw LibraryException("Library server error (HTTP ${res.code}).")
        return MakParser.parseRenew(res.body)
    }

    override fun logout(token: String) {
        try {
            Http.request("$BASE_URL/logout", headers = HEADERS, cookies = parseCookieHeader(token))
        } catch (e: Exception) {
            // Best effort.
        }
    }

    private fun cookieHeader(jar: Map<String, String>) = jar.entries.joinToString("; ") { "${it.key}=${it.value}" }

    private fun parseCookieHeader(header: String): MutableMap<String, String> =
        header.split(';').mapNotNull { part ->
            val i = part.indexOf('=')
            if (i <= 0) null else part.substring(0, i).trim() to part.substring(i + 1).trim()
        }.toMap(mutableMapOf())
}

/** Reads loan items out of the account page and the history fragment. */
object MakParser {

    private val KNOWN_ROLES = ROLE_WORDS
    private val RENEW_CALL = Regex("""przedluz\(\s*'?(-?\d+)'?\s*,\s*'?(-?\d+)'?\s*\)""")

    fun parseRenew(body: String): RenewResult {
        val json = try {
            org.json.JSONObject(body.trim())
        } catch (e: Exception) {
            throw LibraryException("Unexpected reply to the renewal.")
        }
        json.optStringOrNull("error")?.let { return RenewResult(RenewOutcome.REFUSED, message = it.trim()) }
        val extendedTo = json.optStringOrNull("extendedTo")
            ?: throw LibraryException("Unexpected reply to the renewal.")
        return RenewResult(RenewOutcome.RENEWED, newDueDate = LoansParser.parseDate(extendedTo.trim().take(10)))
    }

    /** Each item is a `div.row` holding the description column and a `div.col-4.pl-0` column with dates. */
    fun parseItems(root: Element): List<Loan> = root.select("div.col-4.pl-0").mapNotNull { info ->
        val item = info.parent() ?: return@mapNotNull null
        parseItem(item, info)
    }

    private fun parseItem(item: Element, info: Element): Loan? {
        val title = item.selectFirst("p.h4")?.text()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val authorsRaw = item.selectFirst("p.h5")?.text()?.trim().orEmpty()
        val description = item.selectFirst("p.h6")?.text()?.trim().orEmpty()

        // First row: labels ("wypożyczone:", "do zwrotu:" / "zwrócone:"), second row: dates.
        val rows = info.select("div.row")
        val labels = rows.getOrNull(0)?.children()?.map { it.text().trim().trimEnd(':').lowercase() }.orEmpty()
        val values = rows.getOrNull(1)?.children()?.map { it.text().trim() }.orEmpty()
        val dates = labels.zip(values).toMap()
        fun date(vararg keys: String) = keys.firstNotNullOfOrNull { dates[it] }?.let(LoansParser::parseDate)

        val libraryP = info.selectFirst("p")
        val libraryName = libraryP?.ownText()?.trim()?.takeIf { it.isNotEmpty() }
        val libraryAddress = libraryP?.select("small")?.eachText()?.joinToString(", ").orEmpty()
        val renewButton = item.select("button").firstOrNull { it.text().trim().equals("przedłuż", ignoreCase = true) }
        val renewable = renewButton != null
        // onclick="przedluz(-123,77)": the loan id and the library id the renew call needs.
        val renewId = renewButton?.attr("onclick")?.let { RENEW_CALL.find(it) }
            ?.let { "${it.groupValues[1]},${it.groupValues[2]}" }

        val raw = buildList {
            add("Tytuł" to title)
            if (authorsRaw.isNotEmpty()) add("Autorzy" to authorsRaw)
            if (description.isNotEmpty()) add("Opis" to description)
            labels.zip(values).forEach { (l, v) -> add(l to v) }
            libraryName?.let { add("Biblioteka" to listOf(shortLibraryName(it), libraryAddress).filter(String::isNotEmpty).joinToString(", ")) }
            add("Można przedłużyć" to if (renewable) "tak" else "nie")
            item.selectFirst("p.h4 a")?.absUrl("href")?.takeIf { it.isNotEmpty() }?.let { add("Rekord" to it) }
        }

        return Loan(
            title = LoansParser.shortTitle(title),
            author = cleanAuthors(authorsRaw),
            dueDate = date("do zwrotu"),
            loanDate = date("wypożyczone", "wypożyczono"),
            returnDate = date("zwrócone", "zwrócono"),
            status = null,
            location = libraryName?.let(::shortLibraryName),
            callNumber = null,
            renewable = renewable,
            raw = raw,
            renewId = renewId,
            mapUrl = libraryName?.let { LibraryMaps.search(listOf(it, libraryAddress).filter(String::isNotEmpty).joinToString(", ")) },
        )
    }

    /** "Miejska i Gminna Biblioteka Publiczna w Trzebnicy" is shown as just "Trzebnica". */
    fun shortLibraryName(name: String): String =
        if (name.contains("Trzebnic", ignoreCase = true)) Library.TRZEBNICA.shortName else name

    private val TYPE_ICONS = mapOf("ski-ksi" to "Book", "ski-aud" to "Audiobook", "ski-fil" to "Film")
    private val COUNTS = Regex("(\\d+)\\s*z\\s*(\\d+)")

    fun searchTotal(doc: Document): Int =
        Regex("Znaleziono:\\s*(\\d+)").find(doc.text())?.groupValues?.get(1)?.toIntOrNull() ?: 0

    /** Each hit is a title link to /record/{library}/{id} inside a `div.col.pl-0` description column. */
    fun parseSearch(doc: Document): List<SearchResult> = doc.select("p.h4 a[href*=/record/]").mapNotNull { link ->
        val column = link.parents().firstOrNull { it.hasClass("col") && it.hasClass("pl-0") } ?: return@mapNotNull null
        val url = link.absUrl("href")
        val id = url.substringAfterLast('/').substringBefore('?')
        val title = link.text().trim().ifEmpty { return@mapNotNull null }
        val year = column.select("p.h6").map { it.text() }.firstOrNull { it.startsWith("Rok wydania") }
            ?.substringAfter(':')?.let { Regex("\\d{4}").find(it)?.value ?: it.trim().trim('[', ']', '.') }
        val type = column.select("span[class^=ski-]").firstNotNullOfOrNull { span ->
            span.classNames().firstNotNullOfOrNull { TYPE_ICONS[it] }
        }

        // Per-library rows sit in a collapsed block "#biblioteki_{id}" right after the hit.
        val holdings = doc.getElementById("biblioteki_$id")?.select("p.adres-bib")?.mapNotNull { p ->
            val name = p.selectFirst("a")?.text()?.trim() ?: return@mapNotNull null
            val address = p.select("small").eachText().joinToString(", ").trim()
            val row = p.parents().firstOrNull { it.hasClass("row") && it.select("div.col-2").isNotEmpty() }
            val counts = row?.let { r -> COUNTS.find(r.select("div.col-2").text()) }
            Holding(
                location = shortLibraryName(name),
                available = counts?.let { it.groupValues[1].toInt() > 0 },
                detail = null,
                mapUrl = LibraryMaps.search(listOf(name, address).filter(String::isNotEmpty).joinToString(", ")),
            )
        }.orEmpty()

        // Summary for the whole hit ("dostępne" / "0 z 1") inside the description column.
        val summary = column.select("div.col-2").firstNotNullOfOrNull { COUNTS.find(it.text()) }
        val available = summary?.groupValues?.get(1)?.toInt()
        val availability = when {
            available != null -> if (available > 0) Availability.AVAILABLE else Availability.UNAVAILABLE
            else -> availabilityOf(holdings)
        }
        SearchResult(
            id = id,
            title = LoansParser.shortTitle(title),
            author = column.selectFirst("p.h5")?.text()?.let(::cleanAuthors),
            year = year,
            type = type,
            availability = availability,
            availabilityText = null,
            holdings = holdings,
            url = url,
            // The cover sits in the column before the description; a missing one loads as an empty image.
            coverUrls = listOfNotNull(
                column.previousElementSiblings().firstNotNullOfOrNull { it.selectFirst("img.img-cover") }
                    ?.absUrl("src")?.takeIf { it.startsWith("https://") },
            ),
        )
    }

    /**
     * "Hjorth, Michael (1963- ). , Rosenfeldt, Hans (1964- ). Autor , Muszalski, Maciej Tłumaczenie"
     * becomes "Hjorth, Michael; Rosenfeldt, Hans" (authors only, no dates or translators).
     */
    internal fun cleanAuthors(raw: String): String? {
        if (raw.isBlank()) return null
        val people = raw.replace(Regex("\\s+"), " ").split(Regex("\\s+,\\s+")).mapNotNull { part ->
            var name = part.replace(Regex("\\([^)]*\\)"), " ").replace(Regex("\\s+"), " ").trim().trim('.', ',', ' ')
            var role: String? = null
            for (r in KNOWN_ROLES) {
                if (name.endsWith(" $r", ignoreCase = true)) {
                    role = r
                    name = name.dropLast(r.length).trim().trim('.', ',', ' ')
                    break
                }
            }
            if (name.isEmpty()) null else name to role
        }
        val authors = people.filter { it.second == null || it.second == "Autor" }.ifEmpty { people }
        return authors.joinToString("; ") { it.first }.ifEmpty { null }
    }
}

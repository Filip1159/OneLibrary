package com.fwisn.onelibrary.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Client for the (undocumented) REST API that the Primo VE web client of
 * Miejska Biblioteka Publiczna we Wrocławiu uses in the browser.
 *
 * Flow found by reading the Primo front-end bundle:
 *  1. POST /primaws/suprimaLogin (form-encoded) with the "Alma" authentication profile
 *     returns JSON with `jwtData`, the patron's JWT.
 *  2. GET  /primaws/rest/priv/myaccount/loans?type=active|history with
 *     `Authorization: Bearer <jwt>` returns the patron's loans.
 *
 * The session token is the JWT.
 */
class PrimoClient : LibraryBackend {

    companion object {
        const val BASE_URL = "https://omnis-mbpwr.primo.exlibrisgroup.com"
        const val INSTITUTION = "48OMNIS_MBP"
        const val VIEW = "48OMNIS_MBP:MBP"
        const val AUTH_PROFILE = "Alma"
        const val LANG = "pl"
        val LOGIN_PAGE_URL = "$BASE_URL/discovery/login?vid=${Http.enc(VIEW)}&lang=$LANG"
        private val JSON_HEADERS = mapOf("Accept" to "application/json, text/plain, */*")
    }

    override val pageSize: Int = 50

    private val searchPageSize = 20

    @Volatile
    private var guestJwt: String? = null

    /** Logs in with library card number (or username) and password; returns the JWT. */
    override fun login(username: String, password: String): String {
        val res = Http.request(
            "$BASE_URL/primaws/suprimaLogin",
            method = "POST",
            headers = JSON_HEADERS,
            form = mapOf(
                "authenticationProfile" to AUTH_PROFILE,
                "username" to username,
                "password" to password,
                "institution" to INSTITUTION,
                "view" to VIEW,
                "targetUrl" to "$BASE_URL/discovery/search?vid=${Http.enc(VIEW)}&lang=$LANG",
            ),
        )
        if (res.isRedirect || res.code == 401 || res.code == 403 || res.code >= 500) {
            // A wrong card number or password makes the server redirect to /primaws/500.jsp.
            throw LibraryException("Login failed. Check your card number and password.")
        }
        val token = extractJwt(res.body)
            ?: throw LibraryException("Unexpected login response (HTTP ${res.code}): ${res.body.take(200)}")
        val info = Jwt.decode(token)
        if (info == null || !info.isPatron) {
            throw LibraryException("Login failed: the server returned a guest session.")
        }
        return token
    }

    override fun loans(token: String, type: LoanType, offset: Int): LoansPage {
        val apiType = if (type == LoanType.ACTIVE) "active" else "history"
        val res = Http.request(
            "$BASE_URL/primaws/rest/priv/myaccount/loans?bulk=$pageSize&lang=$LANG&offset=$offset&type=$apiType",
            headers = JSON_HEADERS + ("Authorization" to "Bearer $token"),
        )
        if (res.code == 401 || res.code == 403) {
            throw LibraryException("Your session has expired. Please log in again.", sessionExpired = true)
        }
        if (res.code !in 200..299) throw LibraryException("Library server error (HTTP ${res.code}).")
        return try {
            LoansParser.parse(res.body)
        } catch (e: LibraryException) {
            throw e
        } catch (e: Exception) {
            throw LibraryException("Could not read the loans list: ${e.message}")
        }
    }

    /** Same call as the website's "Renew" button: POST renew_loans with {"id": loanid}. */
    override fun renew(token: String, loan: Loan): RenewResult {
        val id = loan.renewId ?: throw LibraryException("This loan cannot be renewed from the app.")
        val res = Http.request(
            "$BASE_URL/primaws/rest/priv/myaccount/renew_loans",
            method = "POST",
            headers = JSON_HEADERS + ("Authorization" to "Bearer $token"),
            jsonBody = JSONObject().put("id", id).toString(),
        )
        if (res.code == 401 || res.code == 403) {
            throw LibraryException("Your session has expired. Please log in again.", sessionExpired = true)
        }
        if (res.code !in 200..299) throw LibraryException("Library server error (HTTP ${res.code}).")
        return try {
            LoansParser.parseRenew(res.body)
        } catch (e: LibraryException) {
            throw e
        } catch (e: Exception) {
            throw LibraryException("Could not read the library's answer: ${e.message}")
        }
    }

    override fun isTokenFresh(token: String): Boolean =
        Jwt.decode(token)?.let { it.isPatron && !it.isExpired() } ?: false

    override fun displayName(token: String): String? = Jwt.decode(token)?.let { it.displayName ?: it.userName }

    override suspend fun search(query: String, page: Int): SearchPage = withContext(Dispatchers.IO) {
        // Commas separate the parts of Primo's q parameter (field,operator,value).
        val phrase = query.replace(Regex("[,;]"), " ").trim()
        val url = "$BASE_URL/primaws/rest/pub/pnxs?blendFacetsSeparately=false&disableCache=false&getMore=0" +
            "&inst=$INSTITUTION&lang=$LANG&limit=$searchPageSize&newspapersActive=false&newspapersSearch=false" +
            "&offset=${page * searchPageSize}&pcAvailability=false&q=${Http.enc("any,contains,$phrase")}" +
            "&qExclude=&qInclude=&rapido=false&refEntryActive=false&rtaLinks=true&scope=MyInstitution" +
            "&skipDelivery=N&sort=rank&tab=LibraryCatalog&vid=${Http.enc(VIEW)}"
        var res = Http.request(url, headers = JSON_HEADERS + ("Authorization" to "Bearer ${guestToken()}"))
        if (res.code == 401 || res.code == 403) {
            guestJwt = null
            res = Http.request(url, headers = JSON_HEADERS + ("Authorization" to "Bearer ${guestToken()}"))
        }
        if (res.code != 200) throw LibraryException("Search failed (HTTP ${res.code}).")
        val parsed = try {
            PrimoSearchParser.parse(res.body, page, searchPageSize)
        } catch (e: Exception) {
            throw LibraryException("Could not read the search results: ${e.message}")
        }
        parsed.copy(results = Covers.withGoogleCovers(parsed.results, googleCovers(parsed.results)))
    }

    /** One Google Books request for the whole page; covers are optional, so any failure means none. */
    private fun googleCovers(results: List<SearchResult>): Map<String, String> {
        val isbns = results.flatMap { it.isbns }.distinct()
        if (isbns.isEmpty()) return emptyMap()
        return try {
            val res = Http.request(Covers.googleLookupUrl(isbns))
            if (res.code == 200) Covers.parseGoogle(res.body) else emptyMap()
        } catch (e: Exception) {
            emptyMap()
        }
    }

    /** Anonymous token the catalogue requires even for public searches (valid ~24 h). */
    private fun guestToken(): String {
        guestJwt?.let { token -> if (Jwt.decode(token)?.isExpired() == false) return token }
        val res = Http.request(
            "$BASE_URL/primaws/rest/pub/institution/$INSTITUTION/guestJwt?isGuest=true&lang=$LANG&viewId=${Http.enc(VIEW)}",
            headers = JSON_HEADERS,
        )
        val token = res.body.trim().trim('"')
        if (res.code != 200 || !Jwt.looksLikeJwt(token)) {
            throw LibraryException("Could not open the Wrocław catalogue (HTTP ${res.code}).")
        }
        guestJwt = token
        return token
    }

    internal fun extractJwt(body: String): String? {
        val trimmed = body.trim()
        if (Jwt.looksLikeJwt(trimmed.trim('"'))) return trimmed.trim('"')
        return try {
            val json = JSONObject(trimmed)
            listOf("jwtData", "jwt", "token").firstNotNullOfOrNull { key ->
                json.optStringOrNull(key)?.trim('"')?.takeIf(Jwt::looksLikeJwt)
            }
        } catch (e: Exception) {
            null
        }
    }
}

/** Parses GET /primaws/rest/pub/pnxs. */
object PrimoSearchParser {

    private val TYPE_NAMES = mapOf(
        "book" to "Book", "books" to "Book", "audio" to "Audiobook", "audiobook" to "Audiobook",
        "video" to "Film", "videos" to "Film", "journal" to "Periodical", "journals" to "Periodical",
        "score" to "Score", "map" to "Map", "other" to "Other",
    )

    fun parse(body: String, page: Int, pageSize: Int): SearchPage {
        val root = JSONObject(body)
        val total = root.optJSONObject("info")?.optInt("total", -1)?.takeIf { it >= 0 }
        val docs = root.optJSONArray("docs") ?: JSONArray()
        val results = (0 until docs.length()).mapNotNull { docs.optJSONObject(it)?.let(::parseDoc) }
        val hasMore = if (total != null) total > (page + 1) * pageSize else results.size >= pageSize
        return SearchPage(results, total, totalIsExact = true, hasMore = hasMore)
    }

    private fun parseDoc(doc: JSONObject): SearchResult? {
        val pnx = doc.optJSONObject("pnx") ?: return null
        val display = pnx.optJSONObject("display") ?: JSONObject()
        fun first(obj: JSONObject?, key: String): String? =
            obj?.optJSONArray(key)?.optString(0)?.takeIf { it.isNotBlank() }

        val recordId = first(pnx.optJSONObject("control"), "recordid") ?: return null
        val delivery = doc.optJSONObject("delivery")
        val holdingsJson = delivery?.optJSONArray("holding") ?: JSONArray()
        val holdings = (0 until holdingsJson.length()).mapNotNull { i ->
            val h = holdingsJson.optJSONObject(i) ?: return@mapNotNull null
            val location = h.optStringOrNull("mainLocation") ?: h.optStringOrNull("subLocation")
                ?: return@mapNotNull null
            val status = h.optStringOrNull("availabilityStatus")
            Holding(
                location = location,
                available = when (status) {
                    "available" -> true
                    "unavailable" -> false
                    else -> null
                },
                detail = h.optStringOrNull("callNumber"),
                // The library's own map pin for the branch.
                mapUrl = h.optStringOrNull("stackMapUrl")?.takeIf { it.startsWith("https://") }
                    ?: LibraryMaps.wroclawBranch(location),
            )
        }
        var availability = availabilityOf(holdings)
        if (availability == Availability.UNKNOWN) {
            val overall = delivery?.optJSONArray("availability")?.optString(0).orEmpty()
            availability = when {
                overall.startsWith("available") -> Availability.AVAILABLE
                overall.startsWith("unavailable") -> Availability.UNAVAILABLE
                else -> Availability.UNKNOWN
            }
        }
        val availableCount = holdings.count { it.available == true }
        val availabilityText = when {
            holdings.isEmpty() -> null
            holdings.size == 1 -> if (availableCount == 1) "Available at ${holdings[0].location}" else "On loan"
            availableCount > 0 -> "Available at $availableCount of ${holdings.size} branches"
            else -> "On loan in all ${holdings.size} branches"
        }
        val addata = pnx.optJSONObject("addata")
        val year = first(display, "creationdate")
            ?: first(addata, "date")
        val isbnsJson = addata?.optJSONArray("isbn")
        val isbns = (0 until (isbnsJson?.length() ?: 0))
            .mapNotNull { isbnsJson?.optString(it)?.let(Covers::normalizeIsbn) }
            .distinct()
            .take(Covers.MAX_ISBNS)
        return SearchResult(
            id = recordId,
            title = LoansParser.shortTitle(first(display, "title") ?: "(untitled)"),
            author = first(display, "creator")?.let(::cleanPersonName)
                ?: first(display, "contributor")?.let(::cleanPersonName),
            year = year?.let { Regex("\\d{4}").find(it)?.value ?: it },
            type = first(display, "type")?.let { TYPE_NAMES[it.lowercase()] ?: it.replaceFirstChar(Char::uppercase) },
            availability = availability,
            availabilityText = availabilityText,
            holdings = holdings.sortedByDescending { it.available == true },
            url = "${PrimoClient.BASE_URL}/discovery/fulldisplay?docid=${Http.enc(recordId)}" +
                "&context=L&vid=${Http.enc(PrimoClient.VIEW)}&lang=${PrimoClient.LANG}",
            isbns = isbns,
            coverUrls = isbns.map(Covers::openLibrary),
        )
    }
}

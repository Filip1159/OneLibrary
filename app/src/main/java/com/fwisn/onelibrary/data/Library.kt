package com.fwisn.onelibrary.data

enum class LoanType { ACTIVE, HISTORY }

/** One library website. All calls block; run them off the main thread. */
interface LibraryBackend {
    /** Logs in and returns an opaque session token to pass to [loans]. */
    fun login(username: String, password: String): String

    fun loans(token: String, type: LoanType, offset: Int): LoansPage

    /** How many loans one [loans] call returns at most (to know whether to offer "Load more"). */
    val pageSize: Int

    /** False when the token is already known to be unusable (e.g. an expired JWT). */
    fun isTokenFresh(token: String): Boolean = true

    fun displayName(token: String): String? = null

    /** Searches the public catalogue (no login needed). [page] starts at 0. */
    suspend fun search(query: String, page: Int): SearchPage

    /** Asks the library to extend [loan] (one with a [Loan.renewId]). */
    fun renew(token: String, loan: Loan): RenewResult

    /** Best-effort server-side logout. */
    fun logout(token: String) {}
}

enum class Library(
    val shortName: String,
    val loginLabel: String,
    /** Whether the app can log in through the library's own page in a WebView. */
    val supportsWebLogin: Boolean,
) {
    WROCLAW(
        shortName = "Wrocław",
        loginLabel = "Library card number",
        supportsWebLogin = true,
    ),
    TRZEBNICA(
        shortName = "Trzebnica",
        loginLabel = "SzukamKsiążki.pl login",
        supportsWebLogin = false,
    ),
}

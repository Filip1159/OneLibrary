package com.fwisn.onelibrary

import android.app.Application
import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fwisn.onelibrary.data.AppSettings
import com.fwisn.onelibrary.data.Backends
import com.fwisn.onelibrary.data.BranchHours
import com.fwisn.onelibrary.data.BranchHoursRepository
import com.fwisn.onelibrary.data.Library
import com.fwisn.onelibrary.data.LibraryBackend
import com.fwisn.onelibrary.data.LibraryException
import com.fwisn.onelibrary.data.Loan
import com.fwisn.onelibrary.data.LoanType
import com.fwisn.onelibrary.data.NetworkException
import com.fwisn.onelibrary.data.RenewOutcome
import com.fwisn.onelibrary.data.SearchResult
import com.fwisn.onelibrary.data.SessionStore
import com.fwisn.onelibrary.ui.theme.ThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.format.DateTimeFormatter

data class LoansState(
    val loans: List<Loan> = emptyList(),
    val totalCount: Int? = null,
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
) {
    val canLoadMore: Boolean get() = totalCount != null && loans.size < totalCount
}

enum class MainSection { LOANS, SEARCH, ACCOUNTS }

/** Search results of one library for the current phrase. */
data class SearchSection(
    val results: List<SearchResult> = emptyList(),
    val total: Int? = null,
    val totalIsExact: Boolean = true,
    val hasMore: Boolean = false,
    val page: Int = 0,
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
)

private fun emptySearch() = Library.entries.associateWith { SearchSection() }

private fun emptyLoans() = LoanType.entries.associateWith { LoansState() }

/** UI state of one library. */
class LibraryState(val library: Library) {
    var token by mutableStateOf<String?>(null)
    var displayName by mutableStateOf<String?>(null)
    /** Login name of the saved credentials; null when none are saved. */
    var savedUsername by mutableStateOf<String?>(null)
    var loginBusy by mutableStateOf(false)
    /** Why the automatic login failed or the session ended. */
    var loginError by mutableStateOf<String?>(null)

    // Fields of the Saved logins page; only filled while the page is unlocked.
    var editUsername by mutableStateOf("")
    var editPassword by mutableStateOf("")
    var saveBusy by mutableStateOf(false)
    var saveError by mutableStateOf<String?>(null)
    var tab by mutableStateOf(LoanType.ACTIVE)
    var loans by mutableStateOf(emptyLoans())
    /** [Loan.renewId]s with a renewal request in flight. */
    var renewing by mutableStateOf<Set<String>>(emptySet())

    val isLoggedIn: Boolean get() = token != null
    val hasSavedLogin: Boolean get() = savedUsername != null

    fun update(type: LoanType, f: (LoansState) -> LoansState) {
        loans = loans + (type to f(loans.getValue(type)))
    }
}

private val DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy")

class LibraryViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SessionStore(app)
    private val settings = AppSettings(app)
    private val hoursRepo = BranchHoursRepository(app)
    private val backends: Map<Library, LibraryBackend> = Library.entries.associateWith(Backends::of)
    private val reloginLocks = Library.entries.associateWith { Mutex() }

    val states: Map<Library, LibraryState> = Library.entries.associateWith { LibraryState(it) }

    var selected by mutableStateOf(store.lastLibrary); private set
    var webLoginActive by mutableStateOf(false); private set
    var section by mutableStateOf(MainSection.LOANS); private set

    /** The Saved logins page is shown only after a fingerprint / screen lock check. */
    var accountsUnlocked by mutableStateOf(false); private set

    fun openSection(target: MainSection) {
        if (target != MainSection.ACCOUNTS) lockAccounts()
        section = target
    }

    var themeMode by mutableStateOf(settings.themeMode); private set

    /** Opening hours of the Wrocław branches by branch number ("26"); empty until loaded. */
    var branchHours by mutableStateOf<Map<String, BranchHours>>(emptyMap()); private set

    var wallpaperColors by mutableStateOf(settings.wallpaperColors); private set

    fun useWallpaperColors(on: Boolean) {
        wallpaperColors = on
        settings.wallpaperColors = on
    }

    fun selectTheme(mode: ThemeMode) {
        themeMode = mode
        settings.themeMode = mode
    }

    var searchQuery by mutableStateOf("")
    var searchedQuery by mutableStateOf<String?>(null); private set
    var search by mutableStateOf(emptySearch()); private set

    /** One-off message for the snackbar, e.g. the result of a renewal. */
    var message by mutableStateOf<String?>(null); private set
    private val searchJobs = mutableMapOf<Library, Job>()

    val current: LibraryState get() = states.getValue(selected)

    init {
        loadBranchHours()
        for (lib in Library.entries) {
            val s = states.getValue(lib)
            s.savedUsername = store.username(lib).takeIf { it.isNotBlank() && store.hasPassword(lib) }
            val token = store.token(lib)
            when {
                token != null -> activate(lib, token)
                s.hasSavedLogin -> retryLogin(lib)
            }
        }
    }

    /** Shows the saved hours at once, then refreshes them from the website when they are old. */
    private fun loadBranchHours() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { hoursRepo.cached() }.let { if (it.isNotEmpty()) branchHours = it }
            if (!withContext(Dispatchers.IO) { hoursRepo.isStale() }) return@launch
            try {
                branchHours = withContext(Dispatchers.IO) { hoursRepo.refresh() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Keep the saved hours (or none); they are a convenience.
            }
        }
    }

    fun selectLibrary(lib: Library) {
        selected = lib
        store.lastLibrary = lib
        val s = states.getValue(lib)
        if (s.isLoggedIn && !s.loans.getValue(s.tab).loaded) load(lib, s.tab, append = false)
    }

    fun selectTab(type: LoanType) {
        val s = current
        s.tab = type
        if (!s.loans.getValue(type).loaded) load(selected, type, append = false)
    }

    fun refresh() = load(selected, current.tab, append = false)

    fun loadMore() = load(selected, current.tab, append = true)

    /** Searches every library at once; each fills its own section as soon as it answers. */
    fun search() {
        val phrase = searchQuery.trim()
        if (phrase.isEmpty()) return
        searchJobs.values.forEach { it.cancel() }
        searchJobs.clear()
        searchedQuery = phrase
        search = emptySearch()
        Library.entries.forEach { searchPage(it, phrase, page = 0) }
    }

    fun loadMoreResults(lib: Library) {
        val phrase = searchedQuery ?: return
        val sec = search.getValue(lib)
        if (sec.loading || !sec.hasMore) return
        searchPage(lib, phrase, sec.page + 1)
    }

    fun retrySearch(lib: Library) {
        val phrase = searchedQuery ?: return
        val sec = search.getValue(lib)
        searchPage(lib, phrase, if (sec.loaded) sec.page + 1 else 0)
    }

    private fun searchPage(lib: Library, phrase: String, page: Int) {
        updateSearch(lib) { it.copy(loading = true, error = null) }
        searchJobs[lib] = viewModelScope.launch {
            try {
                val result = backends.getValue(lib).search(phrase, page)
                if (phrase != searchedQuery) return@launch
                updateSearch(lib) { sec ->
                    val known = sec.results.mapTo(HashSet()) { it.id }
                    val merged = if (page == 0) result.results else sec.results + result.results.filter { it.id !in known }
                    SearchSection(
                        results = merged,
                        total = result.total,
                        totalIsExact = result.totalIsExact,
                        hasMore = result.hasMore,
                        page = page,
                        loaded = true,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (phrase != searchedQuery) return@launch
                updateSearch(lib) { it.copy(loading = false, error = e.message ?: "Search failed.") }
            }
        }
    }

    private fun updateSearch(lib: Library, f: (SearchSection) -> SearchSection) {
        search = search + (lib to f(search.getValue(lib)))
    }

    fun messageShown() {
        message = null
    }

    fun renew(lib: Library, loan: Loan) {
        val id = loan.renewId ?: return
        val s = states.getValue(lib)
        if (id in s.renewing) return
        s.renewing += id
        viewModelScope.launch {
            try {
                val result = withSession(lib) { token -> backends.getValue(lib).renew(token, loan) }
                val reason = result.message?.let { " $it" }.orEmpty()
                message = when (result.outcome) {
                    RenewOutcome.RENEWED -> "Renewed “${loan.title}”" +
                        (result.newDueDate?.let { ", now due ${it.format(DATE)}." } ?: ".")
                    RenewOutcome.PENDING -> "Renewal of “${loan.title}” is waiting for the library's approval."
                    RenewOutcome.REFUSED -> "The library did not renew “${loan.title}”.$reason"
                }
                // Show the new due date (and renewal state) the library now reports.
                load(lib, LoanType.ACTIVE, append = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: LibraryException) {
                if (e.sessionExpired) {
                    sessionLost(lib, e.message)
                } else {
                    message = "Could not renew “${loan.title}”: ${e.message}"
                }
            } catch (e: Exception) {
                message = "Could not renew “${loan.title}”: ${e.message}"
            } finally {
                s.renewing -= id
            }
        }
    }

    /** Called after a successful fingerprint / screen lock check: loads the saved logins into the form. */
    fun unlockAccounts() {
        accountsUnlocked = true
        states.forEach { (lib, s) ->
            s.editUsername = store.username(lib)
            s.editPassword = if (s.hasSavedLogin) store.password(lib).orEmpty() else ""
            s.saveError = null
        }
    }

    /** Hides the page again and drops the decrypted passwords from memory. */
    fun lockAccounts() {
        accountsUnlocked = false
        states.values.forEach {
            it.editPassword = ""
            it.saveError = null
        }
    }

    /** Checks the login with the library, then saves it (password encrypted) and starts the session. */
    fun saveLogin(lib: Library) {
        val s = states.getValue(lib)
        val user = s.editUsername.trim()
        val password = s.editPassword
        if (user.isEmpty() || password.isEmpty()) {
            s.saveError = "Enter your ${lib.loginLabel.replaceFirstChar { it.lowercase() }} and password."
            return
        }
        if (s.saveBusy) return
        s.saveBusy = true
        s.saveError = null
        viewModelScope.launch {
            try {
                val token = withContext(Dispatchers.IO) { backends.getValue(lib).login(user, password) }
                s.token?.takeIf { it != token }?.let { endServerSession(lib, it) }
                store.setUsername(lib, user)
                store.setPassword(lib, password)
                s.savedUsername = user
                s.editUsername = user
                s.loginError = null
                activate(lib, token)
                message = "Saved. The app now logs in to ${lib.shortName} automatically."
            } catch (e: CancellationException) {
                throw e
            } catch (e: LibraryException) {
                s.saveError = e.message
            } catch (e: Exception) {
                s.saveError = "Network error: ${e.message}"
            } finally {
                s.saveBusy = false
            }
        }
    }

    /** Forgets the saved login and ends the library session. */
    fun removeLogin(lib: Library) {
        val s = states.getValue(lib)
        s.token?.let { endServerSession(lib, it) }
        s.token = null
        s.displayName = null
        s.loans = emptyLoans()
        s.tab = LoanType.ACTIVE
        s.loginError = null
        s.savedUsername = null
        s.editUsername = ""
        s.editPassword = ""
        s.saveError = null
        store.clearSession(lib)
        store.setUsername(lib, "")
        if (lib.supportsWebLogin) {
            // Also end the website session used by the WebView login.
            CookieManager.getInstance().removeAllCookies(null)
            WebStorage.getInstance().deleteAllData()
        }
        message = "Removed the saved ${lib.shortName} login."
    }

    /** Logs in again with the saved login, e.g. after the library was unreachable. */
    fun retryLogin(lib: Library) {
        val password = store.password(lib) ?: return
        doLogin(lib, store.username(lib), password)
    }

    private fun endServerSession(lib: Library, token: String) {
        viewModelScope.launch(Dispatchers.IO) { backends.getValue(lib).logout(token) }
    }

    /**
     * The session ended and logging in again did not work. Keeps the saved login (the library may
     * be down, or the password changed): the user retries or edits it on the Saved logins page.
     */
    private fun sessionLost(lib: Library, reason: String?) {
        val s = states.getValue(lib)
        s.token = null
        store.setToken(lib, null)
        s.displayName = null
        s.loans = emptyLoans()
        s.tab = LoanType.ACTIVE
        s.loginError = reason
    }

    fun openWebLogin() {
        current.loginError = null
        webLoginActive = true
    }

    fun closeWebLogin() {
        webLoginActive = false
    }

    /** Called by the WebView screen once the library page holds a signed-in token (Wrocław only). */
    fun onWebLoginToken(token: String) {
        if (!webLoginActive) return
        webLoginActive = false
        activate(Library.WROCLAW, token)
    }

    private fun doLogin(lib: Library, user: String, password: String) {
        val s = states.getValue(lib)
        if (s.loginBusy) return
        s.loginBusy = true
        s.loginError = null
        viewModelScope.launch {
            try {
                val token = withContext(Dispatchers.IO) { backends.getValue(lib).login(user, password) }
                activate(lib, token)
            } catch (e: CancellationException) {
                throw e
            } catch (e: LibraryException) {
                s.loginError = e.message
            } catch (e: Exception) {
                s.loginError = "Network error: ${e.message}"
            } finally {
                s.loginBusy = false
            }
        }
    }

    private fun activate(lib: Library, token: String) {
        val s = states.getValue(lib)
        s.token = token
        store.setToken(lib, token)
        s.displayName = backends.getValue(lib).displayName(token) ?: store.username(lib).ifBlank { null }
        s.loans = emptyLoans()
        s.tab = LoanType.ACTIVE
        // Load current loans of every logged-in library, so the tabs can show counts.
        load(lib, LoanType.ACTIVE, append = false)
    }

    private fun load(lib: Library, type: LoanType, append: Boolean) {
        val s = states.getValue(lib)
        val current = s.loans.getValue(type)
        if (current.loading || !s.isLoggedIn) return
        s.update(type) { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val offset = if (append) current.loans.size + 1 else 1
                val backend = backends.getValue(lib)
                val page = withSession(lib) { token -> backend.loans(token, type, offset) }
                if (!s.isLoggedIn) return@launch
                s.update(type) {
                    val all = if (append) it.loans + page.loans else page.loans
                    // Without a total count, assume a full page means there may be more.
                    val total = page.totalCount
                        ?: if (page.loans.size >= backend.pageSize) all.size + 1 else all.size
                    LoansState(loans = all, totalCount = total, loaded = true)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: LibraryException) {
                if (e.sessionExpired) {
                    sessionLost(lib, e.message)
                } else {
                    s.update(type) { it.copy(loading = false, error = e.message) }
                }
            } catch (e: Exception) {
                s.update(type) { it.copy(loading = false, error = "Network error: ${e.message}") }
            }
        }
    }

    /** Runs [call] with the library's token, logging in again once with the saved password if the session expired. */
    private suspend fun <T> withSession(lib: Library, call: (String) -> T): T {
        val backend = backends.getValue(lib)
        var token = states.getValue(lib).token
            ?: throw LibraryException("Please log in.", sessionExpired = true)
        if (!backend.isTokenFresh(token)) token = relogin(lib, token)
        return try {
            withContext(Dispatchers.IO) { call(token) }
        } catch (e: LibraryException) {
            if (!e.sessionExpired) throw e
            val fresh = relogin(lib, token)
            withContext(Dispatchers.IO) { call(fresh) }
        }
    }

    private suspend fun relogin(lib: Library, staleToken: String): String = reloginLocks.getValue(lib).withLock {
        val s = states.getValue(lib)
        // Another request may already have logged in again.
        s.token?.let { if (it != staleToken) return@withLock it }
        val password = store.password(lib)
            ?: throw LibraryException("Your session has expired.", sessionExpired = true)
        val token = try {
            withContext(Dispatchers.IO) { backends.getValue(lib).login(store.username(lib), password) }
        } catch (e: NetworkException) {
            throw e
        } catch (e: LibraryException) {
            throw LibraryException(e.message ?: "Login failed.", sessionExpired = true)
        }
        s.token = token
        store.setToken(lib, token)
        token
    }
}

package com.fwisn.onelibrary.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fwisn.onelibrary.LibraryViewModel
import com.fwisn.onelibrary.LoansState
import com.fwisn.onelibrary.MainSection
import com.fwisn.onelibrary.data.Loan
import com.fwisn.onelibrary.data.Library
import com.fwisn.onelibrary.data.LoanType
import com.fwisn.onelibrary.ui.theme.LocalHeaderColors
import com.fwisn.onelibrary.ui.theme.dueSoonContainer
import com.fwisn.onelibrary.ui.theme.onDueSoonContainer
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val dateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy")

/** One tab per library; each shows a login form or that library's loans. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoansScreen(vm: LibraryViewModel, modifier: Modifier = Modifier) {
    var selectedLoan by remember { mutableStateOf<Loan?>(null) }
    var confirmRenew by remember { mutableStateOf<Pair<Library, Loan>?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val lib = vm.selected
    val s = vm.current

    LaunchedEffect(vm.message) {
        vm.message?.let {
            vm.messageShown()
            snackbar.showSnackbar(it, withDismissAction = true)
        }
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = headerBarColors(),
                title = {
                    Column {
                        Text("My loans")
                        Text(
                            if (s.isLoggedIn) listOfNotNull(lib.shortName, s.displayName).joinToString(" · ") else lib.shortName,
                            style = MaterialTheme.typography.bodySmall,
                            color = LocalHeaderColors.current.subtle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
                    ThemeMenuButton(vm)
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            // The library tabs continue the header.
            val header = LocalHeaderColors.current
            PrimaryTabRow(
                selectedTabIndex = lib.ordinal,
                containerColor = header.container,
                contentColor = header.content,
                indicator = {
                    TabRowDefaults.PrimaryIndicator(
                        Modifier.tabIndicatorOffset(lib.ordinal, matchContentSize = true),
                        width = Dp.Unspecified,
                        color = header.accent,
                    )
                },
                divider = {},
            ) {
                Library.entries.forEach { l ->
                    val active = vm.states.getValue(l).loans.getValue(LoanType.ACTIVE)
                    val count = if (active.loaded) " (${active.loans.size})" else ""
                    Tab(
                        selected = l == lib,
                        onClick = { vm.selectLibrary(l) },
                        text = { Text(l.shortName + count) },
                        selectedContentColor = header.content,
                        unselectedContentColor = header.subtle,
                    )
                }
            }
            if (!s.isLoggedIn) {
                NotLoggedIn(
                    state = s,
                    onRetry = { vm.retryLogin(lib) },
                    onOpenSavedLogins = { vm.openSection(MainSection.ACCOUNTS) },
                    onWebLogin = if (lib.supportsWebLogin) vm::openWebLogin else null,
                )
            } else {
                val state = s.loans.getValue(s.tab)
                SecondaryTabRow(selectedTabIndex = s.tab.ordinal) {
                    Tab(selected = s.tab == LoanType.ACTIVE, onClick = { vm.selectTab(LoanType.ACTIVE) }, text = { Text("Borrowed now") })
                    Tab(selected = s.tab == LoanType.HISTORY, onClick = { vm.selectTab(LoanType.HISTORY) }, text = { Text("History") })
                }
                PullToRefreshBox(
                    isRefreshing = state.loading && state.loaded,
                    onRefresh = vm::refresh,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LoansList(
                        state,
                        s.tab,
                        renewing = s.renewing,
                        onLoadMore = vm::loadMore,
                        onRetry = vm::refresh,
                        onSelect = { selectedLoan = it },
                        onRenew = { confirmRenew = lib to it },
                    )
                }
            }
        }
    }

    selectedLoan?.let { LoanDetailsDialog(it, onDismiss = { selectedLoan = null }) }
    confirmRenew?.let { (l, loan) ->
        RenewDialog(
            loan,
            onConfirm = {
                confirmRenew = null
                vm.renew(l, loan)
            },
            onDismiss = { confirmRenew = null },
        )
    }
}

@Composable
private fun RenewDialog(loan: Loan, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Renew this loan?") },
        text = {
            Column {
                Text(loan.title, style = MaterialTheme.typography.titleSmall)
                loan.dueDate?.let { Text("Due now: ${it.format(dateFormat)}", style = MaterialTheme.typography.bodyMedium) }
                Spacer(Modifier.height(8.dp))
                Text(
                    "The library sets the new due date. Libraries limit how many times a loan can be renewed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Renew") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun LoansList(
    state: LoansState,
    type: LoanType,
    renewing: Set<String>,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onSelect: (Loan) -> Unit,
    onRenew: (Loan) -> Unit,
) {
    if (!state.loaded) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (state.error != null) ErrorBox(state.error, onRetry) else CircularProgressIndicator()
        }
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (state.error != null) item { ErrorBox(state.error, onRetry) }
        if (state.loans.isEmpty()) {
            item {
                Text(
                    if (type == LoanType.ACTIVE) "You have no borrowed books right now." else "No loan history.",
                    modifier = Modifier.fillMaxWidth().padding(top = 48.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else if (type == LoanType.ACTIVE) {
            item { Summary(state.loans) }
        }
        items(state.loans) { loan ->
            LoanCard(
                loan,
                type,
                renewing = loan.renewId != null && loan.renewId in renewing,
                onClick = { onSelect(loan) },
                onRenew = { onRenew(loan) },
            )
        }
        if (state.canLoadMore) {
            item {
                OutlinedButton(onClick = onLoadMore, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) {
                    Text(if (state.loading) "Loading…" else "Load more")
                }
            }
        }
    }
}

@Composable
private fun Summary(loans: List<Loan>) {
    val today = LocalDate.now()
    val overdue = loans.count { it.dueDate?.isBefore(today) == true }
    val next = loans.mapNotNull { it.dueDate }.filter { !it.isBefore(today) }.minOrNull()
    val parts = buildList {
        add(if (loans.size == 1) "1 book" else "${loans.size} books")
        if (overdue > 0) add("$overdue overdue")
        next?.let { add("next due ${it.format(dateFormat)} (${daysText(ChronoUnit.DAYS.between(today, it))})") }
    }
    Text(parts.joinToString(" · "), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun LoanCard(loan: Loan, type: LoanType, renewing: Boolean, onClick: () -> Unit, onRenew: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(16.dp)) {
            Text(loan.title, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            loan.author?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (type == LoanType.ACTIVE) {
                    DueBadge(loan.dueDate)
                } else {
                    val returned = loan.returnDate ?: loan.dueDate
                    Text(
                        listOfNotNull(
                            loan.loanDate?.let { "Borrowed ${it.format(dateFormat)}" },
                            returned?.let { "returned ${it.format(dateFormat)}" },
                        ).joinToString(", ").ifEmpty { loan.status ?: "" },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Spacer(Modifier.weight(1f))
                if (type == LoanType.ACTIVE) {
                    when {
                        renewing -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        loan.renewable == true && loan.renewId != null -> FilledTonalButton(onClick = onRenew) { Text("Renew") }
                        loan.renewable == false -> Text(
                            "can't renew",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            loan.location?.let {
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LocationLink(it, loan.mapUrl, MaterialTheme.typography.bodySmall, Modifier.weight(1f, fill = false))
                    TodayHours(branchHoursFor(it), Modifier.padding(start = 12.dp))
                }
            }
        }
    }
}

@Composable
private fun DueBadge(due: LocalDate?) {
    if (due == null) {
        Text("Due date unknown", style = MaterialTheme.typography.labelLarge)
        return
    }
    val days = ChronoUnit.DAYS.between(LocalDate.now(), due)
    val (bg, fg) = when {
        days < 0 -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        days <= 3 -> MaterialTheme.colorScheme.dueSoonContainer to MaterialTheme.colorScheme.onDueSoonContainer
        else -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(color = bg, contentColor = fg, shape = MaterialTheme.shapes.small) {
        Text(
            "Due ${due.format(dateFormat)} · ${daysText(days)}",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

private fun daysText(days: Long): String = when {
    days < -1 -> "${-days} days overdue"
    days == -1L -> "1 day overdue"
    days == 0L -> "today"
    days == 1L -> "tomorrow"
    else -> "in $days days"
}

@Composable
private fun ErrorBox(message: String, onRetry: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onRetry) { Text("Try again") }
    }
}

/** Shows every field the server returned for the loan. */
@Composable
private fun LoanDetailsDialog(loan: Loan, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        title = { Text(loan.title, maxLines = 3, overflow = TextOverflow.Ellipsis) },
        text = {
            SelectionContainer {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    loan.raw.forEach { (key, value) ->
                        Text(key, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Text(value, style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
        },
    )
}

package com.fwisn.onelibrary.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fwisn.onelibrary.LibraryViewModel
import com.fwisn.onelibrary.SearchSection
import com.fwisn.onelibrary.data.Availability
import com.fwisn.onelibrary.data.Library
import com.fwisn.onelibrary.data.SearchResult
import com.fwisn.onelibrary.ui.theme.available

/** One search box; results from every library, in a section per library. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(vm: LibraryViewModel, modifier: Modifier = Modifier) {
    val focus = LocalFocusManager.current
    var selected by remember { mutableStateOf<Pair<Library, SearchResult>?>(null) }
    // null = all libraries.
    var filterName by rememberSaveable { mutableStateOf<String?>(null) }
    val filter = Library.entries.find { it.name == filterName }

    fun runSearch() {
        focus.clearFocus()
        vm.search()
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                colors = headerBarColors(),
                title = { Text("Search both libraries") },
                actions = { ThemeMenuButton(vm) },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().imePadding()) {
            OutlinedTextField(
                value = vm.searchQuery,
                onValueChange = { vm.searchQuery = it },
                placeholder = { Text("Title or author") },
                singleLine = true,
                leadingIcon = { Icon(AppIcons.Search, contentDescription = null) },
                trailingIcon = {
                    if (vm.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { vm.searchQuery = "" }) { Text("✕") }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )

            if (vm.searchedQuery == null) return@Column

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) {
                FilterChip(selected = filter == null, onClick = { filterName = null }, label = { Text("Both") })
                Library.entries.forEach { lib ->
                    FilterChip(
                        selected = filter == lib,
                        onClick = { filterName = lib.name },
                        label = { Text(lib.shortName + countLabel(vm.search.getValue(lib))) },
                    )
                }
            }

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                for (lib in Library.entries) {
                    if (filter != null && filter != lib) continue
                    val sec = vm.search.getValue(lib)
                    item(key = "header_$lib") { SectionHeader(lib, sec) }
                    items(sec.results, key = { "${lib.name}_${it.id}" }) { r ->
                        ResultCard(r, onClick = { selected = lib to r })
                    }
                    sec.error?.let { err ->
                        item(key = "error_$lib") {
                            Column {
                                Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                                TextButton(onClick = { vm.retrySearch(lib) }) { Text("Try again") }
                            }
                        }
                    }
                    if (sec.loaded && sec.hasMore && sec.error == null) {
                        item(key = "more_$lib") {
                            OutlinedButton(
                                onClick = { vm.loadMoreResults(lib) },
                                enabled = !sec.loading,
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(if (sec.loading) "Loading…" else "More from ${lib.shortName}") }
                        }
                    }
                    item(key = "gap_$lib") { Spacer(Modifier.height(8.dp)) }
                }
            }
        }
    }

    selected?.let { (lib, r) -> ResultDetailsDialog(lib, r, onDismiss = { selected = null }) }
}

private fun countLabel(sec: SearchSection): String = when {
    !sec.loaded -> ""
    sec.total == null -> " (${sec.results.size})"
    sec.totalIsExact -> " (${sec.total})"
    else -> " (${sec.total}+)"
}

@Composable
private fun SectionHeader(lib: Library, sec: SearchSection) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(lib.shortName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        when {
            sec.loading && !sec.loaded -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            sec.loaded -> Text(
                when {
                    sec.results.isEmpty() -> "nothing found"
                    sec.total == null -> "${sec.results.size} results"
                    else -> "${sec.total}${if (sec.totalIsExact) "" else "+"} results"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ResultCard(r: SearchResult, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(16.dp)) {
        BookCover(r.coverUrls, width = 56.dp)
        Column(Modifier.padding(start = 16.dp)) {
            Text(r.title, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            val meta = listOfNotNull(r.author, r.year, r.type).joinToString(" · ")
            if (meta.isNotEmpty()) {
                Text(
                    meta,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(8.dp))
            AvailabilityLine(r)
        }
        }
    }
}

@Composable
private fun AvailabilityLine(r: SearchResult) {
    val (label, color) = when (r.availability) {
        Availability.AVAILABLE -> (r.availabilityText ?: "Available") to MaterialTheme.colorScheme.available
        Availability.UNAVAILABLE -> (r.availabilityText ?: "On loan") to MaterialTheme.colorScheme.error
        Availability.UNKNOWN -> (r.availabilityText ?: "Availability unknown") to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(label, color = color, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
}

@Composable
private fun ResultDetailsDialog(lib: Library, r: SearchResult, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(r.title, maxLines = 4, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row {
                    BookCover(r.coverUrls, width = 96.dp)
                    Column(Modifier.padding(start = 16.dp)) {
                        listOfNotNull(r.author, r.year, r.type, lib.shortName).forEach {
                            Text(it, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                AvailabilityLine(r)
                if (r.holdings.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    r.holdings.forEach { h ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "●",
                                color = when (h.available) {
                                    true -> MaterialTheme.colorScheme.available
                                    false -> MaterialTheme.colorScheme.error
                                    null -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                style = MaterialTheme.typography.labelSmall,
                            )
                            // Tapping the branch name opens it in Google Maps.
                            LocationLink(h.location, h.mapUrl, MaterialTheme.typography.bodySmall, Modifier.padding(start = 8.dp))
                            h.detail?.let {
                                Text(" · $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        TodayHours(branchHoursFor(h.location), Modifier.padding(start = 20.dp))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { context.openLink(r.url) }) { Text("Open in catalogue") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

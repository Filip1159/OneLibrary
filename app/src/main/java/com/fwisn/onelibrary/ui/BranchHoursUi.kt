package com.fwisn.onelibrary.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fwisn.onelibrary.data.BranchHours
import com.fwisn.onelibrary.data.LibraryMaps
import com.fwisn.onelibrary.data.TrzebnicaHours
import com.fwisn.onelibrary.ui.theme.available
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Opening hours of the Wrocław branches by branch number, provided by MainActivity. */
val LocalBranchHours = compositionLocalOf<Map<String, BranchHours>> { emptyMap() }

/** Hours for a location name such as "26 - Olszewskiego" or "Trzebnica"; null when unknown. */
@Composable
fun branchHoursFor(location: String?): BranchHours? = when {
    location == null -> null
    location.contains("Trzebnic", ignoreCase = true) -> TrzebnicaHours.HOURS
    else -> LibraryMaps.wroclawBranchCode(location)?.let { LocalBranchHours.current[it] }
}

/** "Today 12–19" or "Closed today" for a branch; tapping it shows the whole week and notices. */
@Composable
fun TodayHours(hours: BranchHours?, modifier: Modifier = Modifier) {
    if (hours == null) return
    var showWeek by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    val closed = hours.isClosedOn(today)
    val label = if (closed) "Closed today" else "Today ${hours.hoursOn(today)}"
    Text(
        label,
        style = MaterialTheme.typography.labelMedium,
        color = if (closed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.available,
        modifier = modifier
            .clickable(onClickLabel = "Show opening hours") { showWeek = true }
            .padding(vertical = 4.dp),
    )
    if (showWeek) BranchHoursDialog(hours, onDismiss = { showWeek = false })
}

@Composable
fun BranchHoursDialog(hours: BranchHours, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val today = LocalDate.now()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${hours.title} · opening hours") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                DayOfWeek.entries.forEach { day ->
                    val isToday = day == today.dayOfWeek
                    val value = if (isToday) hours.hoursOn(today) else hours.week[day] ?: BranchHours.CLOSED
                    val weight = if (isToday) FontWeight.Bold else FontWeight.Normal
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text(
                            dayName(day).replaceFirstChar { it.uppercase() },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = weight,
                            modifier = Modifier.width(110.dp),
                        )
                        Text(
                            value,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = weight,
                            color = if (value == BranchHours.CLOSED) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                hours.listedDays?.let { listed ->
                    val upcoming = listed.dates.filter { !it.isBefore(today) }.sorted()
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (upcoming.isEmpty()) "No upcoming open ${dayName(listed.day)}s listed yet."
                        else "Open ${dayName(listed.day)}s: " + upcoming.joinToString(", ") { it.format(SHORT_DATE) },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (hours.notices.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(12.dp))
                    Text("Library notice (in Polish)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    hours.notices.forEach {
                        Spacer(Modifier.height(4.dp))
                        Text(it, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "From ${hours.source}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        dismissButton = { TextButton(onClick = { context.openLink(hours.pageUrl) }) { Text("Website") } },
    )
}

private val SHORT_DATE = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

private fun dayName(day: DayOfWeek): String = day.getDisplayName(TextStyle.FULL, Locale.ENGLISH)

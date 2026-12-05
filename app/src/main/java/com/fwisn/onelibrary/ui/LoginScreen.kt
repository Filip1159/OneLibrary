package com.fwisn.onelibrary.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fwisn.onelibrary.LibraryState

/**
 * Shown on the loans tab of a library the app is not logged in to. Logins are entered only on
 * the Saved logins page; with one saved the app logs in by itself, so this shows progress or why it failed.
 */
@Composable
fun NotLoggedIn(
    state: LibraryState,
    onRetry: () -> Unit,
    onOpenSavedLogins: () -> Unit,
    onWebLogin: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val lib = state.library
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(lib.shortName, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        when {
            state.loginBusy -> {
                Spacer(Modifier.height(16.dp))
                CircularProgressIndicator()
                Text("Logging in…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            state.hasSavedLogin -> {
                Text(
                    "Couldn't log in with your saved login.",
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
                state.loginError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                }
                Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text("Try again") }
                OutlinedButton(onClick = onOpenSavedLogins, modifier = Modifier.fillMaxWidth()) { Text("Edit saved login") }
            }

            else -> {
                state.loginError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                }
                Text(
                    "Save your ${lib.loginLabel.replaceFirstChar { it.lowercase() }} and password once, on the " +
                        "fingerprint-protected Saved logins page. After that the app logs in by itself.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Button(onClick = onOpenSavedLogins, modifier = Modifier.fillMaxWidth()) { Text("Open saved logins") }
                if (onWebLogin != null) {
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider()
                    Text(
                        "Or sign in once on the library's own page (nothing is saved; you'll need to sign in again later):",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    OutlinedButton(onClick = onWebLogin, modifier = Modifier.fillMaxWidth()) {
                        Text("Sign in on the library website")
                    }
                }
            }
        }
    }
}

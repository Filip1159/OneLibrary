package com.fwisn.onelibrary.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fwisn.onelibrary.LibraryState
import com.fwisn.onelibrary.LibraryViewModel
import com.fwisn.onelibrary.data.Library
import com.fwisn.onelibrary.ui.theme.available

/**
 * Saved logins, shown only after a fingerprint / screen lock check. The app logs in with them
 * automatically (also in the background), so the user is never asked to log in elsewhere.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountsScreen(vm: LibraryViewModel, modifier: Modifier = Modifier) {
    val activity = LocalContext.current as Activity
    var authError by remember { mutableStateOf<String?>(null) }
    var authAvailable by remember { mutableStateOf(DeviceAuth.isAvailable(activity)) }

    fun unlock() {
        authAvailable = DeviceAuth.isAvailable(activity)
        if (!authAvailable) return
        authError = null
        DeviceAuth.authenticate(
            activity,
            title = "Unlock saved logins",
            onSuccess = vm::unlockAccounts,
            onError = { authError = it },
        )
    }

    // Ask right away when the page is opened.
    LaunchedEffect(Unit) { if (!vm.accountsUnlocked) unlock() }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                colors = headerBarColors(),
                title = { Text("Saved logins") },
                actions = {
                    if (vm.accountsUnlocked) {
                        IconButton(onClick = vm::lockAccounts) { Icon(AppIcons.Lock, contentDescription = "Lock") }
                    }
                    ThemeMenuButton(vm)
                },
            )
        },
    ) { padding ->
        val inner = Modifier.padding(padding)
        if (vm.accountsUnlocked) {
            // Keep the passwords out of screenshots and the recent-apps preview.
            DisposableEffect(Unit) {
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                onDispose { activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
            }
            UnlockedAccounts(vm, inner)
        } else {
            LockedAccounts(authAvailable, authError, onUnlock = ::unlock, modifier = inner)
        }
    }
}

@Composable
private fun LockedAccounts(authAvailable: Boolean, error: String?, onUnlock: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    Column(
        modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(AppIcons.Lock, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text("Your saved logins are locked", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        if (authAvailable) {
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(24.dp))
            Button(onClick = onUnlock) { Text("Unlock") }
        } else {
            Text(
                "Set up a screen lock on this phone first.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            OutlinedButton(onClick = {
                try {
                    context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                } catch (e: ActivityNotFoundException) {
                    context.startActivity(Intent(Settings.ACTION_SETTINGS))
                }
            }) { Text("Open security settings") }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onUnlock) { Text("I've set it up") }
        }
    }
}

@Composable
private fun UnlockedAccounts(vm: LibraryViewModel, modifier: Modifier) {
    var confirmRemove by remember { mutableStateOf<Library?>(null) }
    Column(
        modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Library.entries.forEach { lib ->
            AccountCard(
                state = vm.states.getValue(lib),
                onSave = { vm.saveLogin(lib) },
                onRemove = { confirmRemove = lib },
            )
        }
    }

    confirmRemove?.let { lib ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text("Remove the ${lib.shortName} login?") },
            text = { Text("The app forgets the saved password and logs out of ${lib.shortName}.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = null
                    vm.removeLogin(lib)
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun AccountCard(state: LibraryState, onSave: () -> Unit, onRemove: () -> Unit) {
    val lib = state.library
    var showPassword by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(lib.shortName, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            val (status, color) = when {
                !state.hasSavedLogin -> "Not saved" to MaterialTheme.colorScheme.onSurfaceVariant
                state.loginError != null -> "Saved, but the last login failed" to MaterialTheme.colorScheme.error
                else -> "Saved · logs in automatically" to MaterialTheme.colorScheme.available
            }
            Text(status, style = MaterialTheme.typography.labelLarge, color = color)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = state.editUsername,
                onValueChange = { state.editUsername = it },
                label = { Text(lib.loginLabel) },
                singleLine = true,
                enabled = !state.saveBusy,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = state.editPassword,
                onValueChange = { state.editPassword = it },
                label = { Text("Password") },
                singleLine = true,
                enabled = !state.saveBusy,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    TextButton(onClick = { showPassword = !showPassword }) { Text(if (showPassword) "Hide" else "Show") }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )
            (state.saveError ?: state.loginError?.takeIf { state.hasSavedLogin })?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onSave, enabled = !state.saveBusy) {
                    if (state.saveBusy) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text(if (state.hasSavedLogin) "Check and save" else "Save and log in")
                    }
                }
                if (state.hasSavedLogin) {
                    OutlinedButton(onClick = onRemove, enabled = !state.saveBusy) { Text("Remove") }
                }
            }
        }
    }
}

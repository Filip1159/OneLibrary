package com.fwisn.onelibrary

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import com.fwisn.onelibrary.ui.LocalBranchHours
import com.fwisn.onelibrary.ui.AccountsScreen
import com.fwisn.onelibrary.ui.AppIcons
import com.fwisn.onelibrary.ui.LoansScreen
import com.fwisn.onelibrary.ui.SearchScreen
import com.fwisn.onelibrary.ui.WebLoginScreen
import com.fwisn.onelibrary.ui.theme.LocalHeaderColors
import com.fwisn.onelibrary.ui.theme.OneLibraryTheme
import com.fwisn.onelibrary.ui.theme.isDark

class MainActivity : ComponentActivity() {
    private val vm: LibraryViewModel by viewModels()
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onStop() {
        super.onStop()
        // Leaving the app (or turning the screen off) locks the Saved logins page again.
        vm.lockAccounts()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        DueReminders.createChannel(this)
        DueReminders.schedule(this)
        // Android 13+ asks once; after a refusal the system stops showing the prompt.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !DueReminders.canNotify(this)) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            val dark = vm.themeMode.isDark()
            OneLibraryTheme(darkTheme = dark, wallpaperColors = vm.wallpaperColors) {
                // System bar icons must contrast with what is behind them: the header at the top
                // (the web login page has none), the app's surface at the bottom.
                val lightStatusIcons = if (vm.webLoginActive) dark else LocalHeaderColors.current.needsLightIcons
                DisposableEffect(dark, lightStatusIcons) {
                    val status = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { lightStatusIcons }
                    val navigation = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                    enableEdgeToEdge(statusBarStyle = status, navigationBarStyle = navigation)
                    onDispose {}
                }
                CompositionLocalProvider(LocalBranchHours provides vm.branchHours) {
                    Surface(Modifier.fillMaxSize()) {
                        if (vm.webLoginActive) {
                            WebLoginScreen(
                                onToken = vm::onWebLoginToken,
                                onCancel = vm::closeWebLogin,
                                modifier = Modifier.safeDrawingPadding(),
                            )
                        } else {
                            MainScreen(vm)
                        }
                    }
                }
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun MainScreen(vm: LibraryViewModel) {
    Scaffold(
        // The inner screens draw their own top bars; this one only adds the bottom navigation.
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = vm.section == MainSection.LOANS,
                    onClick = { vm.openSection(MainSection.LOANS) },
                    icon = { Icon(AppIcons.Book, contentDescription = null) },
                    label = { Text("My loans") },
                )
                NavigationBarItem(
                    selected = vm.section == MainSection.SEARCH,
                    onClick = { vm.openSection(MainSection.SEARCH) },
                    icon = { Icon(AppIcons.Search, contentDescription = null) },
                    label = { Text("Search") },
                )
                NavigationBarItem(
                    selected = vm.section == MainSection.ACCOUNTS,
                    onClick = { vm.openSection(MainSection.ACCOUNTS) },
                    icon = { Icon(AppIcons.Key, contentDescription = null) },
                    label = { Text("Saved logins") },
                )
            }
        },
    ) { padding ->
        val inner = Modifier.padding(padding).consumeWindowInsets(padding)
        when (vm.section) {
            MainSection.LOANS -> LoansScreen(vm, inner)
            MainSection.SEARCH -> SearchScreen(vm, inner)
            MainSection.ACCOUNTS -> AccountsScreen(vm, inner)
        }
    }
}

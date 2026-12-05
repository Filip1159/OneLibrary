package com.fwisn.onelibrary.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.fwisn.onelibrary.LibraryViewModel
import com.fwisn.onelibrary.ui.theme.ThemeMode
import com.fwisn.onelibrary.ui.theme.wallpaperColorsSupported

/** Top bar button that picks System default / Light / Dark, and (Android 12+) wallpaper colors. */
@Composable
fun ThemeMenuButton(vm: LibraryViewModel) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(AppIcons.Theme, contentDescription = "Theme")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            ThemeMode.entries.forEach { mode ->
                DropdownMenuItem(
                    text = { Text(mode.label) },
                    leadingIcon = { RadioButton(selected = mode == vm.themeMode, onClick = null) },
                    onClick = {
                        open = false
                        vm.selectTheme(mode)
                    },
                )
            }
            if (wallpaperColorsSupported) {
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text("Use wallpaper colors") },
                    leadingIcon = { Checkbox(checked = vm.wallpaperColors, onCheckedChange = null) },
                    onClick = {
                        open = false
                        vm.useWallpaperColors(!vm.wallpaperColors)
                    },
                )
            }
        }
    }
}

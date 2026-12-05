package com.fwisn.onelibrary.data

import android.content.Context
import androidx.core.content.edit
import com.fwisn.onelibrary.ui.theme.ThemeMode

/** App preferences that are not about a library session. */
class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var themeMode: ThemeMode
        get() = prefs.getString("theme", null)?.let { name -> ThemeMode.entries.find { it.name == name } } ?: ThemeMode.SYSTEM
        set(value) = prefs.edit { putString("theme", value.name) }

    /** Use the phone's wallpaper colors (Android 12+) instead of the app's navy theme. */
    var wallpaperColors: Boolean
        get() = prefs.getBoolean("wallpaper_colors", false)
        set(value) = prefs.edit { putBoolean("wallpaper_colors", value) }
}

package com.fwisn.onelibrary.ui

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import com.fwisn.onelibrary.ui.theme.LocalHeaderColors

/** Top bar colors for every screen: the navy header (or the wallpaper's tone). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun headerBarColors(): TopAppBarColors {
    val h = LocalHeaderColors.current
    return TopAppBarDefaults.topAppBarColors(
        containerColor = h.container,
        scrolledContainerColor = h.container,
        titleContentColor = h.content,
        actionIconContentColor = h.content,
        navigationIconContentColor = h.content,
    )
}

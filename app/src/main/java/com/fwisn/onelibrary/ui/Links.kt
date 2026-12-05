package com.fwisn.onelibrary.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri

/** Opens [url] in the app that handles it (Google Maps for map links), else the browser. */
fun Context.openLink(url: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    } catch (e: ActivityNotFoundException) {
        // Neither Maps nor a browser is installed; nothing to do.
    }
}

/** A location name; with a [mapUrl] it is a tappable link that opens Google Maps. */
@Composable
fun LocationLink(name: String, mapUrl: String?, style: TextStyle, modifier: Modifier = Modifier) {
    if (mapUrl == null) {
        Text(name, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
        return
    }
    val context = LocalContext.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.clickable(onClickLabel = "Open in Google Maps") { context.openLink(mapUrl) }.padding(vertical = 4.dp),
    ) {
        Icon(AppIcons.Place, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
        Text(
            name,
            style = style.copy(textDecoration = TextDecoration.Underline),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp),
        )
    }
}

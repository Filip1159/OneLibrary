package com.fwisn.onelibrary.ui

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.fwisn.onelibrary.data.Jwt
import com.fwisn.onelibrary.data.PrimoClient
import kotlinx.coroutines.delay
import org.json.JSONArray

/**
 * Shows the library's real login page. The Primo web client keeps the session JWT in
 * sessionStorage under "primoExploreJwt"; once that holds a signed-in token we take it.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebLoginScreen(onToken: (String) -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    var webView by remember { mutableStateOf<WebView?>(null) }
    BackHandler {
        val wv = webView
        if (wv != null && wv.canGoBack()) wv.goBack() else onCancel()
    }

    LaunchedEffect(webView) {
        val wv = webView ?: return@LaunchedEffect
        while (true) {
            delay(1000)
            wv.evaluateJavascript(
                "(function(){try{return sessionStorage.getItem('primoExploreJwt')||localStorage.getItem('primoExploreJwt');}catch(e){return null;}})()"
            ) { result ->
                val token = try {
                    JSONArray("[$result]").let { if (it.isNull(0)) null else it.getString(0) }
                } catch (e: Exception) {
                    null
                }
                if (token != null && Jwt.decode(token)?.isPatron == true) onToken(token)
            }
        }
    }

    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onCancel) { Text("Cancel") }
            Text(
                "Sign in, and the app will pick up your session.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    webViewClient = WebViewClient()
                    loadUrl(PrimoClient.LOGIN_PAGE_URL)
                    webView = this
                }
            },
            onRelease = { it.destroy() },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

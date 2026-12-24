package com.yanis.arc.ui.hud

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.yanis.arc.data.Creations
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Page créée par Claude, plein écran au-dessus de la console. Ni réseau, ni fichiers, ni accès à YANIS ; un lien touché s'ouvre dans le navigateur. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CreationPanel(c: Creations.Creation, onLink: (String) -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    var html by remember(c) { mutableStateOf("") }
    LaunchedEffect(c) { html = withContext(Dispatchers.IO) { Creations.read(ctx, c) } }
    Box(modifier.fillMaxSize().background(Color(0xFF050A12)).statusBarsPadding().padding(bottom = 170.dp)) {
        if (html.isNotEmpty()) key(c) {
            AndroidView(factory = { x ->
                WebView(x).apply {
                    settings.javaScriptEnabled = true
                    settings.blockNetworkLoads = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                            if (r.hasGesture() && r.url.scheme == "https") onLink(r.url.toString())
                            return true
                        }
                    }
                    setBackgroundColor(android.graphics.Color.rgb(5, 10, 18))
                    loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
                }
            }, modifier = Modifier.fillMaxSize(), onRelease = { it.destroy() })
        }
    }
}

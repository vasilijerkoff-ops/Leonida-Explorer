package com.leonida.explorer

import android.os.Bundle
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Color(0xFFFF55B8),
                secondary = Color(0xFF43DDE5),
                background = Color(0xFF10152B),
                surface = Color(0xFF191F3B)
            )) {
                Column(Modifier.fillMaxSize().background(Color(0xFF10152B))) {
                    Text("LEONIDA EXPLORER", color = Color(0xFFFF55B8),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(16.dp))
                    Text("Vice City • Leonida", color = Color(0xFF43DDE5),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                    AndroidView(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        factory = { context ->
                            WebView(context).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.databaseEnabled = true
                                settings.loadsImagesAutomatically = true
                                settings.blockNetworkImage = false
                                settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                webChromeClient = WebChromeClient()
                                webViewClient = WebViewClient()
                                loadUrl("file:///android_asset/map.html")
                            }
                        }
                    )
                    Text("Map data: Open GTA 6 Map contributors • CC BY 4.0",
                        color = Color.LightGray,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(12.dp))
                }
            }
        }
    }
}

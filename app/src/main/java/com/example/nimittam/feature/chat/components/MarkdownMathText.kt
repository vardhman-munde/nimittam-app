package com.example.nimittam.feature.chat.components

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONObject

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MarkdownMathText(
    text: String,
    isDark: Boolean,
    isStreaming: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    var contentHeightPx by remember { mutableIntStateOf(0) }
    var lastText by remember { mutableStateOf<String?>(null) }
    var wasStreaming by remember { mutableStateOf(false) }

    AndroidView(
        modifier = modifier
            .fillMaxWidth()
            .height(with(density) { contentHeightPx.toDp().coerceAtLeast(20.dp) }),
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = true
                setBackgroundColor(Color.TRANSPARENT)
                setLayerType(View.LAYER_TYPE_HARDWARE, null)

                addJavascriptInterface(object {
                    private val mainHandler = Handler(Looper.getMainLooper())

                    @JavascriptInterface
                    fun onContentHeight(height: Int) {
                        mainHandler.post {
                            if (height > 0) {
                                contentHeightPx = height
                            }
                        }
                    }

                    @JavascriptInterface
                    fun onLinkClicked(url: String) {
                        mainHandler.post {
                            try {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            } catch (_: Exception) { }
                        }
                    }
                }, "Android")

                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        if (url != null && url.endsWith("renderer.html")) {
                            if (text.isNotEmpty()) {
                                view?.evaluateJavascript(
                                    "render(${JSONObject.quote(text)}, $isDark)", null
                                )
                            }
                            lastText = text
                        }
                    }
                }

                loadUrl("file:///android_asset/renderer.html")
            }
        },
        update = { webView ->
            if (text.isEmpty()) return@AndroidView

            val prev = lastText
            lastText = text

            if (prev == null) {
                webView.evaluateJavascript(
                    "render(${JSONObject.quote(text)}, $isDark)", null
                )
            } else if (isStreaming && text.startsWith(prev) && text.length > prev.length) {
                val newPart = text.substring(prev.length)
                webView.evaluateJavascript(
                    "appendRawText(${JSONObject.quote(newPart)}, $isDark)", null
                )
            } else if (!isStreaming && wasStreaming) {
                webView.evaluateJavascript(
                    "finalRender($isDark)", null
                )
            } else if (prev != text) {
                webView.evaluateJavascript(
                    "render(${JSONObject.quote(text)}, $isDark)", null
                )
            }

            wasStreaming = isStreaming
        }
    )
}

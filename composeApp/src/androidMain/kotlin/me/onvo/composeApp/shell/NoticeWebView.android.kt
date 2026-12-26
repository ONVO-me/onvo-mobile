package me.onvo.composeApp.shell

import android.annotation.SuppressLint
import android.graphics.Color
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.viewinterop.AndroidView

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal actual fun NoticeWebView(
    url: String,
    onAction: (String) -> Unit,
    modifier: Modifier,
) {
    val act by rememberUpdatedState(onAction)
    val links by rememberUpdatedState(LocalUriHandler.current)
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                setBackgroundColor(Color.TRANSPARENT)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                addJavascriptInterface(NoticeBridge { action -> post { act(action) } }, "onvo")
                webViewClient =
                    object : WebViewClient() {
                        // The bridge is for this one page. Everything it links to opens where links open.
                        override fun shouldOverrideUrlLoading(
                            view: WebView,
                            request: WebResourceRequest,
                        ): Boolean {
                            if (!request.isForMainFrame || request.isRedirect) return false
                            if (request.hasGesture()) links.openUri(request.url.toString())
                            return true
                        }
                    }
                loadUrl(url)
            }
        },
        onRelease = { view ->
            view.removeJavascriptInterface("onvo")
            view.stopLoading()
            view.destroy()
        },
    )
}

/** `window.onvo` of the page. It can only open and close its own sheet. */
private class NoticeBridge(
    private val onAction: (String) -> Unit,
) {
    @JavascriptInterface
    fun close() = onAction("close")

    @JavascriptInterface
    fun showClose() = onAction("showClose")

    @JavascriptInterface
    fun hideClose() = onAction("hideClose")
}

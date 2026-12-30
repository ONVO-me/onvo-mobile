package me.onvo.composeApp.shell

import android.annotation.SuppressLint
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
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
import me.onvo.core.net.OnvoHosts
import org.koin.compose.koinInject

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal actual fun NoticeWebView(
    url: String,
    onAction: (String) -> Unit,
    modifier: Modifier,
) {
    val act by rememberUpdatedState(onAction)
    val links by rememberUpdatedState(LocalUriHandler.current)
    val hosts = koinInject<OnvoHosts>()
    AndroidView(
        modifier = modifier,
        factory = { context ->
            try {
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
                            // The bridge is strictly for ONVO site pages. Any off-site redirect is blocked;
                            // tapped links open externally.
                            override fun shouldOverrideUrlLoading(
                                view: WebView,
                                request: WebResourceRequest,
                            ): Boolean {
                                val uri = request.url
                                val address = uri.toString()
                                val scheme = uri.scheme?.lowercase()
                                val isOnvoSite = hosts.isSite(address)
                                if (!request.isForMainFrame) return !isOnvoSite
                                if (request.isRedirect) return !isOnvoSite
                                if (request.hasGesture() && (scheme == "https" || scheme == "http")) {
                                    links.openUri(address)
                                }
                                return true
                            }

                            override fun onRenderProcessGone(
                                view: WebView,
                                detail: RenderProcessGoneDetail,
                            ): Boolean {
                                view.removeJavascriptInterface("onvo")
                                (view.parent as? ViewGroup)?.removeView(view)
                                runCatching { view.destroy() }
                                act("close")
                                return true
                            }
                        }
                    loadUrl(url)
                }
            } catch (_: RuntimeException) {
                View(context).also { it.post { act("close") } }
            }
        },
        onRelease = { view ->
            if (view is WebView) {
                view.removeJavascriptInterface("onvo")
                view.stopLoading()
                view.destroy()
            }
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

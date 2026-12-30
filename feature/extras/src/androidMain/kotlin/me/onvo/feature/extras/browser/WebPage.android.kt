package me.onvo.feature.extras.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.http.SslError
import android.os.Build
import android.view.View
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

@Composable
internal actual fun WebPage(
    state: WebPageState,
    onOutside: (String) -> Unit,
    onRefused: () -> Unit,
    modifier: Modifier,
) {
    val outside by rememberUpdatedState(onOutside)
    val refused by rememberUpdatedState(onRefused)
    key(state.generation) {
        AndroidView(
            factory = { context ->
                try {
                    webView(context).apply {
                        webViewClient = PageClient(state, { outside(it) }, { refused() })
                        webChromeClient = PageChrome(state)
                        // Files are the business of a real browser, which asks where to put them.
                        setDownloadListener { url, _, _, _, _ -> if (WebRules.decide(url) is WebDecision.Load) outside(url) else refused() }
                        state.controls = controls(this)
                        state.start?.let { loadUrl(if (state.generation == 0) it else state.url) }
                    }
                } catch (_: RuntimeException) {
                    state.controls = null
                    state.problem = WebProblem.Crashed
                    state.isLoading = false
                    View(context)
                }
            },
            modifier = modifier,
            onRelease = { view ->
                state.controls = null
                if (view is WebView) {
                    view.stopLoading()
                    view.destroy()
                }
            },
        )
    }
}

// Pages of the web do not work without scripts. They get no bridge into the app.
@SuppressLint("SetJavaScriptEnabled")
private fun webView(context: Context) = WebView(context).apply {
    settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        allowFileAccess = false
        allowContentAccess = false
        setGeolocationEnabled(false)
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        javaScriptCanOpenWindowsAutomatically = false
        setSupportMultipleWindows(false)
        mediaPlaybackRequiresUserGesture = true
        useWideViewPort = true
        loadWithOverviewMode = true
        builtInZoomControls = true
        displayZoomControls = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) safeBrowsingEnabled = true
    }
    CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
}

private fun controls(view: WebView) = object : WebControls {
    override fun back() = view.goBack()

    override fun forward() = view.goForward()

    override fun reload() = view.reload()

    override fun stop() = view.stopLoading()
}

private class PageClient(
    private val state: WebPageState,
    private val onOutside: (String) -> Unit,
    private val onRefused: () -> Unit,
) : WebViewClient() {
    override fun shouldOverrideUrlLoading(
        view: WebView,
        request: WebResourceRequest,
    ): Boolean {
        val wanted = request.url.toString()
        // Frames inside of a page may only show other pages.
        if (!request.isForMainFrame) return WebRules.decide(wanted, hasGesture = false) !is WebDecision.Load
        when (val decision = WebRules.decide(wanted, request.hasGesture())) {
            is WebDecision.Load -> {
                if (decision.url == wanted) return false
                view.loadUrl(decision.url)
            }
            is WebDecision.Outside -> onOutside(decision.url)
            // Pages try to open other apps by themselves all the time. Only a tap deserves an answer.
            WebDecision.Refuse -> if (request.hasGesture()) onRefused()
        }
        return true
    }

    override fun onPageStarted(
        view: WebView,
        url: String,
        favicon: Bitmap?,
    ) {
        // Forms that are sent do not ask before.
        val isSafe = (WebRules.decide(url) as? WebDecision.Load)?.url == url || url == "about:blank"
        if (!isSafe) {
            view.stopLoading()
            state.problem = WebProblem.Refused
            state.isLoading = false
            return
        }
        state.problem = null
        state.isLoading = true
        state.progress = 0f
        state.title = ""
        show(view, url)
    }

    override fun onPageFinished(
        view: WebView,
        url: String,
    ) {
        state.isLoading = false
        show(view, url)
    }

    override fun doUpdateVisitedHistory(
        view: WebView,
        url: String,
        isReload: Boolean,
    ) = show(view, url)

    private fun show(
        view: WebView,
        url: String,
    ) {
        state.url = url
        state.canGoBack = view.canGoBack()
        state.canGoForward = view.canGoForward()
    }

    override fun onReceivedError(
        view: WebView,
        request: WebResourceRequest,
        error: WebResourceError,
    ) {
        if (!request.isForMainFrame) return
        state.problem = WebProblem.Unreachable
        state.isLoading = false
    }

    @SuppressLint("WebViewClientOnReceivedSslError")
    override fun onReceivedSslError(
        view: WebView,
        handler: SslErrorHandler,
        error: SslError,
    ) {
        handler.cancel()
        // The certificate of an advertisement says nothing about the page.
        if (error.url != view.url && error.url != state.url) return
        state.problem = WebProblem.Unsafe
        state.isLoading = false
    }

    /** Without an answer Android would end the whole app with the page. */
    override fun onRenderProcessGone(
        view: WebView,
        detail: RenderProcessGoneDetail,
    ): Boolean {
        state.controls = null
        state.problem = WebProblem.Crashed
        state.isLoading = false
        return true
    }
}

private class PageChrome(
    private val state: WebPageState,
) : WebChromeClient() {
    override fun onProgressChanged(
        view: WebView,
        newProgress: Int,
    ) {
        state.progress = newProgress / 100f
    }

    override fun onReceivedTitle(
        view: WebView,
        title: String?,
    ) {
        // Pages without a title send their address.
        state.title = title.orEmpty().takeIf { "://" !in it && it != state.host }.orEmpty()
    }

    override fun onPermissionRequest(request: PermissionRequest) = request.deny()

    override fun onGeolocationPermissionsShowPrompt(
        origin: String,
        callback: GeolocationPermissions.Callback,
    ) = callback.invoke(origin, false, false)
}

@Composable
internal actual fun BackInPage(
    isEnabled: Boolean,
    onBack: () -> Unit,
) = BackHandler(isEnabled, onBack)

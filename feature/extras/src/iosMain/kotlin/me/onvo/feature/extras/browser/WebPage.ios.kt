@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package me.onvo.feature.extras.browser

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.readValue
import platform.CoreGraphics.CGRectZero
import platform.Foundation.NSError
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequest
import platform.WebKit.WKNavigation
import platform.WebKit.WKNavigationAction
import platform.WebKit.WKNavigationActionPolicy
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.WebKit.WKWebsiteDataStore
import platform.darwin.NSObject

@Composable
internal actual fun WebPage(
    state: WebPageState,
    onOutside: (String) -> Unit,
    onRefused: () -> Unit,
    modifier: Modifier,
) {
    val latestOutside = rememberUpdatedState(onOutside)
    val latestRefused = rememberUpdatedState(onRefused)

    val webView =
        remember(state.generation) {
            val config =
                WKWebViewConfiguration().apply {
                    websiteDataStore = WKWebsiteDataStore.nonPersistentDataStore()
                }
            WKWebView(frame = CGRectZero.readValue(), configuration = config)
        }
    val delegate =
        remember(state, webView) {
            OnvoWebPageDelegate(
                state = state,
                onOutside = { latestOutside.value(it) },
                onRefused = { latestRefused.value() },
            )
        }

    DisposableEffect(webView, state) {
        webView.navigationDelegate = delegate
        state.controls =
            object : WebControls {
                override fun back() {
                    if (webView.canGoBack) webView.goBack()
                }

                override fun forward() {
                    if (webView.canGoForward) webView.goForward()
                }

                override fun reload() {
                    webView.reload()
                }

                override fun stop() {
                    webView.stopLoading()
                }
            }
        state.start?.let { startUrl ->
            val targetUrl = if (state.generation == 0) startUrl else state.url.ifBlank { startUrl }
            NSURL.URLWithString(targetUrl)?.let { webView.loadRequest(NSURLRequest.requestWithURL(it)) }
        }
        onDispose {
            state.controls = null
            webView.navigationDelegate = null
            webView.stopLoading()
        }
    }

    key(state.generation) {
        UIKitView(factory = { webView }, modifier = modifier)
    }
}

@Composable
internal actual fun BackInPage(
    isEnabled: Boolean,
    onBack: () -> Unit,
) = Unit

private class OnvoWebPageDelegate(
    private val state: WebPageState,
    private val onOutside: (String) -> Unit,
    private val onRefused: () -> Unit,
) : NSObject(), WKNavigationDelegateProtocol {
    override fun webView(
        webView: WKWebView,
        decidePolicyForNavigationAction: WKNavigationAction,
        decisionHandler: (WKNavigationActionPolicy) -> Unit,
    ) {
        val target = decidePolicyForNavigationAction.request.URL?.absoluteString.orEmpty()
        when (val decision = WebRules.decide(target)) {
            is WebDecision.Load -> decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyAllow)
            is WebDecision.Outside -> {
                onOutside(decision.url)
                decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyCancel)
            }
            WebDecision.Refuse -> {
                onRefused()
                decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyCancel)
            }
        }
    }

    @ObjCSignatureOverride
    override fun webView(
        webView: WKWebView,
        didStartProvisionalNavigation: WKNavigation?,
    ) {
        state.isLoading = true
        state.problem = null
        state.progress = 0.2f
    }

    @ObjCSignatureOverride
    override fun webView(
        webView: WKWebView,
        didFinishNavigation: WKNavigation?,
    ) {
        state.isLoading = false
        state.progress = 1f
        state.title = webView.title.orEmpty()
        state.url = webView.URL?.absoluteString ?: state.url
        state.canGoBack = webView.canGoBack
        state.canGoForward = webView.canGoForward
    }

    @ObjCSignatureOverride
    override fun webView(
        webView: WKWebView,
        didFailNavigation: WKNavigation?,
        withError: NSError,
    ) {
        state.isLoading = false
        if (withError.code != -999L) state.problem = WebProblem.Unreachable
    }

    @ObjCSignatureOverride
    override fun webView(
        webView: WKWebView,
        didFailProvisionalNavigation: WKNavigation?,
        withError: NSError,
    ) {
        state.isLoading = false
        if (withError.code != -999L) state.problem = WebProblem.Unreachable
    }

    override fun webViewWebContentProcessDidTerminate(webView: WKWebView) {
        state.isLoading = false
        state.problem = WebProblem.Crashed
    }
}

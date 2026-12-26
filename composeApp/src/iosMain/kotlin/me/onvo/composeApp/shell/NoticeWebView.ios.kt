@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package me.onvo.composeApp.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.readValue
import platform.CoreGraphics.CGRectZero
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequest
import platform.WebKit.WKNavigationAction
import platform.WebKit.WKNavigationActionPolicy
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.WebKit.WKWebsiteDataStore
import platform.darwin.NSObject

@Composable
internal actual fun NoticeWebView(
    url: String,
    onAction: (String) -> Unit,
    modifier: Modifier,
) {
    val latestAction = rememberUpdatedState(onAction)
    val webView =
        remember {
            val config =
                WKWebViewConfiguration().apply {
                    websiteDataStore = WKWebsiteDataStore.nonPersistentDataStore()
                }
            WKWebView(frame = CGRectZero.readValue(), configuration = config)
        }
    val delegate =
        remember(webView) {
            object : NSObject(), WKNavigationDelegateProtocol {
                override fun webView(
                    webView: WKWebView,
                    decidePolicyForNavigationAction: WKNavigationAction,
                    decisionHandler: (WKNavigationActionPolicy) -> Unit,
                ) {
                    val target = decidePolicyForNavigationAction.request.URL?.absoluteString.orEmpty()
                    if (target.startsWith("onvo://")) {
                        latestAction.value(target)
                        decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyCancel)
                    } else {
                        decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyAllow)
                    }
                }
            }
        }
    DisposableEffect(webView, url) {
        webView.navigationDelegate = delegate
        NSURL.URLWithString(url)?.let { webView.loadRequest(NSURLRequest.requestWithURL(it)) }
        onDispose {
            webView.navigationDelegate = null
            webView.stopLoading()
        }
    }
    UIKitView(factory = { webView }, modifier = modifier)
}

@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package me.onvo.composeApp.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.readValue
import me.onvo.core.net.OnvoHosts
import platform.CoreGraphics.CGRectZero
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequest
import platform.UIKit.UIApplication
import platform.WebKit.WKNavigationAction
import platform.WebKit.WKNavigationActionPolicy
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKNavigationTypeLinkActivated
import platform.WebKit.WKScriptMessage
import platform.WebKit.WKScriptMessageHandlerProtocol
import platform.WebKit.WKUserContentController
import platform.WebKit.WKUserScript
import platform.WebKit.WKUserScriptInjectionTime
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
    val bridge =
        remember {
            object : NSObject(), WKScriptMessageHandlerProtocol {
                override fun userContentController(
                    userContentController: WKUserContentController,
                    didReceiveScriptMessage: WKScriptMessage,
                ) {
                    val frame = didReceiveScriptMessage.frameInfo
                    val origin = frame.securityOrigin
                    if (!frame.mainFrame || origin.protocol.lowercase() != "https" || !OnvoHosts.isSite(origin.host.lowercase())) {
                        return
                    }
                    val action = didReceiveScriptMessage.body as? String ?: return
                    if (action in ALLOWED_ACTIONS) latestAction.value(action)
                }
            }
        }
    val webView =
        remember {
            val controller =
                WKUserContentController().apply {
                    addUserScript(
                        WKUserScript(
                            source = NOTICE_BRIDGE_SCRIPT,
                            injectionTime = WKUserScriptInjectionTime.WKUserScriptInjectionTimeAtDocumentStart,
                            forMainFrameOnly = true,
                        ),
                    )
                    addScriptMessageHandler(bridge, name = BRIDGE_NAME)
                }
            val config =
                WKWebViewConfiguration().apply {
                    websiteDataStore = WKWebsiteDataStore.nonPersistentDataStore()
                    userContentController = controller
                }
            WKWebView(frame = CGRectZero.readValue(), configuration = config).apply {
                opaque = false
            }
        }
    val delegate =
        remember(webView) {
            object : NSObject(), WKNavigationDelegateProtocol {
                override fun webView(
                    webView: WKWebView,
                    decidePolicyForNavigationAction: WKNavigationAction,
                    decisionHandler: (WKNavigationActionPolicy) -> Unit,
                ) {
                    val targetUrl = decidePolicyForNavigationAction.request.URL
                    val target = targetUrl?.absoluteString.orEmpty()
                    if (target.startsWith("onvo://")) {
                        latestAction.value(target)
                        decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyCancel)
                        return
                    }
                    val scheme = targetUrl?.scheme?.lowercase()
                    val host = targetUrl?.host?.lowercase()
                    val isOnvoSite = scheme == "https" && host != null && OnvoHosts.isSite(host)
                    if (decidePolicyForNavigationAction.navigationType == WKNavigationTypeLinkActivated) {
                        if (targetUrl != null && (scheme == "https" || scheme == "http")) {
                            UIApplication.sharedApplication.openURL(targetUrl, options = emptyMap<Any?, Any>(), completionHandler = null)
                        }
                        decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyCancel)
                        return
                    }
                    decisionHandler(
                        if (isOnvoSite || target == "about:blank") {
                            WKNavigationActionPolicy.WKNavigationActionPolicyAllow
                        } else {
                            WKNavigationActionPolicy.WKNavigationActionPolicyCancel
                        },
                    )
                }

                override fun webViewWebContentProcessDidTerminate(webView: WKWebView) {
                    latestAction.value("close")
                }
            }
        }
    DisposableEffect(webView) {
        onDispose {
            webView.navigationDelegate = null
            webView.stopLoading()
            webView.configuration.userContentController.removeScriptMessageHandlerForName(BRIDGE_NAME)
        }
    }
    DisposableEffect(webView, url) {
        webView.navigationDelegate = delegate
        val target = NSURL.URLWithString(url)
        val isAllowed = target?.scheme?.lowercase() == "https" && target.host?.lowercase()?.let(OnvoHosts::isSite) == true
        if (isAllowed && target != null) {
            webView.loadRequest(NSURLRequest.requestWithURL(target))
        } else {
            latestAction.value("close")
        }
        onDispose {
            webView.stopLoading()
        }
    }
    UIKitView(factory = { webView }, modifier = modifier)
}

private const val BRIDGE_NAME = "onvoNotice"
private val ALLOWED_ACTIONS = setOf("close", "showClose", "hideClose")
private const val NOTICE_BRIDGE_SCRIPT =
    """(() => {
      const h = webkit && webkit.messageHandlers && webkit.messageHandlers.onvoNotice;
      if (!h) return;
      const send = h.postMessage.bind(h);
      Object.defineProperty(window, 'onvo', {
        value: Object.freeze({
          close: () => send('close'),
          showClose: () => send('showClose'),
          hideClose: () => send('hideClose'),
        }),
        writable: false,
        configurable: false,
      });
    })();"""

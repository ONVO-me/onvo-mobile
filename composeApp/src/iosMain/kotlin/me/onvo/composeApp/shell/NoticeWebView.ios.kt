@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package me.onvo.composeApp.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.readValue
import kotlinx.coroutines.flow.SharedFlow
import me.onvo.core.net.OnvoHosts
import org.koin.compose.koinInject
import platform.CoreGraphics.CGRectZero
import platform.Foundation.NSError
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import platform.Foundation.setValue
import platform.UIKit.UIApplication
import platform.WebKit.WKNavigation
import platform.WebKit.WKNavigationAction
import platform.WebKit.WKNavigationActionPolicy
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKNavigationResponse
import platform.WebKit.WKNavigationResponsePolicy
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
    config: PageBridgeConfig,
    commands: SharedFlow<PageBridgeCommand>,
    onEvent: (PageBridgeEvent) -> Unit,
    modifier: Modifier,
) {
    val latestEvent = rememberUpdatedState(onEvent)
    val hosts = koinInject<OnvoHosts>()
    val script = remember(config) { buildPageBridgeScript(config, platform = "ios", isIos = true) }

    val bridge =
        remember(hosts) {
            object : NSObject(), WKScriptMessageHandlerProtocol {
                override fun userContentController(
                    userContentController: WKUserContentController,
                    didReceiveScriptMessage: WKScriptMessage,
                ) {
                    val frame = didReceiveScriptMessage.frameInfo
                    val origin = frame.securityOrigin
                    val originUrl = "${origin.protocol}://${origin.host}"
                    if (!frame.mainFrame || !hosts.isSite(originUrl)) return
                    val body = didReceiveScriptMessage.body as? Map<*, *> ?: return
                    when (body["type"] as? String) {
                        "close" -> latestEvent.value(PageBridgeEvent.Close)
                        "showClose" -> latestEvent.value(PageBridgeEvent.ShowClose)
                        "hideClose" -> latestEvent.value(PageBridgeEvent.HideClose)
                        "open" -> (body["url"] as? String)?.let { latestEvent.value(PageBridgeEvent.Open(it)) }
                        "haptic" -> latestEvent.value(PageBridgeEvent.HapticKind(body["kind"] as? String ?: "tap"))
                        "height" -> {
                            val h = (body["value"] as? NSNumber)?.floatValue ?: (body["value"] as? Number)?.toFloat()
                            if (h != null) latestEvent.value(PageBridgeEvent.ContentHeight(h))
                        }
                        "notifications" -> (body["id"] as? String)?.let { latestEvent.value(PageBridgeEvent.RequestNotifications(it)) }
                    }
                }
            }
        }

    val webView =
        remember(script) {
            val controller =
                WKUserContentController().apply {
                    addUserScript(
                        WKUserScript(
                            source = script,
                            injectionTime = WKUserScriptInjectionTime.WKUserScriptInjectionTimeAtDocumentStart,
                            forMainFrameOnly = true,
                        ),
                    )
                    addScriptMessageHandler(bridge, name = BRIDGE_NAME)
                }
            val wkConfig =
                WKWebViewConfiguration().apply {
                    websiteDataStore = WKWebsiteDataStore.nonPersistentDataStore()
                    userContentController = controller
                }
            WKWebView(frame = CGRectZero.readValue(), configuration = wkConfig).apply {
                opaque = false
            }
        }

    LaunchedEffect(commands, webView) {
        commands.collect { cmd ->
            when (cmd) {
                PageBridgeCommand.NotifyShown ->
                    webView.evaluateJavaScript("window.__onvoShown && window.__onvoShown();", completionHandler = null)
                is PageBridgeCommand.ResolveNotifications -> {
                    val safeId = cmd.callbackId.replace("'", "")
                    webView.evaluateJavaScript(
                        "window.__onvoResolve && window.__onvoResolve('$safeId', ${cmd.granted});",
                        completionHandler = null,
                    )
                }
            }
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
                        latestEvent.value(PageBridgeEvent.Open(target))
                        decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyCancel)
                        return
                    }
                    val scheme = targetUrl?.scheme?.lowercase()
                    val isOnvoSite = hosts.isSite(target)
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

                override fun webView(
                    webView: WKWebView,
                    decidePolicyForNavigationResponse: WKNavigationResponse,
                    decisionHandler: (WKNavigationResponsePolicy) -> Unit,
                ) {
                    val http = decidePolicyForNavigationResponse.response as? NSHTTPURLResponse
                    if (decidePolicyForNavigationResponse.forMainFrame && http != null && http.statusCode >= 400) {
                        latestEvent.value(PageBridgeEvent.Failed)
                        decisionHandler(WKNavigationResponsePolicy.WKNavigationResponsePolicyCancel)
                        return
                    }
                    decisionHandler(WKNavigationResponsePolicy.WKNavigationResponsePolicyAllow)
                }

                override fun webView(
                    webView: WKWebView,
                    didFinishNavigation: WKNavigation?,
                ) {
                    latestEvent.value(PageBridgeEvent.Loaded)
                }

                @ObjCSignatureOverride
                override fun webView(
                    webView: WKWebView,
                    didFailProvisionalNavigation: WKNavigation?,
                    withError: NSError,
                ) {
                    latestEvent.value(PageBridgeEvent.Failed)
                }

                @ObjCSignatureOverride
                override fun webView(
                    webView: WKWebView,
                    didFailNavigation: WKNavigation?,
                    withError: NSError,
                ) {
                    latestEvent.value(PageBridgeEvent.Failed)
                }

                override fun webViewWebContentProcessDidTerminate(webView: WKWebView) {
                    latestEvent.value(PageBridgeEvent.Failed)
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
    DisposableEffect(webView, url, config.language) {
        webView.navigationDelegate = delegate
        val target = NSURL.URLWithString(url)
        val isAllowed = target != null && hosts.isSite(url)
        if (isAllowed) {
            val request =
                NSMutableURLRequest.requestWithURL(target).apply {
                    setValue(config.language, forHTTPHeaderField = "Accept-Language")
                }
            webView.loadRequest(request)
        } else {
            latestEvent.value(PageBridgeEvent.Failed)
        }
        onDispose {
            webView.stopLoading()
        }
    }
    UIKitView(factory = { webView }, modifier = modifier)
}

private const val BRIDGE_NAME = "onvoNotice"

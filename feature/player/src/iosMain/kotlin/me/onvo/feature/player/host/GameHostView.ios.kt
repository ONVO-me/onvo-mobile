@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package me.onvo.feature.player.host

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.readValue
import platform.CoreGraphics.CGRectZero
import platform.Foundation.NSURL
import platform.WebKit.WKContentRuleListStore
import platform.WebKit.WKNavigationAction
import platform.WebKit.WKNavigationActionPolicy
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.WebKit.WKWebsiteDataStore
import platform.darwin.NSObject

/** Isolated HTML document ready to run inside [IosWebGameHost]. */
internal class IosGameDocument(
    val html: String,
    val title: String,
) : GameDocument {
    override fun close() = Unit
}

/**
 * Sandboxed iOS `WKWebView` game host matching ONVO 4.0 security rules (`apps/ios/README.md`):
 * - Non-persistent data store (zero ONVO auth tokens or shared cookies).
 * - Blocks all external network loads via `WKContentRuleList` AND `WKNavigationDelegate`;
 *   without the compiled content rule list, no game starts.
 */
internal class IosWebGameHost : GameHost {
    override var onStop: (() -> Unit)? = null
    override var presence: GameHost.Presence = GameHost.Presence.Covered
    override var isAsleep: Boolean = false

    private var document: IosGameDocument? = null
    override val hasPage: Boolean get() = document != null

    val webView: WKWebView =
        WKWebView(
            frame = CGRectZero.readValue(),
            configuration =
                WKWebViewConfiguration().apply {
                    websiteDataStore = WKWebsiteDataStore.nonPersistentDataStore()
                    allowsInlineMediaPlayback = true
                },
        ).apply {
            opaque = true
            scrollView.scrollEnabled = false
        }

    private val navGuard =
        object : NSObject(), WKNavigationDelegateProtocol {
            override fun webView(
                webView: WKWebView,
                decidePolicyForNavigationAction: WKNavigationAction,
                decisionHandler: (WKNavigationActionPolicy) -> Unit,
            ) {
                val url = decidePolicyForNavigationAction.request.URL?.absoluteString.orEmpty()
                val allowed = url == "about:blank" || url.startsWith("data:") || url.startsWith("onvo-game:")
                decisionHandler(
                    if (allowed) {
                        WKNavigationActionPolicy.WKNavigationActionPolicyAllow
                    } else {
                        WKNavigationActionPolicy.WKNavigationActionPolicyCancel
                    },
                )
            }

            override fun webViewWebContentProcessDidTerminate(webView: WKWebView) {
                onStop?.invoke()
            }
        }

    init {
        webView.navigationDelegate = navGuard
    }

    override fun load(document: GameDocument) {
        val doc = document as? IosGameDocument ?: return
        this.document = doc
        // Compile strict block-all-network WKContentRuleList BEFORE loading any game HTML.
        WKContentRuleListStore.defaultStore()?.compileContentRuleListForIdentifier(
            identifier = "me.onvo.play.block-network",
            encodedContentRuleList = BLOCK_ALL_NETWORK_RULES,
        ) { ruleList, _ ->
            if (ruleList == null) {
                onStop?.invoke()
                return@compileContentRuleListForIdentifier
            }
            webView.configuration.userContentController.removeAllContentRuleLists()
            webView.configuration.userContentController.addContentRuleList(ruleList)
            webView.loadHTMLString(doc.html, baseURL = NSURL.URLWithString("onvo-game://sandbox/"))
        }
    }

    override fun unload() {
        document?.close()
        document = null
        webView.stopLoading()
        webView.loadHTMLString("", baseURL = null)
    }

    override fun tearDown() {
        unload()
        webView.navigationDelegate = null
    }

    private companion object {
        const val BLOCK_ALL_NETWORK_RULES =
            """[{"trigger":{"url-filter":".*","resource-type":["document","image","style-sheet","script","font","raw","svg-document","media","popup","ping","fetch","websocket"]},"action":{"type":"block"}}]"""
    }
}

@Composable
actual fun GameHostView(
    host: GameHost,
    modifier: Modifier,
) {
    val iosHost = host as? IosWebGameHost
    if (iosHost != null) {
        UIKitView(
            factory = { iosHost.webView },
            modifier = modifier.fillMaxSize(),
        )
    } else {
        Box(modifier.fillMaxSize().background(Color.Black))
    }
}

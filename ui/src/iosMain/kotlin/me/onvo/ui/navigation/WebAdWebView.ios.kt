package me.onvo.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import io.github.nativra.ui.web.WebView
import io.github.nativra.ui.web.rememberWebViewState
import platform.WebKit.WKScriptMessage
import platform.WebKit.WKScriptMessageHandlerProtocol
import platform.WebKit.WKUserContentController
import platform.WebKit.WKUserScript
import platform.WebKit.WKUserScriptInjectionTime
import platform.darwin.NSObject

private const val ONVO_BRIDGE_NAME = "onvo"

private const val ONVO_BRIDGE_SHIM =
    """
    window.onvo = {
      close: function () { window.webkit.messageHandlers.onvo.postMessage({ action: 'close' }); },
      showClose: function () { window.webkit.messageHandlers.onvo.postMessage({ action: 'showClose' }); },
      hideClose: function () { window.webkit.messageHandlers.onvo.postMessage({ action: 'hideClose' }); }
    };
    """

private class OnvoIosScriptMessageHandler(
    private val onAction: (String) -> Unit,
) : NSObject(),
    WKScriptMessageHandlerProtocol {
    override fun userContentController(
        userContentController: WKUserContentController,
        didReceiveScriptMessage: WKScriptMessage,
    ) {
        val body = didReceiveScriptMessage.body as? Map<*, *> ?: return
        val action = body["action"] as? String ?: return
        onAction(action)
    }
}

@Composable
actual fun PlatformWebAdView(
    url: String,
    onBridgeAction: (String) -> Unit,
    modifier: Modifier,
) {
    val currentOnAction by rememberUpdatedState(onBridgeAction)
    val state = rememberWebViewState(url = url)
    val handler = remember { OnvoIosScriptMessageHandler { action -> currentOnAction(action) } }

    LaunchedEffect(state) {
        state.settings.javaScriptEnabled = true
        state.settings.iosSettings.allowsInlineMediaPlayback = true
    }

    WebView(
        state = state,
        modifier = modifier,
        captureBackPresses = false,
        onCreated = {
            val controller = state.webView?.configuration?.userContentController ?: return@WebView
            controller.removeScriptMessageHandlerForName(ONVO_BRIDGE_NAME)
            controller.addScriptMessageHandler(handler, name = ONVO_BRIDGE_NAME)
            controller.addUserScript(
                WKUserScript(
                    source = ONVO_BRIDGE_SHIM,
                    injectionTime = WKUserScriptInjectionTime.WKUserScriptInjectionTimeAtDocumentStart,
                    forMainFrameOnly = false,
                ),
            )
        },
        onDispose = {
            state.webView?.configuration?.userContentController?.removeScriptMessageHandlerForName(ONVO_BRIDGE_NAME)
        },
    )
}

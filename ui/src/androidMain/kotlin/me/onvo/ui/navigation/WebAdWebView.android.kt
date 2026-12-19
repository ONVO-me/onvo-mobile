package me.onvo.ui.navigation

import android.webkit.JavascriptInterface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import io.github.nativra.ui.web.WebView
import io.github.nativra.ui.web.rememberWebViewState

private class OnvoAndroidJsBridge(
    private val dispatch: (String) -> Unit,
) {
    @JavascriptInterface
    fun close() = dispatch("close")

    @JavascriptInterface
    fun showClose() = dispatch("showClose")

    @JavascriptInterface
    fun hideClose() = dispatch("hideClose")
}

@Composable
actual fun PlatformWebAdView(
    url: String,
    onBridgeAction: (String) -> Unit,
    modifier: Modifier,
) {
    val currentOnAction by rememberUpdatedState(onBridgeAction)
    val state = rememberWebViewState(url = url)
    LaunchedEffect(state) {
        state.settings.javaScriptEnabled = true
    }

    WebView(
        state = state,
        modifier = modifier,
        captureBackPresses = false,
        onCreated = {
            val view = state.webView ?: return@WebView
            view.settings.javaScriptEnabled = true
            view.addJavascriptInterface(
                OnvoAndroidJsBridge { action -> view.post { currentOnAction(action) } },
                "onvo",
            )
        },
        onDispose = {
            state.webView?.removeJavascriptInterface("onvo")
        },
    )
}

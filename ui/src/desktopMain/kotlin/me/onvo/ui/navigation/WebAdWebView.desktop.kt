package me.onvo.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import io.github.nativra.ui.web.WebView
import io.github.nativra.ui.web.rememberWebViewState

@Composable
actual fun PlatformWebAdView(
    url: String,
    onBridgeAction: (String) -> Unit,
    modifier: Modifier,
) {
    val state = rememberWebViewState(url = url)
    LaunchedEffect(state) {
        state.settings.javaScriptEnabled = true
        // Desktop WebView does not expose a synchronous native JS bridge; ensure the user can
        // always dismiss manual-close modals on Desktop.
        onBridgeAction("showClose")
    }

    WebView(
        state = state,
        modifier = modifier,
        captureBackPresses = false,
    )
}

package me.onvo.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Platform WebView built on Nativra `nativra-webview` that injects the `window.onvo` JS bridge
 * (`close()`, `showClose()`, `hideClose()`) for [WebAdModal].
 */
@Composable
expect fun PlatformWebAdView(
    url: String,
    onBridgeAction: (String) -> Unit,
    modifier: Modifier = Modifier,
)

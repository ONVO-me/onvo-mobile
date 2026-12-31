package me.onvo.composeApp.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.SharedFlow

/** The desktop build is a test bench without a web view. */
@Composable
internal actual fun NoticeWebView(
    url: String,
    config: PageBridgeConfig,
    commands: SharedFlow<PageBridgeCommand>,
    onEvent: (PageBridgeEvent) -> Unit,
    modifier: Modifier,
) {
    LaunchedEffect(url) { onEvent(PageBridgeEvent.Loaded) }
    Box(modifier, contentAlignment = Alignment.Center) { Text(url) }
}

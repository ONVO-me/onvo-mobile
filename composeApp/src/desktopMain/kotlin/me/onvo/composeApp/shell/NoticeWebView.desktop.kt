package me.onvo.composeApp.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/** The desktop build is a test bench without a web view. */
@Composable
internal actual fun NoticeWebView(
    url: String,
    onAction: (String) -> Unit,
    modifier: Modifier,
) = Box(modifier, contentAlignment = Alignment.Center) { Text(url) }

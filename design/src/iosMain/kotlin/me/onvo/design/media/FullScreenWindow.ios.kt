package me.onvo.design.media

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
internal actual fun FullScreenWindow(
    showsBars: Boolean,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) = Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false), content)

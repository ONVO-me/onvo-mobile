package me.onvo.design.media

import androidx.compose.runtime.Composable

/**
 * A window over everything, edge to edge and without an animation of its own.
 *
 * @param showsBars whether the bars of the system are visible.
 */
@Composable
internal expect fun FullScreenWindow(
    showsBars: Boolean,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
)

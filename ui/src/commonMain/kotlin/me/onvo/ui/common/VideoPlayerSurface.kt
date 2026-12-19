package me.onvo.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Pooled native video player surface (ExoPlayer on Android, AVPlayerViewController on iOS).
 * Players are remembered per [url] and released cleanly on dispose, fixing the iOS bug where
 * a new `AVPlayer` was constructed on every SwiftUI `body` evaluation.
 */
@Composable
expect fun VideoPlayerSurface(
    url: String,
    modifier: Modifier = Modifier,
)

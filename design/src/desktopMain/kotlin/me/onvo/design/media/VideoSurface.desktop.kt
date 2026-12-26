package me.onvo.design.media

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import me.onvo.platform.media.VideoPlayer

@Composable
internal actual fun PlatformVideoSurface(
    player: VideoPlayer,
    modifier: Modifier,
) = Unit

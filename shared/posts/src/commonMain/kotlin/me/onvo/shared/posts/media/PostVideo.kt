package me.onvo.shared.posts.media

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import me.onvo.design.media.MediaItem
import me.onvo.design.media.VideoEmbed

/** A video that plays without sound while it is on screen. A tap opens it full screen. */
@Composable
internal fun PostVideo(
    url: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    val item = remember(url, label) { MediaItem(url, label = label, isVideo = true, aspect = SHAPE) }
    VideoEmbed(item, modifier.widthIn(max = 560.dp).fillMaxWidth().aspectRatio(SHAPE))
}

/** A post does not say how large its video is, and rows must not jump. */
private const val SHAPE = 16f / 9f

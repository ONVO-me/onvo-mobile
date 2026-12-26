package me.onvo.shared.posts.media

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.pressable
import me.onvo.design.media.ImagePlaceholder
import me.onvo.design.media.MediaItem
import me.onvo.design.media.RemoteImage
import me.onvo.design.media.artEdge
import me.onvo.design.media.mediaViewerSource
import me.onvo.design.media.rememberMediaViewer
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme

/** Pictures stop growing here on tablets, where the words beside them do too. */
private val MOST_WIDTH = 560.dp

/**
 * A photo, a GIF or a drawing at the width of the words, in its own shape.
 *
 * @param settles at the top of its thread a picture takes its shape as soon as it is known. In a
 * list it waits for the next time, because the rows below would jump.
 */
@Composable
fun PostPicture(
    url: String,
    label: String,
    modifier: Modifier = Modifier,
    settles: Boolean = false,
) {
    val viewer = rememberMediaViewer()
    val item = remember(url, label) { MediaItem(url, label = label) }
    var shape by remember(url) { mutableStateOf(PhotoShapes.of(url)) }
    val ratio by animateFloatAsState(shape ?: PhotoShapes.UNKNOWN, OnvoTheme.motion.layout(), label = "shape")
    RemoteImage(
        url = url,
        label = label,
        modifier =
            modifier
                .widthIn(max = MOST_WIDTH)
                .fillMaxWidth()
                .aspectRatio(ratio)
                .mediaViewerSource(viewer, item.id, OnvoRadius.xl)
                .pressable(onClick = { viewer.open(listOf(item)) }, label = tr("media.openHint"))
                .clip(OnvoShape.xl)
                .artEdge(OnvoShape.xl),
        placeholder = ImagePlaceholder.Photo,
        onLoaded = { width, height ->
            val learned = PhotoShapes.learn(url, width, height)
            if (settles) shape = learned
        },
    )
}

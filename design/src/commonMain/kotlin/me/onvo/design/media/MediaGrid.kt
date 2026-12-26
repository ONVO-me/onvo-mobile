package me.onvo.design.media

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/**
 * The pictures of a post or a game, arranged like on the web: one alone, two side by side, and from
 * three on a large one over two small ones. More are counted on the last tile. A tap opens the
 * viewer at that picture.
 *
 * @param maxHeight of a single picture. A photo without a known shape takes all of it, because a
 *   feed must not move when it arrives.
 * @param viewer give your own to open the same viewer from other places of the screen.
 */
@Composable
fun MediaGrid(
    items: List<MediaItem>,
    modifier: Modifier = Modifier,
    maxHeight: Dp = 360.dp,
    viewer: MediaViewerState = rememberMediaViewer(),
) {
    if (items.isEmpty()) return
    val tile: @Composable (Int, Modifier, Dp) -> Unit = { index, place, radius ->
        GridTile(items, index, viewer, place, radius)
    }
    Column(modifier.clip(OnvoShape.xl), verticalArrangement = Arrangement.spacedBy(GAP)) {
        when (items.size) {
            1 -> tile(0, single(items[0].aspect, maxHeight), OnvoRadius.xl)
            2 ->
                GridRow {
                    tile(0, it.aspectRatio(0.9f), OnvoRadius.sm)
                    tile(1, it.aspectRatio(0.9f), OnvoRadius.sm)
                }
            else -> {
                tile(0, Modifier.fillMaxWidth().aspectRatio(CoverAspect.Wide), OnvoRadius.sm)
                GridRow {
                    tile(1, it.aspectRatio(CoverAspect.Wide), OnvoRadius.sm)
                    tile(2, it.aspectRatio(CoverAspect.Wide), OnvoRadius.sm)
                }
            }
        }
    }
}

private val GAP = 6.dp

/** The place of a picture that stands alone. */
internal fun single(
    aspect: Float?,
    maxHeight: Dp,
): Modifier = if (aspect == null) {
    Modifier.fillMaxWidth().height(maxHeight)
} else {
    // Very tall and very wide pictures are cut; the viewer shows them whole.
    Modifier.heightIn(max = maxHeight).aspectRatio(aspect.coerceIn(0.6f, 2.4f))
}

@Composable
private fun GridRow(content: @Composable (Modifier) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(GAP)) { content(Modifier.weight(1f)) }
}

@Composable
private fun GridTile(
    items: List<MediaItem>,
    index: Int,
    viewer: MediaViewerState,
    modifier: Modifier,
    radius: Dp,
) {
    val item = items[index]
    val standsForMore = items.size > 3 && index == 2
    val label = item.label ?: tr("media.photo")
    val count = trPlural("media.photos", items.size)
    val shape = RoundedCornerShape(radius)
    Box(
        modifier
            .mediaViewerSource(viewer, item.id, radius)
            .clip(shape)
            .pressable({ viewer.open(items, item.id) }, label = tr("media.openHint"), shape = shape)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                if (standsForMore) stateDescription = count
            },
    ) {
        RemoteImage(item.still, null, Modifier.fillMaxSize(), placeholder = ImagePlaceholder.Photo)
        Box(Modifier.fillMaxSize().artEdge(shape))
        if (item.isVideo) PlayMark(Modifier.align(Alignment.Center))
        if (standsForMore) PictureCount(count, Modifier.align(Alignment.BottomEnd))
    }
}

@Composable
private fun PictureCount(
    text: String,
    modifier: Modifier,
) {
    Row(
        modifier
            .padding(OnvoSpacing.sm)
            .heightIn(min = 28.dp)
            .background(Color.Black.copy(alpha = 0.62f), OnvoShape.pill)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(OnvoIcon.Image, null, size = 15.dp, tint = Color.White)
        Text(text, style = OnvoTheme.type.caption, color = Color.White, maxLines = 1)
    }
}

/** Says that a tap plays. */
@Composable
internal fun PlayMark(
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
) {
    Box(
        modifier.background(Color.Black.copy(alpha = 0.5f), OnvoShape.pill).padding(size * 0.25f),
        contentAlignment = Alignment.Center,
    ) {
        Icon(OnvoIcon.Play, null, isSolid = true, size = size * 0.5f, tint = Color.White)
    }
}

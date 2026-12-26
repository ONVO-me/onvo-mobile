package me.onvo.design.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize

/** Opens pictures and videos full screen. Make one per screen with [rememberMediaViewer]. */
@Stable
class MediaViewerState internal constructor() {
    internal class Request(
        val items: List<MediaItem>,
        val start: Int,
    )

    private class Source(
        val place: LayoutCoordinates,
        val radius: Dp,
    )

    internal var request by mutableStateOf<Request?>(null)
        private set

    /** The picture that is open. Its thumbnail is empty meanwhile, because it is the same picture. */
    internal var lifted by mutableStateOf<String?>(null)

    private val sources = HashMap<String, Source>()

    val isOpen: Boolean get() = request != null

    /** @param startId the picture to begin with. The first one when it is not in the list. */
    fun open(
        items: List<MediaItem>,
        startId: String? = null,
    ) {
        if (items.isEmpty()) return
        request = Request(items, items.indexOfFirst { it.id == startId }.coerceAtLeast(0))
    }

    /** Takes the viewer away at once. */
    fun close() {
        request = null
        lifted = null
    }

    internal fun place(
        id: String,
        place: LayoutCoordinates,
        radius: Dp,
    ) {
        sources[id] = Source(place, radius)
    }

    internal fun forget(id: String) {
        sources.remove(id)
    }

    /** Where a thumbnail is on the screen now, with its corner radius. Null when it is not there. */
    internal fun thumbnail(id: String): Pair<Rect, Dp>? {
        val source = sources[id]?.takeIf { it.place.isAttached } ?: return null
        val corner = source.place.positionOnScreen()
        if (corner == Offset.Unspecified) return null
        val rect = Rect(corner, source.place.size.toSize())
        return if (rect.width > 0 && rect.height > 0) rect to source.radius else null
    }
}

/**
 * A viewer for this screen. It draws nothing until [MediaViewerState.open] is called.
 *
 *     val viewer = rememberMediaViewer()
 *     Thumbnail(Modifier.mediaViewerSource(viewer, item.id).clickable { viewer.open(items, item.id) })
 */
@Composable
fun rememberMediaViewer(): MediaViewerState {
    val state = remember { MediaViewerState() }
    state.request?.let { MediaViewer(state, it) }
    return state
}

/** Marks the thumbnail that a picture of the viewer grows out of, and shrinks back into. */
fun Modifier.mediaViewerSource(
    viewer: MediaViewerState,
    id: String,
    radius: Dp = 0.dp,
): Modifier = composed {
    DisposableEffect(viewer, id) { onDispose { viewer.forget(id) } }
    onGloballyPositioned { viewer.place(id, it, radius) }.graphicsLayer { alpha = if (viewer.lifted == id) 0f else 1f }
}

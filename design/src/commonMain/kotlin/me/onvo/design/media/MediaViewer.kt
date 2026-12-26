package me.onvo.design.media

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import coil3.compose.LocalPlatformContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import me.onvo.design.controls.OnvoSheetHost
import me.onvo.design.controls.SystemBack
import me.onvo.design.controls.ToastCenter
import me.onvo.design.glass.GlassScene
import me.onvo.design.glass.glassSource
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoTheme

/**
 * Pictures and videos full screen: swipe between them, pinch or double-tap to zoom, pull down to
 * close, save and share. A picture grows out of its thumbnail and goes back into it.
 */
@Composable
internal fun MediaViewer(
    state: MediaViewerState,
    request: MediaViewerState.Request,
) {
    val scope = rememberCoroutineScope()
    val isCalm = LocalReduceMotion.current
    val pager = rememberPagerState(request.start) { request.items.size }
    val density = LocalDensity.current
    val movement = remember(request, density) { ViewerMovement(state, request.items, pager, scope, density, isCalm) }
    var showsControls by remember(request) { mutableStateOf(true) }

    FullScreenWindow(showsBars = showsControls, onDismiss = movement::close) {
        SystemBack(enabled = true, onProgress = movement::onBackProgress, onCancel = movement::settle, onBack = movement::close)
        // Black in both themes, like a cinema.
        OnvoTheme(isDark = true, language = LocalLanguage.current, reduceMotion = isCalm) {
            OnvoSheetHost(toasts = remember { ToastCenter() }) {
                MediaViewerPages(request.items, pager, movement, showsControls) { showsControls = !showsControls }
            }
        }
    }
    LaunchedEffect(movement) { movement.open() }
    HoldVideos()
    PrefetchNeighbours(request.items, pager)
}

@Composable
internal fun MediaViewerPages(
    items: List<MediaItem>,
    pager: PagerState,
    movement: ViewerMovement,
    showsControls: Boolean,
    onTap: () -> Unit,
) {
    val title = tr("media.photo")
    GlassScene(Modifier.fillMaxSize().onGloballyPositioned { movement.screen = it }.semantics { paneTitle = title }) {
        Box(Modifier.fillMaxSize().glassSource()) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = movement.shade }.background(Color.Black))
            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxSize(),
                pageSpacing = 16.dp,
                userScrollEnabled = !movement.isBusy,
                key = { items[it].id },
            ) { page ->
                ViewerPage(
                    item = items[page],
                    position = page,
                    count = items.size,
                    isCurrent = pager.settledPage == page,
                    showsControls = showsControls,
                    pull = movement,
                    onTap = onTap,
                    onAspect = { movement.learned(page, it) },
                    modifier = Modifier.graphicsLayer { if (page == pager.currentPage) movement.place(this) },
                )
            }
        }
        AnimatedVisibility(
            visible = showsControls,
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = movement.controls },
            enter = fadeIn(OnvoMotion.fade()),
            exit = fadeOut(OnvoMotion.fade()),
        ) {
            MediaViewerControls(items[pager.currentPage], pager.currentPage, items.size, onClose = movement::close)
        }
    }
}

/** The pages next to this one, so that a swipe already shows a sharp picture. */
@Composable
private fun PrefetchNeighbours(
    items: List<MediaItem>,
    pager: PagerState,
) {
    val context = LocalPlatformContext.current
    LaunchedEffect(items, pager, context) {
        snapshotFlow { pager.settledPage }.collectLatest { page ->
            val neighbours = listOf(page + 1, page - 1).mapNotNull { items.getOrNull(it)?.still }
            OnvoImages.prefetch(context, neighbours, ImageTarget.DETAIL_PIXELS, ImageTarget.DETAIL_PIXELS, fits = true)
        }
    }
}

/** Opening out of the thumbnail, following the finger, and closing. */
@Stable
internal class ViewerMovement(
    private val state: MediaViewerState,
    private val items: List<MediaItem>,
    private val pager: PagerState,
    private val scope: CoroutineScope,
    private val density: Density,
    private val isCalm: Boolean,
) : PullListener {
    private val progress = Animatable(0f)
    private var dragged by mutableStateOf(Offset.Zero)
    private var thumbnail by mutableStateOf<Pair<Rect, Float>?>(null)
    override var isClosing by mutableStateOf(false)
        private set

    private val pullDistance = with(density) { PULL_DISTANCE.toPx() }
    private val pullEnough = with(density) { PULL_ENOUGH.toPx() }
    private val fastEnough = with(density) { FAST_ENOUGH.toPx() }
    private val aspects = HashMap<Int, Float>()

    var screen: LayoutCoordinates? = null

    /** While the picture moves on its own or with the finger, the pages stay. */
    val isBusy: Boolean get() = isClosing || dragged != Offset.Zero

    private val pull: Float get() = (dragged.y / pullDistance).coerceIn(0f, 1f)
    private val shrunk: Float get() = 1 - pull * 0.25f
    val shade: Float get() = progress.value * (1 - pull * 0.85f)
    val controls: Float get() = (progress.value * 2 - 1).coerceIn(0f, 1f) * (1 - pull * 2).coerceIn(0f, 1f)

    fun learned(
        page: Int,
        aspect: Float,
    ) {
        aspects[page] = aspect
    }

    suspend fun open() {
        // The window has to be laid out before the way from the thumbnail is known.
        withFrameNanos { }
        thumbnail = findThumbnail()
        if (thumbnail != null) state.lifted = items[pager.currentPage].id
        progress.animateTo(1f, if (isCalm || thumbnail == null) OnvoMotion.fade() else OnvoMotion.layout())
        snapshotFlow { pager.currentPage }.collectLatest { state.lifted = items[it].id }
    }

    fun close() {
        if (isClosing) return
        isClosing = true
        scope.launch {
            thumbnail = findThumbnail()
            if (thumbnail == null) state.lifted = null
            progress.animateTo(0f, if (isCalm || thumbnail == null) OnvoMotion.fade() else OnvoMotion.layout())
            state.close()
        }
    }

    override fun onPull(by: Offset) {
        // The page is drawn smaller while it is pulled, and the finger is measured inside of it.
        if (!isClosing) dragged += by * shrunk
    }

    override fun onPullEnd(velocity: Offset) {
        if (dragged.y > pullEnough || velocity.y > fastEnough) close() else settle()
    }

    fun settle() {
        scope.launch {
            val from = dragged
            Animatable(1f).animateTo(0f, OnvoMotion.control()) { dragged = from * value }
            dragged = Offset.Zero
        }
    }

    /** The back gesture makes the picture smaller before it closes. */
    fun onBackProgress(share: Float) {
        if (!isClosing) dragged = Offset(0f, share * pullDistance * 0.5f)
    }

    fun place(layer: GraphicsLayerScope) = with(layer) {
        val start = thumbnail
        if (start == null) {
            alpha = progress.value
            scaleX = shrunk * (0.94f + 0.06f * progress.value)
            scaleY = scaleX
            translationX = dragged.x
            translationY = dragged.y
            return@with
        }
        val aspect = aspects[pager.currentPage] ?: items[pager.currentPage].aspect ?: (start.first.width / start.first.height)
        val way = ThumbnailTransform.at(progress.value, size, aspect, start.first, start.second, dragged, shrunk)
        scaleX = way.scale
        scaleY = way.scale
        translationX = way.offset.x
        translationY = way.offset.y
        if (progress.value < 1f) {
            clip = true
            shape = WindowShape(way.visible, way.radius)
        }
    }

    private fun findThumbnail(): Pair<Rect, Float>? {
        val screen = screen?.takeIf { it.isAttached } ?: return null
        val (rect, radius) = state.thumbnail(items[pager.currentPage].id) ?: return null
        val here = rect.translate(-screen.positionOnScreen())
        // A thumbnail that has scrolled away is no place to go back to.
        if (!here.overlaps(Rect(Offset.Zero, screen.size.toSize()))) return null
        return here to with(density) { radius.toPx() }
    }

    private companion object {
        val PULL_DISTANCE = 340.dp
        val PULL_ENOUGH = 110.dp

        /** Per second. */
        val FAST_ENOUGH = 900.dp
    }
}

private class WindowShape(
    private val part: Rect,
    private val radius: Float,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline = Outline.Rounded(RoundRect(part, CornerRadius(radius)))
}

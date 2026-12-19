package me.onvo.ui.feature.stories

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import io.github.nativra.cupertino.icons.CupertinoIcon
import io.github.nativra.cupertino.icons.CupertinoIcons
import io.github.nativra.ui.ExperimentalNativraUiApi
import io.github.nativra.ui.dialog.AdaptiveAlertDialog
import io.github.nativra.ui.dialog.AdaptiveBasicAlertDialog
import io.github.nativra.ui.dialog.uikit.AlertDialogIosAction
import io.github.nativra.ui.dialog.uikit.AlertDialogIosActionStyle
import io.github.nativra.ui.dialog.uikit.AlertDialogIosStyle
import io.github.nativra.ui.dialog.uikit.AlertDialogIosTextField
import io.github.nativra.ui.dialog.uikit.rememberAlertDialogIosProperties
import io.github.nativra.ui.dropdown.AdaptiveDropDown
import io.github.nativra.ui.dropdown.AdaptiveDropDownItem
import io.github.nativra.ui.uikit.UIKitImage
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.TimeSource
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.result.AppResult
import me.onvo.core.result.onFailure
import me.onvo.core.result.onSuccess
import me.onvo.core.time.RelativeTime
import me.onvo.domain.common.PageCursor
import me.onvo.domain.feature.stories.Story
import me.onvo.domain.feature.stories.StoryGroup
import me.onvo.domain.repository.StoriesRepository
import me.onvo.domain.repository.StoryDiscussion
import me.onvo.domain.repository.UserRepository
import me.onvo.platform.system.Haptics
import me.onvo.platform.system.ShareSheet
import me.onvo.presentation.feature.stories.StoriesViewModel
import me.onvo.presentation.feature.stories.countStoryComments
import me.onvo.presentation.feature.stories.groupStoriesByAuthor
import me.onvo.ui.common.Avatar
import me.onvo.ui.common.LocalAppLocale
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.autoDirection
import me.onvo.ui.common.tr
import me.onvo.ui.common.trNow
import me.onvo.ui.theme.GlassVariant
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoSpacing
import me.onvo.ui.theme.PlatformThemeAppearance
import me.onvo.ui.theme.onvoGlass
import org.koin.compose.koinInject

private const val STORY_DURATION_SECONDS = 5
private const val HOLD_THRESHOLD_MS = 220L
private const val MAX_STORY_CAPTION_CHARS = 300
private const val ONVO_STORY_WEB_BASE = "https://onvo.me/story/"

private enum class StoryDragAxis { Horizontal, Vertical }

private enum class ActiveStorySheet { Comments, Viewers, Likers }

/**
 * Canonical web share URL for a story (fixes iOS bug #16 where Share sent the profile URL).
 */
fun storyShareUrl(storyId: String): String = "$ONVO_STORY_WEB_BASE$storyId"

/**
 * Full-screen Instagram-style story viewer bound to the shared [StoriesViewModel].
 */
@Composable
fun StoryViewerScreen(
    viewModel: StoriesViewModel,
    startGroupIndex: Int,
    onDismiss: () -> Unit,
    onOpenProfile: (usernameOrId: String) -> Unit = {},
    onReport: (storyId: String) -> Unit = {},
    onShareStory: ((Story) -> Unit)? = null,
    onOpenLikers: ((Story) -> Unit)? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val groups = state.groups
    if (groups.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    StoryViewerContent(
        groups = groups,
        startGroupIndex = startGroupIndex,
        currentUserId = state.currentUserId,
        onDismiss = onDismiss,
        onOpenProfile = onOpenProfile,
        onReport = onReport,
        onShareStory = onShareStory,
        onOpenLikers = onOpenLikers,
        onLoadMore = { viewModel.loadMore() },
        onMarkSeen = { storyId -> viewModel.markSeen(storyId) },
        onToggleLike = { story -> viewModel.toggleLike(story.id) },
        onEditCaption = { storyId, caption -> viewModel.editCaption(storyId, caption) },
        onDeleteStory = { storyId -> viewModel.deleteStory(storyId) },
    )
}

/**
 * Standalone seeded [StoryViewerScreen] used by Profile story rings and [StoryDeepLinkRoot].
 */
@Composable
fun StoryViewerScreen(
    seed: ImmutableList<Story>,
    startGroupIndex: Int = 0,
    onDismiss: () -> Unit,
    onOpenProfile: (usernameOrId: String) -> Unit = {},
    onReport: (storyId: String) -> Unit = {},
    onShareStory: ((Story) -> Unit)? = null,
    storiesRepository: StoriesRepository = koinInject(),
    storyDiscussion: StoryDiscussion = koinInject(),
    userRepository: UserRepository = koinInject(),
    dispatchers: DispatcherProvider = koinInject(),
) {
    var localStories by remember(seed) { mutableStateOf(seed) }
    val groups = remember(localStories) { groupStoriesByAuthor(localStories) }
    val currentUser by userRepository.currentUser.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()

    if (groups.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    StoryViewerContent(
        groups = groups,
        startGroupIndex = startGroupIndex,
        currentUserId = currentUser?.user?.id?.takeIf(String::isNotBlank),
        onDismiss = onDismiss,
        onOpenProfile = onOpenProfile,
        onReport = onReport,
        onShareStory = onShareStory,
        onOpenLikers = null,
        onLoadMore = {},
        onMarkSeen = { storyId ->
            localStories = localStories.map { s ->
                if (s.id == storyId) s.copy(viewerHasViewed = true) else s
            }.toPersistentList()
            scope.launch {
                runCatching { withContext(dispatchers.io) { storiesRepository.markViewed(storyId) } }
            }
        },
        onToggleLike = { story ->
            val wasLiked = story.viewerHasLiked
            val targetLiked = !wasLiked
            localStories = localStories.map { s ->
                if (s.id == story.id) {
                    s.copy(
                        viewerHasLiked = targetLiked,
                        likeCount = (s.likeCount + if (targetLiked) 1 else -1).coerceAtLeast(0),
                    )
                } else {
                    s
                }
            }.toPersistentList()
            val result = withContext(dispatchers.io) {
                if (targetLiked) storiesRepository.like(story.id) else storiesRepository.unlike(story.id)
            }
            when (result) {
                is AppResult.Success -> AppResult.success(targetLiked)
                is AppResult.Failure -> {
                    localStories = localStories.map { s ->
                        if (s.id == story.id) {
                            s.copy(viewerHasLiked = wasLiked, likeCount = story.likeCount)
                        } else {
                            s
                        }
                    }.toPersistentList()
                    result
                }
            }
        },
        onEditCaption = { storyId, caption ->
            val trimmed = caption.trim()
            val result = withContext(dispatchers.io) { storyDiscussion.editCaption(storyId, trimmed) }
            result.onSuccess {
                val normalized = trimmed.ifEmpty { null }
                localStories = localStories.map { s ->
                    if (s.id == storyId) s.copy(caption = normalized) else s
                }.toPersistentList()
            }
            result
        },
        onDeleteStory = { storyId ->
            val result = withContext(dispatchers.io) { storiesRepository.delete(storyId) }
            result.onSuccess {
                localStories = localStories.filterNot { it.id == storyId }.toPersistentList()
            }
            result
        },
    )
}

@OptIn(ExperimentalNativraUiApi::class)
@Composable
private fun StoryViewerContent(
    groups: ImmutableList<StoryGroup>,
    startGroupIndex: Int,
    currentUserId: String?,
    onDismiss: () -> Unit,
    onOpenProfile: (usernameOrId: String) -> Unit,
    onReport: (storyId: String) -> Unit,
    onShareStory: ((Story) -> Unit)?,
    onOpenLikers: ((Story) -> Unit)?,
    onLoadMore: () -> Unit,
    onMarkSeen: (String) -> Unit,
    onToggleLike: suspend (Story) -> AppResult<Boolean, *>,
    onEditCaption: suspend (String, String) -> AppResult<Unit, *>,
    onDeleteStory: suspend (String) -> AppResult<Unit, *>,
    storiesRepository: StoriesRepository = koinInject(),
    storyDiscussion: StoryDiscussion = koinInject(),
    haptics: Haptics = koinInject(),
    shareSheet: ShareSheet = koinInject(),
    dispatchers: DispatcherProvider = koinInject(),
) {
    PlatformThemeAppearance(dark = true)

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var groupIndex by remember { mutableIntStateOf(startGroupIndex.coerceIn(0, groups.lastIndex)) }
    if (groupIndex > groups.lastIndex) {
        groupIndex = groups.lastIndex.coerceAtLeast(0)
    }
    var subIndex by remember { mutableIntStateOf(0) }
    var progress by remember { mutableFloatStateOf(0f) }

    val dragXAnim = remember { Animatable(0f) }
    val dragYAnim = remember { Animatable(0f) }
    var dragAxis by remember { mutableStateOf<StoryDragAxis?>(null) }
    var holdPaused by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var appBackgrounded by remember { mutableStateOf(false) }

    var activeSheet by remember { mutableStateOf<ActiveStorySheet?>(null) }
    var showCaptionEdit by remember { mutableStateOf(false) }
    var captionDraft by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }

    val commentCounts = remember { mutableStateMapOf<String, Int>() }
    val viewCounts = remember { mutableStateMapOf<String, Int>() }
    val loadedStoryIds = remember { mutableStateMapOf<String, Boolean>() }

    // Pause monotonic timer whenever the app moves to background (fixes iOS bug #16).
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> appBackgrounded = true
                Lifecycle.Event.ON_RESUME -> appBackgrounded = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val activeGroup = groups.getOrNull(groupIndex)
    val clampedSub = activeGroup?.let { subIndex.coerceIn(0, (it.stories.size - 1).coerceAtLeast(0)) } ?: 0
    if (clampedSub != subIndex) subIndex = clampedSub
    val currentStory = activeGroup?.stories?.getOrNull(subIndex)
    val isOwn = currentUserId != null && activeGroup?.authorId == currentUserId
    val imageReady = currentStory?.let { loadedStoryIds[it.id] == true } ?: true

    val isPaused = !imageReady ||
        appBackgrounded ||
        holdPaused ||
        menuExpanded ||
        dragAxis != null ||
        activeSheet != null ||
        showCaptionEdit ||
        confirmDelete

    val latestPaused by rememberUpdatedState(isPaused)
    val latestGroups by rememberUpdatedState(groups)

    fun advance(delta: Int) {
        val g = latestGroups.getOrNull(groupIndex) ?: return
        val next = subIndex + delta
        if (next < 0) return
        if (next >= g.stories.size) {
            if (groupIndex + 1 < latestGroups.size) {
                subIndex = 0
                progress = 0f
                groupIndex += 1
            } else {
                onDismiss()
            }
            return
        }
        subIndex = next
        progress = 0f
    }

    // Load more author groups as viewer nears the end of the loaded feed.
    LaunchedEffect(groupIndex, groups.size) {
        if (groups.isNotEmpty() && groupIndex >= groups.size - 3) {
            onLoadMore()
        }
    }

    // Monotonic 5-second timer (no tick drift; pauses cleanly without resetting).
    LaunchedEffect(groupIndex, subIndex, currentStory?.id) {
        val story = currentStory ?: return@LaunchedEffect
        onMarkSeen(story.id)
        progress = 0f
        val duration = STORY_DURATION_SECONDS.seconds
        var accumulated = Duration.ZERO
        var segmentStart = TimeSource.Monotonic.markNow()
        var wasPaused = latestPaused

        while (accumulated < duration) {
            delay(16L)
            val nowPaused = latestPaused
            if (nowPaused) {
                if (!wasPaused) {
                    accumulated += segmentStart.elapsedNow()
                }
                wasPaused = true
            } else {
                if (wasPaused) {
                    segmentStart = TimeSource.Monotonic.markNow()
                    wasPaused = false
                }
                val total = accumulated + segmentStart.elapsedNow()
                progress = (total / duration).toFloat().coerceIn(0f, 1f)
                if (total >= duration) {
                    accumulated = duration
                }
            }
        }
        advance(1)
    }

    // Live comment & viewer counts (re-fetched when a sheet closes, matching iOS).
    suspend fun refreshCounts(storyId: String, own: Boolean) {
        withContext(dispatchers.io) {
            storyDiscussion.comments(storyId).onSuccess { list ->
                commentCounts[storyId] = countStoryComments(list)
            }
            if (own) {
                storiesRepository.fetchStoryViews(storyId, PageCursor.FirstPage).onSuccess { page ->
                    viewCounts[storyId] = max(page.totalCount, page.viewers.size)
                }
            }
        }
    }

    LaunchedEffect(currentStory?.id, isOwn) {
        val sid = currentStory?.id ?: return@LaunchedEffect
        if (commentCounts[sid] == null || (isOwn && viewCounts[sid] == null)) {
            refreshCounts(sid, isOwn)
        }
    }

    var previousSheet by remember { mutableStateOf<ActiveStorySheet?>(null) }
    LaunchedEffect(activeSheet) {
        if (previousSheet != null && activeSheet == null) {
            val sid = currentStory?.id
            if (sid != null) refreshCounts(sid, isOwn)
        }
        previousSheet = activeSheet
    }

    val chromeVisible = dragAxis == null
    val chromeAlpha by animateFloatAsState(
        targetValue = if (chromeVisible) 1f else 0f,
        animationSpec = tween(200),
        label = "storyChromeAlpha",
    )
    val chromeOffsetY by animateDpAsState(
        targetValue = if (chromeVisible) 0.dp else 28.dp,
        animationSpec = tween(200),
        label = "storyChromeOffsetY",
    )

    val dragY = dragYAnim.value
    val dragX = dragXAnim.value
    val scaleDenomPx = with(density) { 600.dp.toPx() }
    val bgDenomPx = with(density) { 480.dp.toPx() }
    val dismissDistPx = with(density) { 140.dp.toPx() }
    val dismissVelPx = with(density) { 1200.dp.toPx() }
    val slopPx = with(density) { 12.dp.toPx() }
    val actionZoneBottomPx = with(density) { 96.dp.toPx() }

    val dragScale = if (dragY > 0f) max(0.86f, 1f - dragY / scaleDenomPx) else 1f
    val bgOpacity = if (dragY > 0f) max(0f, 1f - dragY / bgDenomPx) else 1f
    val dragCorner = if (dragY > 0f) 24.dp else 0.dp

    val windowStart = max(0, groupIndex - 1)
    val windowEnd = min(groups.lastIndex, groupIndex + 1)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = bgOpacity)),
    ) {
        val widthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val heightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

        // 3-page sliding window + unified gesture arbitration (tap, 0.22s hold-pause,
        // locked horizontal user paging, locked vertical scale/dim/radius dismiss).
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = dragScale
                    scaleY = dragScale
                    translationY = dragY
                }
                .clip(RoundedCornerShape(dragCorner))
                .clipToBounds()
                .pointerInput(groups.size, widthPx, heightPx, layoutDirection) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startPos = down.position
                        var lockedAxis: StoryDragAxis? = null
                        var held = false
                        val velocityTracker = VelocityTracker()
                        velocityTracker.addPosition(down.uptimeMillis, down.position)

                        // Immediately pause while finger is down; mark held past 220ms.
                        holdPaused = true
                        val holdJob = scope.launch {
                            delay(HOLD_THRESHOLD_MS)
                            held = true
                        }

                        var totalDx = 0f
                        var totalDy = 0f
                        var upPosition = startPos
                        var cancelled = false

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                    ?: event.changes.firstOrNull()
                                    ?: break

                                if (!change.pressed) {
                                    upPosition = change.position
                                    break
                                }

                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                totalDx = change.position.x - startPos.x
                                totalDy = change.position.y - startPos.y

                                if (lockedAxis == null) {
                                    val dist = max(abs(totalDx), abs(totalDy))
                                    if (dist >= slopPx) {
                                        holdJob.cancel()
                                        holdPaused = false
                                        lockedAxis = if (abs(totalDx) >= abs(totalDy)) {
                                            StoryDragAxis.Horizontal
                                        } else {
                                            StoryDragAxis.Vertical
                                        }
                                        dragAxis = lockedAxis
                                    }
                                }

                                when (lockedAxis) {
                                    StoryDragAxis.Vertical -> {
                                        change.consume()
                                        val clampedY = max(0f, totalDy)
                                        scope.launch { dragYAnim.snapTo(clampedY) }
                                    }

                                    StoryDragAxis.Horizontal -> {
                                        change.consume()
                                        val atStart = groupIndex == 0 && totalDx > 0f
                                        val atEnd = groupIndex >= latestGroups.lastIndex && totalDx < 0f
                                        val effectiveDx = if (atStart || atEnd) totalDx * 0.3f else totalDx
                                        scope.launch { dragXAnim.snapTo(effectiveDx) }
                                    }

                                    null -> Unit
                                }
                            }
                        } catch (e: CancellationException) {
                            cancelled = true
                            throw e
                        } finally {
                            holdJob.cancel()
                            holdPaused = false
                        }

                        if (!cancelled) {
                            val vel = velocityTracker.calculateVelocity()
                            when (lockedAxis) {
                                StoryDragAxis.Vertical -> {
                                    if (dragYAnim.value > dismissDistPx || vel.y > dismissVelPx) {
                                        dragAxis = null
                                        onDismiss()
                                    } else {
                                        dragAxis = null
                                        scope.launch {
                                            dragYAnim.animateTo(
                                                targetValue = 0f,
                                                animationSpec = spring(
                                                    dampingRatio = 0.82f,
                                                    stiffness = Spring.StiffnessMediumLow,
                                                ),
                                            )
                                        }
                                    }
                                }

                                StoryDragAxis.Horizontal -> {
                                    val threshold = widthPx * 0.22f
                                    var target = groupIndex
                                    if (totalDx <= -threshold && groupIndex < latestGroups.lastIndex) {
                                        target += 1
                                    } else if (totalDx >= threshold && groupIndex > 0) {
                                        target -= 1
                                    }
                                    if (target != groupIndex) {
                                        val deltaPages = target - groupIndex
                                        groupIndex = target
                                        subIndex = 0
                                        progress = 0f
                                        val startOffset = dragXAnim.value + deltaPages * widthPx
                                        scope.launch {
                                            dragXAnim.snapTo(startOffset)
                                            dragXAnim.animateTo(
                                                targetValue = 0f,
                                                animationSpec = tween(250, easing = FastOutSlowInEasing),
                                            )
                                        }
                                    } else {
                                        scope.launch {
                                            dragXAnim.animateTo(
                                                targetValue = 0f,
                                                animationSpec = tween(250, easing = FastOutSlowInEasing),
                                            )
                                        }
                                    }
                                    dragAxis = null
                                }

                                null -> {
                                    // Quick tap (not held past 0.22s and above the 96dp action bar zone).
                                    if (!held && upPosition.y < heightPx - actionZoneBottomPx) {
                                        val isLeadingHalf = if (layoutDirection == LayoutDirection.Rtl) {
                                            upPosition.x >= widthPx / 2f
                                        } else {
                                            upPosition.x < widthPx / 2f
                                        }
                                        advance(if (isLeadingHalf) -1 else 1)
                                    }
                                }
                            }
                        }
                    }
                },
        ) {
            for (index in windowStart..windowEnd) {
                val pageGroup = groups[index]
                val isCurrentPage = index == groupIndex
                val pageSubIndex = if (isCurrentPage) subIndex else 0
                val pageProgress = if (isCurrentPage) progress else 0f
                val pageOffsetX = ((index - groupIndex) * widthPx + dragX).roundToInt()

                UserStoryPage(
                    group = pageGroup,
                    subIndex = pageSubIndex,
                    progress = pageProgress,
                    onImageLoaded = { sid -> loadedStoryIds[sid] = true },
                    onOpenProfile = {
                        val target = pageGroup.authorUsername.ifBlank { pageGroup.authorId }
                        onOpenProfile(target)
                    },
                    onClose = onDismiss,
                    modifier = Modifier
                        .fillMaxSize()
                        .offset { IntOffset(x = pageOffsetX, y = 0) },
                )
            }
        }

        // Bottom caption (fixes iOS bug #16) + two Liquid Glass action bar capsules.
        if (currentStory != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .alpha(chromeAlpha)
                    .offset(y = chromeOffsetY)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.60f)),
                        ),
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = OnvoSpacing.md)
                    .padding(top = OnvoSpacing.lg, bottom = OnvoSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
            ) {
                val caption = currentStory.caption?.trim()
                if (!caption.isNullOrEmpty()) {
                    StoryCaptionOverlay(caption = caption)
                }

                StoryActionBar(
                    story = currentStory,
                    isOwn = isOwn,
                    commentCount = commentCounts[currentStory.id] ?: 0,
                    viewCount = viewCounts[currentStory.id] ?: currentStory.viewCount,
                    menuExpanded = menuExpanded,
                    onMenuExpandedChange = { menuExpanded = it },
                    onLike = {
                        haptics.medium()
                        scope.launch {
                            onToggleLike(currentStory).onFailure {
                                ToastCenter.error(trNow("toast.networkError"))
                            }
                        }
                    },
                    onComments = { activeSheet = ActiveStorySheet.Comments },
                    onViewers = { activeSheet = ActiveStorySheet.Viewers },
                    onLikes = {
                        menuExpanded = false
                        if (onOpenLikers != null) {
                            onOpenLikers(currentStory)
                        } else {
                            activeSheet = ActiveStorySheet.Likers
                        }
                    },
                    onEditCaption = {
                        menuExpanded = false
                        captionDraft = currentStory.caption.orEmpty()
                        showCaptionEdit = true
                    },
                    onDelete = {
                        menuExpanded = false
                        confirmDelete = true
                    },
                    onShare = {
                        menuExpanded = false
                        if (onShareStory != null) {
                            onShareStory(currentStory)
                        } else {
                            val url = storyShareUrl(currentStory.id)
                            scope.launch {
                                shareSheet.shareUrl(
                                    url = url,
                                    subject = currentStory.authorUsername.takeIf(String::isNotBlank)?.let { "@$it" },
                                )
                            }
                        }
                    },
                    onReport = {
                        menuExpanded = false
                        onReport(currentStory.id)
                    },
                )
            }
        }
    }

    // Single sheet host (matches iOS single enum-driven `.sheet(item:)`).
    if (currentStory != null) {
        when (activeSheet) {
            ActiveStorySheet.Comments -> StoryCommentsSheet(
                storyId = currentStory.id,
                onDismiss = { activeSheet = null },
                onOpenProfile = { target ->
                    activeSheet = null
                    onOpenProfile(target)
                },
            )

            ActiveStorySheet.Viewers -> StoryViewersSheet(
                storyId = currentStory.id,
                onDismiss = { activeSheet = null },
                onOpenProfile = { target ->
                    activeSheet = null
                    onOpenProfile(target)
                },
            )

            ActiveStorySheet.Likers -> StoryLikersSheet(
                storyId = currentStory.id,
                onDismiss = { activeSheet = null },
                onOpenProfile = { target ->
                    activeSheet = null
                    onOpenProfile(target)
                },
            )

            null -> Unit
        }
    }

    // Edit caption dialog — native UIAlertController with UITextField on iOS, Material AlertDialog elsewhere.
    if (showCaptionEdit && currentStory != null) {
        val editTitle = tr("stories.editCaption")
        val captionLabel = tr("stories.captionLabel")
        val saveLabel = tr("common.save")
        val cancelLabel = tr("common.cancel")
        val saveAction: () -> Unit = {
            if (captionDraft.length > MAX_STORY_CAPTION_CHARS) {
                ToastCenter.error(trNow("stories.captionTooLong"))
            } else {
                showCaptionEdit = false
                val targetId = currentStory.id
                val nextCaption = captionDraft
                scope.launch {
                    onEditCaption(targetId, nextCaption).onFailure {
                        ToastCenter.error(trNow("toast.networkError"))
                    }
                }
            }
        }

        AdaptiveBasicAlertDialog(
            onDismissRequest = { showCaptionEdit = false },
            iosProperties = rememberAlertDialogIosProperties(
                title = editTitle,
                style = AlertDialogIosStyle.Alert,
                actions = listOf(
                    AlertDialogIosAction(
                        title = cancelLabel,
                        style = AlertDialogIosActionStyle.Cancel,
                        onClick = { showCaptionEdit = false },
                    ),
                    AlertDialogIosAction(
                        title = saveLabel,
                        style = AlertDialogIosActionStyle.Default,
                        onClick = saveAction,
                        isPreferred = true,
                    ),
                ),
                textFields = listOf(
                    AlertDialogIosTextField(
                        placeholder = captionLabel,
                        initialValue = captionDraft,
                        onValueChange = { captionDraft = it },
                    ),
                ),
            ),
        ) {
            Surface(
                shape = AlertDialogDefaults.shape,
                color = AlertDialogDefaults.containerColor,
                tonalElevation = AlertDialogDefaults.TonalElevation,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(OnvoSpacing.xl),
                    verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
                ) {
                    Text(
                        text = editTitle,
                        style = OnvoFont.headline,
                        color = AlertDialogDefaults.titleContentColor,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xs)) {
                        OutlinedTextField(
                            value = captionDraft,
                            onValueChange = { captionDraft = it.take(MAX_STORY_CAPTION_CHARS + 1) },
                            placeholder = { Text(captionLabel) },
                            textStyle = OnvoFont.subheadline.autoDirection(),
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (captionDraft.length >= MAX_STORY_CAPTION_CHARS - 50) {
                            Text(
                                text = "${captionDraft.length}/$MAX_STORY_CAPTION_CHARS",
                                style = OnvoFont.caption2,
                                color = if (captionDraft.length > MAX_STORY_CAPTION_CHARS) {
                                    OnvoColor.destructive
                                } else {
                                    OnvoColor.secondaryLabel
                                },
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm, Alignment.End),
                    ) {
                        TextButton(onClick = { showCaptionEdit = false }) {
                            Text(cancelLabel)
                        }
                        TextButton(onClick = saveAction) {
                            Text(saveLabel)
                        }
                    }
                }
            }
        }
    }

    // Delete story confirmation dialog — native UIAlertController on iOS.
    if (confirmDelete && currentStory != null) {
        AdaptiveAlertDialog(
            onConfirm = {
                confirmDelete = false
                val targetId = currentStory.id
                scope.launch {
                    onDeleteStory(targetId).onSuccess {
                        onDismiss()
                    }.onFailure {
                        ToastCenter.error(trNow("toast.networkError"))
                    }
                }
            },
            onDismiss = { confirmDelete = false },
            confirmText = tr("inbox.delete"),
            dismissText = tr("common.cancel"),
            title = tr("stories.deleteConfirm"),
            text = "",
            iosConfirmButtonStyle = AlertDialogIosActionStyle.Destructive,
            iosDismissButtonStyle = AlertDialogIosActionStyle.Cancel,
        )
    }
}

@Composable
private fun StoryCaptionOverlay(
    caption: String,
    modifier: Modifier = Modifier,
) {
    var expanded by remember(caption) { mutableStateOf(false) }
    Text(
        text = caption,
        style = OnvoFont.subheadline.autoDirection(),
        color = Color.White,
        maxLines = if (expanded) Int.MAX_VALUE else 4,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
            .padding(horizontal = OnvoSpacing.xs),
    )
}

@OptIn(ExperimentalNativraUiApi::class)
@Composable
private fun StoryActionBar(
    story: Story,
    isOwn: Boolean,
    commentCount: Int,
    viewCount: Int,
    menuExpanded: Boolean,
    onMenuExpandedChange: (Boolean) -> Unit,
    onLike: () -> Unit,
    onComments: () -> Unit,
    onViewers: () -> Unit,
    onLikes: () -> Unit,
    onEditCaption: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    onReport: () -> Unit,
) {
    val likesLabel = tr("post.likes")
    val editLabel = tr("stories.editCaption")
    val deleteLabel = tr("inbox.delete")
    val shareLabel = tr("stories.shareTitle")
    val reportLabel = tr("report.title")

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Capsule 1: Like button.
        Box(
            modifier = Modifier
                .height(48.dp)
                .clip(CircleShape)
                .onvoGlass(variant = GlassVariant.Regular, shape = CircleShape)
                .clickable(role = Role.Button, onClick = onLike)
                .padding(horizontal = OnvoSpacing.md),
            contentAlignment = Alignment.Center,
        ) {
            StoryIconCount(
                iconCode = if (story.viewerHasLiked) CupertinoIcons.heartFill else CupertinoIcons.heart,
                count = story.likeCount,
                tint = if (story.viewerHasLiked) OnvoColor.likeActive else Color.White,
                contentDescription = tr("stories.like"),
            )
        }

        // Capsule 2: Comments, Viewers (own story only), and 3-dot native menu.
        Row(
            modifier = Modifier
                .height(48.dp)
                .clip(CircleShape)
                .onvoGlass(variant = GlassVariant.Regular, shape = CircleShape)
                .padding(horizontal = OnvoSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .clickable(role = Role.Button, onClick = onComments),
                contentAlignment = Alignment.Center,
            ) {
                StoryIconCount(
                    iconCode = CupertinoIcons.bubbleLeft,
                    count = commentCount,
                    tint = Color.White,
                    contentDescription = tr("stories.comments"),
                )
            }

            if (isOwn) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .clickable(role = Role.Button, onClick = onViewers),
                    contentAlignment = Alignment.Center,
                ) {
                    StoryIconCount(
                        iconCode = CupertinoIcons.eye,
                        count = viewCount,
                        tint = Color.White,
                        contentDescription = tr("stories.viewers"),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .width(28.dp)
                    .fillMaxHeight()
                    .clickable(role = Role.Button, onClick = { onMenuExpandedChange(true) }),
                contentAlignment = Alignment.Center,
            ) {
                CupertinoIcon(
                    iconCode = CupertinoIcons.ellipsis,
                    size = 20.dp,
                    tint = Color.White,
                    contentDescription = tr("post.menu"),
                )

                val iosItems = if (isOwn) {
                    listOf(
                        AdaptiveDropDownItem(
                            title = likesLabel,
                            iosIcon = UIKitImage.SystemName("heart"),
                            onClick = onLikes,
                        ),
                        AdaptiveDropDownItem(
                            title = editLabel,
                            iosIcon = UIKitImage.SystemName("pencil"),
                            onClick = onEditCaption,
                        ),
                        AdaptiveDropDownItem(
                            title = deleteLabel,
                            iosIcon = UIKitImage.SystemName("trash"),
                            isDestructive = true,
                            onClick = onDelete,
                        ),
                    )
                } else {
                    listOf(
                        AdaptiveDropDownItem(
                            title = shareLabel,
                            iosIcon = UIKitImage.SystemName("square.and.arrow.up"),
                            onClick = onShare,
                        ),
                        AdaptiveDropDownItem(
                            title = reportLabel,
                            iosIcon = UIKitImage.SystemName("flag"),
                            isDestructive = true,
                            onClick = onReport,
                        ),
                    )
                }

                AdaptiveDropDown(
                    expanded = menuExpanded,
                    onDismissRequest = { onMenuExpandedChange(false) },
                    iosItems = iosItems,
                ) {
                    if (isOwn) {
                        DropdownMenuItem(
                            text = { Text(likesLabel) },
                            leadingIcon = { CupertinoIcon(CupertinoIcons.heart, size = 18.dp) },
                            onClick = onLikes,
                        )
                        DropdownMenuItem(
                            text = { Text(editLabel) },
                            leadingIcon = { CupertinoIcon(CupertinoIcons.pencil, size = 18.dp) },
                            onClick = onEditCaption,
                        )
                        DropdownMenuItem(
                            text = { Text(deleteLabel, color = OnvoColor.destructive) },
                            leadingIcon = {
                                CupertinoIcon(
                                    CupertinoIcons.trash,
                                    size = 18.dp,
                                    tint = OnvoColor.destructive,
                                )
                            },
                            onClick = onDelete,
                        )
                    } else {
                        DropdownMenuItem(
                            text = { Text(shareLabel) },
                            leadingIcon = { CupertinoIcon(CupertinoIcons.squareArrowUp, size = 18.dp) },
                            onClick = onShare,
                        )
                        DropdownMenuItem(
                            text = { Text(reportLabel, color = OnvoColor.destructive) },
                            leadingIcon = {
                                CupertinoIcon(
                                    CupertinoIcons.flag,
                                    size = 18.dp,
                                    tint = OnvoColor.destructive,
                                )
                            },
                            onClick = onReport,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StoryIconCount(
    iconCode: Int,
    count: Int,
    tint: Color,
    contentDescription: String,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            CupertinoIcon(
                iconCode = iconCode,
                size = 20.dp,
                tint = tint,
                contentDescription = contentDescription,
            )
        }
        if (count > 0) {
            Text(
                text = count.toString(),
                style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
            )
        }
    }
}

@OptIn(ExperimentalTime::class)
@Composable
private fun UserStoryPage(
    group: StoryGroup,
    subIndex: Int,
    progress: Float,
    onImageLoaded: (String) -> Unit,
    onOpenProfile: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val story = group.stories.getOrNull(subIndex)
    val locale = LocalAppLocale.current

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        if (story != null) {
            var loadFailed by remember(story.id) { mutableStateOf(false) }
            var loaded by remember(story.id) { mutableStateOf(false) }
            val resolvedUrl = remember(story.mediaUrl) { resolveStoryImageUrl(story.mediaUrl) }

            if (!loaded && !loadFailed) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.White.copy(alpha = 0.06f)),
                )
            }

            AsyncImage(
                model = resolvedUrl,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
                onState = { state ->
                    when (state) {
                        is AsyncImagePainter.State.Success -> {
                            loaded = true
                            loadFailed = false
                            onImageLoaded(story.id)
                        }

                        is AsyncImagePainter.State.Error -> {
                            loadFailed = true
                            onImageLoaded(story.id)
                        }

                        else -> Unit
                    }
                },
            )

            if (loadFailed) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CupertinoIcon(
                        iconCode = CupertinoIcons.photo,
                        size = 44.dp,
                        tint = Color.White.copy(alpha = 0.4f),
                        contentDescription = null,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent),
                        ),
                    )
                    .statusBarsPadding()
                    .padding(horizontal = OnvoSpacing.md)
                    .padding(top = OnvoSpacing.sm, bottom = OnvoSpacing.lg),
            ) {
                // Segmented progress bars (3dp height, 4dp spacing).
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (i in group.stories.indices) {
                        val fraction = when {
                            i < subIndex -> 1f
                            i == subIndex -> progress.coerceIn(0f, 1f)
                            else -> 0f
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.3f)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(fraction)
                                    .clip(CircleShape)
                                    .background(Color.White),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(OnvoSpacing.sm))

                // Header: avatar + username + relative time + close button.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(role = Role.Button, onClick = onOpenProfile),
                        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val displayName = group.authorFullname.ifBlank { group.authorUsername }
                        Avatar(
                            url = group.authorAvatarUrl,
                            name = displayName,
                            size = 34.dp,
                        )
                        Text(
                            text = group.authorUsername.ifBlank { displayName },
                            style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val timeLabel = story.relativeTime?.takeIf(String::isNotBlank)
                            ?: RelativeTime.short(instant = story.createdAt, locale = locale.code)
                        if (timeLabel.isNotBlank()) {
                            Text(
                                text = timeLabel,
                                style = OnvoFont.caption1,
                                color = Color.White.copy(alpha = 0.7f),
                                maxLines = 1,
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clickable(role = Role.Button, onClick = onClose),
                        contentAlignment = Alignment.Center,
                    ) {
                        CupertinoIcon(
                            iconCode = CupertinoIcons.xmark,
                            size = 16.dp,
                            tint = Color.White,
                            contentDescription = tr("stories.close"),
                        )
                    }
                }
            }
        }
    }
}

private fun resolveStoryImageUrl(raw: String): String {
    if (raw.startsWith("http://") || raw.startsWith("https://") || raw.startsWith("data:")) {
        return raw
    }
    return if (raw.startsWith("/")) "https://onvo.me$raw" else "https://onvo.me/$raw"
}

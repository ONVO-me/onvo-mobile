package me.onvo.feature.stories.viewer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.PrefetchImages
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.GameRef
import me.onvo.domain.stories.Story
import me.onvo.shared.people.handle

/** What leads out of the viewer. */
internal class StoryExits(
    val onClose: () -> Unit = {},
    val onProfile: (String) -> Unit = {},
    val onLink: (String) -> Unit = {},
    val onShare: (Story) -> Unit = {},
    val onSignIn: () -> Unit = {},
)

/**
 * Plays stories on the whole screen. Taps step, a held finger pauses, swipes change the person,
 * close the viewer or open what people said.
 *
 * @param backProgress how far the back gesture of the system is.
 * @param isReading TalkBack is on. It gets actions instead of gestures, and all the time it needs.
 */
@Composable
internal fun StoryScreen(
    state: StoryViewerState,
    motion: StoryMotion,
    clock: () -> Long,
    onIntent: (StoryViewerIntent) -> Unit,
    exits: StoryExits,
    modifier: Modifier = Modifier,
    isReading: Boolean = false,
    backProgress: () -> Float = { 0f },
    game: @Composable (Story, GameRef) -> Unit,
) {
    val density = LocalDensity.current
    val closeWay = with(density) { 320.dp.toPx() }
    Box(
        modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(
                    Color.Black,
                    alpha = (motion.open * (1f - maxOf(motion.pull(closeWay), backProgress() * 0.5f) * 0.9f)).coerceIn(0f, 1f),
                )
            },
    ) {
        val playback = state.playback
        if (playback == null) {
            StoryNotice(state, { onIntent(StoryViewerIntent.Load) }, exits, Modifier.graphicsLayer { alpha = motion.open.coerceIn(0f, 1f) })
        } else {
            Playing(state, playback, motion, clock, onIntent, exits, isReading, backProgress, closeWay, game)
        }
    }
}

@Composable
private fun BoxScope.Playing(
    state: StoryViewerState,
    playback: StoryPlayback,
    motion: StoryMotion,
    clock: () -> Long,
    onIntent: (StoryViewerIntent) -> Unit,
    exits: StoryExits,
    isReading: Boolean,
    backProgress: () -> Float,
    closeWay: Float,
    game: @Composable (Story, GameRef) -> Unit,
) {
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val focusManager = LocalFocusManager.current
    val focus = remember { FocusRequester() }
    val keys = remember { FocusRequester() }
    var isWriting by remember { mutableStateOf(false) }
    var barHeight by remember { mutableIntStateOf(0) }
    var place by remember { mutableStateOf(Rect.Zero) }
    val controls = { if (motion.isHeld && !isReading) 0f else motion.controls }

    LaunchedEffect(isWriting) { onIntent(StoryViewerIntent.Pause(StoryPause.Writing, isWriting)) }
    LaunchedEffect(isReading) { onIntent(StoryViewerIntent.Pause(StoryPause.ScreenReader, isReading)) }
    LaunchedEffect(Unit) { keys.requestFocus() }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(barsOfTheSystem())
            .focusRequester(keys)
            .storyKeys(isRtl, playback, onIntent)
            .focusable(),
    ) {
        val layout = StoryLayout.of(DpSize(maxWidth, maxHeight), with(density) { barHeight.toDp() }.coerceAtLeast(64.dp))
        val width = with(density) { layout.card.width.toPx() }
        val cardLeft = with(density) { (if (isRtl) maxWidth - layout.start - layout.card.width else layout.start).toPx() }
        // The next ones are there before their turn.
        PrefetchImages(state.ahead(3), layout.card)
        val touches =
            rememberTouches(state, motion, width, density, isRtl, isWriting, onIntent, exits, { cardLeft }, { focusManager.clearFocus() })
        val cardModifier =
            Modifier
                .align(Alignment.TopStart)
                .padding(start = layout.start, top = layout.top)
                .size(layout.card)
        Box(
            Modifier
                .fillMaxSize()
                .then(if (isReading) Modifier else Modifier.pointerInput(touches) { storyTouches(touches) }),
        ) {
            StoryPages(
                playback,
                state.before,
                state.after,
                motion,
                width,
                cardModifier
                    .onGloballyPositioned { place = it.boundsInWindow() }
                    .graphicsLayer { motion.place(this, place, OnvoRadius.card.toPx(), closeWay, backProgress()) },
            ) { stop, isCurrent ->
                val story = state.stories[stop.id] ?: return@StoryPages
                StoryCard(
                    story = story,
                    art = state.art[story.id],
                    playback = playback,
                    isOwn = state.isOwn(story),
                    isOver = state.isOver(story.id),
                    clock = clock,
                    controls = controls,
                    actions =
                        StoryCardActions(
                            onReady = { onIntent(StoryViewerIntent.Ready(it)) },
                            onReload = { onIntent(StoryViewerIntent.Reload) },
                            onProfile = { exits.onProfile(story.user.handle) },
                            onPerson = exits.onProfile,
                            onLink = exits.onLink,
                            onPause = { onIntent(StoryViewerIntent.Pause(StoryPause.Button, it)) },
                            onMenu = { onIntent(StoryViewerIntent.Show(StoryPanel.Menu)) },
                            spoken = { if (isCurrent) spokenActions(state, it, onIntent, exits) else emptyList() },
                        ),
                    modifier = Modifier.fillMaxSize(),
                    game = game,
                )
            }
            // The words of an answer are read over the picture.
            AnimatedVisibility(isWriting, cardModifier, enter = OnvoTheme.motion.appear, exit = OnvoTheme.motion.disappear) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f), OnvoShape.card))
            }
        }
        if (layout.hasArrows && !isReading) Arrows(layout, state, onIntent, controls)
        val story = state.story
        if (story != null) {
            val barPlace =
                if (layout.isBeside) {
                    Modifier.align(Alignment.BottomEnd).width(layout.bar)
                } else {
                    Modifier.align(Alignment.BottomCenter).widthIn(max = 560.dp)
                }
            Column(
                barPlace
                    .windowInsetsPadding(imeAboveBars())
                    .graphicsLayer { alpha = controls() * (1f - motion.pull(closeWay) * 2f).coerceIn(0f, 1f) },
            ) {
                AnimatedVisibility(
                    isWriting && state.draft.isEmpty() && !isReading,
                    enter = OnvoTheme.motion.rise,
                    exit = OnvoTheme.motion.sink,
                ) {
                    QuickReactions(!state.isSending, { onIntent(StoryViewerIntent.React(it)) }, Modifier.padding(bottom = OnvoSpacing.xs))
                }
                StoryBar(
                    story,
                    state,
                    isWriting,
                    focus,
                    onIntent,
                    exits.onShare,
                    exits.onSignIn,
                    exits.onClose,
                    Modifier
                        .onFocusChanged { isWriting = it.hasFocus && state.isMember && !state.isOwn(story) && !state.isOver(story.id) }
                        // The card keeps its size while somebody writes a long answer.
                        .onSizeChanged { if (!isWriting) barHeight = it.height },
                )
            }
        }
    }
}

/** Everything but the keyboard, which the bar follows and the card does not. */
@Composable
private fun barsOfTheSystem(): WindowInsets = WindowInsets.statusBars.union(WindowInsets.navigationBars).union(WindowInsets.displayCutout)

/** What the keyboard covers beyond the bar of the system, which is taken care of already. */
@Composable
private fun imeAboveBars(): WindowInsets {
    val density = LocalDensity.current
    val left = (WindowInsets.ime.getBottom(density) - WindowInsets.navigationBars.getBottom(density)).coerceAtLeast(0)
    return WindowInsets(bottom = left)
}

/** Arrows, space and Escape of a keyboard. */
private fun Modifier.storyKeys(
    isRtl: Boolean,
    playback: StoryPlayback,
    onIntent: (StoryViewerIntent) -> Unit,
): Modifier = onKeyEvent { event ->
    if (StoryPause.Writing in playback.pauses) return@onKeyEvent false
    val intent =
        when (event.key) {
            Key.DirectionLeft -> if (isRtl) StoryViewerIntent.Next else StoryViewerIntent.Back
            Key.DirectionRight -> if (isRtl) StoryViewerIntent.Back else StoryViewerIntent.Next
            Key.Spacebar -> StoryViewerIntent.Pause(StoryPause.Button, StoryPause.Button !in playback.pauses)
            Key.DirectionUp -> StoryViewerIntent.OpenBelow
            else -> return@onKeyEvent false
        }
    if (event.type == KeyEventType.KeyDown) onIntent(intent)
    true
}

/** The way through the stories for a pointer, next to the card. The arrows turn around in Arabic by themselves. */
@Composable
private fun BoxScope.Arrows(
    layout: StoryLayout,
    state: StoryViewerState,
    onIntent: (StoryViewerIntent) -> Unit,
    controls: () -> Float,
) {
    val middle =
        Modifier.align(Alignment.TopStart).padding(top = layout.top + layout.card.height / 2 - 24.dp).graphicsLayer {
            alpha =
                controls()
        }
    val gap = OnvoSpacing.lg
    Box(middle.padding(start = layout.arrowBefore(gap))) {
        IconButton(
            OnvoIcon.ChevronLeft,
            tr("stories.prev"),
            { onIntent(StoryViewerIntent.Back) },
            surface = IconButtonSurface.GlassClear,
            enabled = state.before != null || (state.playback?.placeInSeries ?: 0) > 0,
            size = 48.dp,
        )
    }
    Box(middle.padding(start = layout.arrowAfter(gap))) {
        IconButton(OnvoIcon.ChevronRight, tr("stories.next"), {
            onIntent(StoryViewerIntent.Next)
        }, surface = IconButtonSurface.GlassClear, size = 48.dp)
    }
}

/** The pictures that are needed soon, in both directions of the row. */
private fun StoryViewerState.ahead(count: Int): List<String?> {
    val playback = playback ?: return emptyList()
    val next = playback.order.drop(playback.index + 1).take(count)
    return (next + listOfNotNull(after, before)).distinct().map { stories[it.id]?.imageUrl ?: art[it.id] }
}

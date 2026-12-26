package me.onvo.design.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.Haptic
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.Label
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme

enum class SwipeTone {
    /** Neutral: archive, mute, mark as read. */
    Quiet,

    /** The one friendly thing, such as reply or accept. */
    Action,
    Danger,
}

/** Something that can be done to a row by swiping it aside. */
@Immutable
data class SwipeAction(
    val title: String,
    val icon: OnvoIcon,
    val tone: SwipeTone = SwipeTone.Quiet,
    val onAction: () -> Unit,
)

/**
 * A row with actions behind it. Swiping towards the start of the line shows the [end] actions, the
 * other way the [start] ones. With [allowsFullSwipe] a long swipe runs the outermost action at
 * once, which can be felt before the finger lifts. Keep that for things that can be undone.
 *
 * Give the tap of the row to [onClick]: then TalkBack finds the actions in the menu of the same
 * element. A content that is tappable by itself puts [SwipeActionsScope.swipeActions] on that part.
 */
@Composable
fun SwipeActions(
    modifier: Modifier = Modifier,
    start: ImmutableList<SwipeAction> = persistentListOf(),
    end: ImmutableList<SwipeAction> = persistentListOf(),
    enabled: Boolean = true,
    allowsFullSwipe: Boolean = false,
    surface: Color = OnvoTheme.colors.canvas,
    onLongClick: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable SwipeActionsScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val motion = OnvoTheme.motion
    val state = remember(scope) { SwipeState(scope) }
    val button = with(LocalDensity.current) { BUTTON.toPx() }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    state.spec = motion.layout()
    state.startWidth = button * start.size
    state.endWidth = button * end.size
    // Only one row is open at a time, and none stays open that has nothing to offer.
    LaunchedEffect(OpenSwipe.row) { if (OpenSwipe.row !== state) state.close() }
    LaunchedEffect(enabled) { if (!enabled) state.close() }
    DisposableEffect(state) { onDispose { if (OpenSwipe.row === state) OpenSwipe.row = null } }
    val scopeOfRow = remember(start, end) { SwipeActionsScope(start + end) }
    Box(modifier.fillMaxWidth().onSizeChanged { state.width = it.width.toFloat() }) {
        SwipeBackdrop(state, start, end)
        Box(
            Modifier
                // This offset turns around by itself in Arabic. What a finger does is in pixels of the screen.
                .offset { IntOffset(state.offset.value.roundToInt(), 0) }
                .draggable(
                    rememberDraggableState { delta ->
                        val wasFar = state.isFar
                        state.drag(if (isRtl) -delta else delta, allowsFullSwipe)
                        if (allowsFullSwipe && wasFar != state.isFar) haptics.thud()
                    },
                    Orientation.Horizontal,
                    enabled = enabled && (start.isNotEmpty() || end.isNotEmpty()),
                    onDragStarted = { OpenSwipe.row = state },
                    onDragStopped = { velocity ->
                        val side = if (state.offset.value > 0) start else end
                        if (allowsFullSwipe && state.isFar) {
                            state.close()
                            side.firstOrNull()?.onAction?.invoke()
                        } else {
                            state.settle(if (isRtl) -velocity else velocity)
                        }
                    },
                ).background(surface)
                .then(
                    if (onClick == null) {
                        Modifier
                    } else {
                        with(scopeOfRow) {
                            // A tap on an open row closes it first.
                            Modifier
                                .pressableRow(
                                    onLongClick = onLongClick,
                                ) { if (state.isOpen) state.close() else onClick() }
                                .swipeActions()
                        }
                    },
                ),
        ) { scopeOfRow.content() }
    }
}

@Stable
class SwipeActionsScope internal constructor(
    private val actions: List<SwipeAction>,
) {
    /** Offers the actions in the TalkBack menu of the element. */
    fun Modifier.swipeActions(): Modifier = semantics {
        customActions =
            actions.map { action ->
                CustomAccessibilityAction(action.title) {
                    action.onAction()
                    true
                }
            }
    }
}

/** Buttons behind the row. TalkBack has them as actions of the row, so it skips them here. */
@Composable
private fun BoxScope.SwipeBackdrop(
    state: SwipeState,
    start: ImmutableList<SwipeAction>,
    end: ImmutableList<SwipeAction>,
) {
    val side by remember {
        derivedStateOf {
            if (state.offset.value > 0.5f) {
                1
            } else if (state.offset.value < -0.5f) {
                -1
            } else {
                0
            }
        }
    }
    if (side == 0) return
    val isStart = side > 0
    val actions = if (isStart) start else end
    Row(
        Modifier.matchParentSize().clearAndSetSemantics {},
        if (isStart) Arrangement.Start else Arrangement.End,
    ) {
        // The first action lies on the outside, where a full swipe ends.
        val shown = if (isStart) actions else actions.reversed()
        shown.forEach { action ->
            val isOutermost = action === actions.first()
            SwipeButton(action, isPicked = isOutermost && state.isFar, isQuiet = !isOutermost && state.isFar) {
                state.close()
                action.onAction()
            }
        }
    }
}

@Composable
private fun SwipeButton(
    action: SwipeAction,
    isPicked: Boolean,
    isQuiet: Boolean,
    onClick: () -> Unit,
) {
    val colors = OnvoTheme.colors
    val (ink, surface) =
        when (action.tone) {
            SwipeTone.Quiet -> colors.text to colors.fill
            SwipeTone.Action -> colors.onAction to colors.action
            SwipeTone.Danger -> colors.danger to colors.dangerSoft
        }
    Column(
        Modifier
            .width(BUTTON)
            .fillMaxHeight()
            .padding(horizontal = 3.dp, vertical = 4.dp)
            .graphicsLayer { alpha = if (isQuiet) 0.35f else 1f }
            .pressable(haptic = Haptic.Tap, scale = 0.94f, onClick = onClick)
            .background(surface, OnvoShape.lg),
        Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
        Alignment.CenterHorizontally,
    ) {
        Icon(action.icon, null, isSolid = isPicked, size = if (isPicked) 24.dp else 21.dp, tint = ink)
        CappedText { Label(action.title, style = OnvoTheme.type.caption.copy(fontWeight = FontWeight.SemiBold), color = ink) }
    }
}

private val BUTTON = 78.dp

/** The row that is open right now, anywhere on the screen. */
private object OpenSwipe {
    var row by mutableStateOf<SwipeState?>(null)
}

/** Distances count towards the end of the line as positive, whatever the reading direction. */
@Stable
internal class SwipeState(
    private val scope: CoroutineScope,
) {
    val offset = Animatable(0f)
    var width by mutableFloatStateOf(0f)
    var startWidth = 0f
    var endWidth = 0f
    lateinit var spec: FiniteAnimationSpec<Float>

    /** Far enough for a full swipe. */
    var isFar by mutableStateOf(false)
        private set

    val isOpen: Boolean get() = offset.targetValue != 0f

    fun drag(
        delta: Float,
        allowsFullSwipe: Boolean,
    ) {
        val wanted = offset.value + delta
        val limit = if (wanted > 0) startWidth else endWidth
        // Past its buttons the row gets heavier, unless a long swipe means something there.
        val isPast = abs(wanted) > limit && abs(wanted) > abs(offset.value)
        val heavy =
            if (!isPast) {
                1f
            } else if (limit == 0f) {
                0f
            } else if (allowsFullSwipe) {
                1f
            } else {
                0.25f
            }
        val next = (offset.value + delta * heavy).coerceIn(-width, width)
        scope.launch { offset.snapTo(next) }
        isFar = allowsFullSwipe && limit > 0 && abs(next) > maxOf(width * 0.55f, limit + 24f)
    }

    fun settle(velocity: Float) {
        val now = offset.value
        val limit = if (now > 0) startWidth else -endWidth
        val isFlungOpen = abs(velocity) > FLING && velocity * now > 0
        val isFlungShut = abs(velocity) > FLING && velocity * now < 0
        val opens = !isFlungShut && (isFlungOpen || abs(now) > abs(limit) * 0.5f) && limit != 0f
        isFar = false
        scope.launch { offset.animateTo(if (opens) limit else 0f, spec, velocity) }
    }

    fun close() {
        isFar = false
        if (offset.value != 0f || offset.isRunning) scope.launch { offset.animateTo(0f, spec) }
    }

    private companion object {
        const val FLING = 600f
    }
}

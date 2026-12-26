package me.onvo.design.media

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.toSize
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import me.onvo.design.theme.OnvoMotion

/** How far one picture of the viewer is zoomed in. */
@Stable
internal class ZoomState {
    var zoom by mutableStateOf(Zoom())
        private set
    var space by mutableStateOf(Size.Zero)

    /** Width divided by height of the picture, known once it is loaded. */
    var aspect by mutableFloatStateOf(0f)

    private var movement: Job? = null

    val picture: Size get() = if (aspect > 0f) fittedRect(space, aspect).size else space
    private val covering get() = Zoom.covering(space, picture)
    private val limits get() = 0.7f..max(4f, covering * 1.5f)

    fun change(
        by: Float,
        around: Offset,
        pan: Offset,
    ) {
        movement?.cancel()
        val next = zoom.changed(by, around, pan, space, limits)
        // At its normal size a picture stays in the middle.
        zoom = if (next.isIn) next.settled(space, picture) else next
    }

    fun toggle(
        scope: CoroutineScope,
        at: Offset,
    ) {
        val goal =
            if (zoom.isIn) {
                Zoom()
            } else {
                val scale = max(2.5f, covering).coerceAtMost(limits.endInclusive)
                zoom.changed(scale / zoom.scale, at, Offset.Zero, space, limits).settled(space, picture)
            }
        glide(scope, goal)
    }

    fun release(
        scope: CoroutineScope,
        velocity: Offset,
    ) {
        val decay = exponentialDecay<Float>(frictionMultiplier = 1.6f)
        val target =
            Offset(
                decay.calculateTargetValue(zoom.offset.x, velocity.x),
                decay.calculateTargetValue(zoom.offset.y, velocity.y),
            )
        glide(scope, (if (zoom.isIn) zoom.copy(offset = target) else Zoom()).settled(space, picture))
    }

    fun calm(scope: CoroutineScope) = glide(scope, Zoom())

    fun reset() {
        movement?.cancel()
        zoom = Zoom()
    }

    private fun glide(
        scope: CoroutineScope,
        goal: Zoom,
    ) {
        val from = zoom
        if (from == goal) return
        movement?.cancel()
        movement =
            scope.launch {
                val way: Animatable<Float, AnimationVector1D> = Animatable(0f, Float.VectorConverter)
                way.animateTo(1f, OnvoMotion.layout()) {
                    zoom = Zoom(from.scale + (goal.scale - from.scale) * value, from.offset + (goal.offset - from.offset) * value)
                }
            }
    }
}

/** What a finger that pulls a picture down does. */
internal interface PullListener {
    /** The viewer is on its way out, so the picture returns to its normal size. */
    val isClosing: Boolean

    fun onPull(by: Offset)

    /** @param velocity in pixels per second. */
    fun onPullEnd(velocity: Offset)
}

/**
 * Pinch and double-tap to zoom, drag to look around, and pull down to close. Sideways drags that the
 * picture cannot use are left to the pager around it.
 */
@Composable
internal fun ZoomableBox(
    state: ZoomState,
    pull: PullListener?,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val latestTap by rememberUpdatedState(onTap)
    val latestPull by rememberUpdatedState(pull)
    LaunchedEffect(state.space, state.aspect) { if (!state.zoom.isIn) state.reset() }
    if (pull?.isClosing == true) LaunchedEffect(state) { state.calm(scope) }
    Box(
        modifier
            .onSizeChanged { state.space = it.toSize() }
            .pointerInput(state) {
                detectTapGestures(onTap = { latestTap() }, onDoubleTap = { state.toggle(scope, it) })
            }.pointerInput(state) { followFingers(state, scope) { latestPull } }
            .graphicsLayer {
                scaleX = state.zoom.scale
                scaleY = state.zoom.scale
                translationX = state.zoom.offset.x
                translationY = state.zoom.offset.y
            },
        content = content,
    )
}

private enum class Fingers { Undecided, Zoom, Pull }

private suspend fun PointerInputScope.followFingers(
    state: ZoomState,
    scope: CoroutineScope,
    pull: () -> PullListener?,
) = awaitEachGesture {
    awaitFirstDown(requireUnconsumed = false)
    val tracker = VelocityTracker()
    var fingers = Fingers.Undecided
    var way = Offset.Zero
    // The distance is summed up, because a picture that moves with the finger would confuse positions.
    var path = Offset.Zero
    while (true) {
        val event = awaitPointerEvent()
        val pressed = event.changes.filter { it.pressed }
        if (pressed.isEmpty()) break
        if (fingers == Fingers.Undecided && event.changes.any { it.isConsumed }) return@awaitEachGesture
        val pan = event.calculatePan()
        if (pressed.size > 1 && fingers != Fingers.Pull) fingers = Fingers.Zoom
        if (fingers == Fingers.Undecided) {
            way += pan
            if (way.getDistance() > viewConfiguration.touchSlop) {
                fingers =
                    when {
                        state.zoom.canPan(way, state.space, state.picture) -> Fingers.Zoom
                        !state.zoom.isIn && way.y > 0 && way.y > abs(way.x) && pull() != null -> Fingers.Pull
                        // Sideways belongs to the pager.
                        else -> return@awaitEachGesture
                    }
            }
        }
        if (fingers != Fingers.Undecided) {
            path += pan
            tracker.addPosition(event.changes.first().uptimeMillis, path)
            if (fingers == Fingers.Pull) pull()?.onPull(pan) else state.change(event.calculateZoom(), event.centroid(), pan)
            event.changes.forEach { if (it.positionChanged()) it.consume() }
        }
    }
    val speed = tracker.calculateVelocity()
    when (fingers) {
        Fingers.Undecided -> Unit
        Fingers.Zoom -> state.release(scope, Offset(speed.x, speed.y))
        Fingers.Pull -> pull()?.onPullEnd(Offset(speed.x, speed.y))
    }
}

private fun androidx.compose.ui.input.pointer.PointerEvent.centroid(): Offset =
    calculateCentroid().takeIf { it != Offset.Unspecified } ?: changes.first().position

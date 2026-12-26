package me.onvo.feature.stories.viewer

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker

internal interface StoryTouchHandler {
    /** False while a swipe goes on by itself. */
    val isReady: Boolean

    /** @param x pixels from the left edge. */
    fun tap(x: Float)

    fun hold(isHeld: Boolean)

    fun drag(
        axis: StoryTouch.Axis,
        way: Float,
    )

    /** @param velocity pixels per second along the axis. */
    fun drop(
        axis: StoryTouch.Axis,
        way: Float,
        velocity: Float,
    )

    /** Something inside of the card took the finger, or the system did. */
    fun cancel()
}

/**
 * One finger on the card: a tap, a rest, or a swipe along one axis. Buttons inside of the card keep
 * their taps, but a swipe may begin on them.
 */
internal suspend fun PointerInputScope.storyTouches(handler: StoryTouchHandler) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    if (!handler.isReady) return@awaitEachGesture
    val isFree = !down.isConsumed
    val tracker = VelocityTracker()
    tracker.addPosition(down.uptimeMillis, down.position)
    var way = Offset.Zero
    var axis: StoryTouch.Axis? = null
    var isHeld = false
    var waited = 0L
    while (true) {
        val waits = isFree && !isHeld && axis == null
        val event =
            if (waits) {
                withTimeoutOrNull((StoryTouch.HOLD_MILLIS - waited).coerceAtLeast(1)) { awaitPointerEvent() }
            } else {
                awaitPointerEvent()
            }
        if (event == null) {
            isHeld = true
            handler.hold(true)
            continue
        }
        val change = event.changes.firstOrNull { it.id == down.id }
        if (change == null || (change.isConsumed && axis == null)) {
            if (isHeld) handler.hold(false)
            handler.cancel()
            return@awaitEachGesture
        }
        waited = change.uptimeMillis - down.uptimeMillis
        tracker.addPosition(change.uptimeMillis, change.position)
        if (change.changedToUpIgnoreConsumed()) {
            val along = axis
            when {
                along != null -> {
                    change.consume()
                    val velocity = tracker.calculateVelocity()
                    val isSideways = along == StoryTouch.Axis.Horizontal
                    handler.drop(along, if (isSideways) way.x else way.y, if (isSideways) velocity.x else velocity.y)
                }
                isHeld -> handler.hold(false)
                isFree -> handler.tap(down.position.x)
            }
            return@awaitEachGesture
        }
        way += change.positionChange()
        if (axis == null && way.getDistance() > viewConfiguration.touchSlop) {
            axis = StoryTouch.axis(way.x, way.y)
            if (isHeld) handler.hold(false)
            isHeld = false
        }
        axis?.let {
            change.consume()
            handler.drag(it, if (it == StoryTouch.Axis.Horizontal) way.x else way.y)
        }
    }
}

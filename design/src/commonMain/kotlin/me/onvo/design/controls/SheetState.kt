package me.onvo.design.controls

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.onvo.design.theme.OnvoMotion

/** Where a sheet can rest, as the distance in pixels that it is pushed down from its highest place. */
internal data class SheetAnchors(
    val full: Float,
    val half: Float?,
    val hidden: Float,
) {
    val resting: Float get() = half ?: full

    /** The place that a drag which ends at [offset] with [velocity] pixels per second means. */
    fun target(
        offset: Float,
        velocity: Float,
        canHide: Boolean,
    ): Float {
        val goal = offset + velocity * 0.18f
        return listOfNotNull(full, half, hidden.takeIf { canHide }).minBy { abs(it - goal) }
    }
}

/** The movement of one sheet. All positions are read while drawing, so that a drag never composes. */
@Stable
internal class SheetState(
    private val scope: CoroutineScope,
    private val style: SheetStyle,
    private val reduceMotion: Boolean,
) {
    var askToClose: () -> Unit = {}
    var isStillWanted: () -> Boolean = { true }
    var backProgress by mutableFloatStateOf(0f)

    /** Height of a half sheet's content: what is visible while it rests, everything while it moves. */
    var viewport by mutableFloatStateOf(0f)
        private set

    private var container = 0f
    private var anchors by mutableStateOf<SheetAnchors?>(null)
    private val offset = Animatable(0f)
    private val fade = Animatable(0f)
    private var movement: Job? = null
    private var isNestedDragging = false

    /** False until the first size is known, so that the sheet does not flash at its final place. */
    private var isPlaced by mutableStateOf(false)

    val translation: Float get() = offset.value
    val opacity: Float get() =
        if (!isPlaced) {
            0f
        } else if (reduceMotion) {
            fade.value
        } else {
            1f
        }

    /** How much of the sheet has come in, for the scrim. */
    val visibility: Float
        get() {
            val anchors = anchors ?: return 0f
            if (reduceMotion) return fade.value
            val way = anchors.hidden - anchors.resting
            return if (way <= 0f) 0f else ((anchors.hidden - offset.value) / way).coerceIn(0f, 1f)
        }

    fun onContainer(height: Float) {
        container = height
        if (style == SheetStyle.Half) {
            if (viewport == 0f) viewport = height
            place(height)
        }
    }

    fun onSheet(height: Float) {
        if (style != SheetStyle.Half) place(height)
    }

    private fun place(height: Float) {
        if (height <= 0f || anchors?.hidden == height) return
        val old = anchors
        val half = if (style == SheetStyle.Half) height * 0.44f else null
        val new = SheetAnchors(full = 0f, half = half, hidden = height)
        anchors = new
        when {
            old == null -> {
                movement =
                    scope.launch {
                        offset.snapTo(if (reduceMotion) new.resting else new.hidden)
                        isPlaced = true
                        launch { fade.animateTo(1f, OnvoMotion.fade()) }
                        animateTo(new.resting, 0f)
                    }
            }

            // Rotation and the keyboard change the size. The sheet stays at the place it was at.
            old.half != null && offset.targetValue == old.half -> move { animateTo(new.resting, 0f) }
        }
    }

    fun drag(delta: Float): Float {
        val anchors = anchors ?: return 0f
        movement?.cancel()
        viewport = container
        val before = offset.value
        val after = (before + delta).coerceIn(anchors.full, anchors.hidden)
        if (after != before) scope.launch { offset.snapTo(after) }
        return after - before
    }

    fun settle(
        velocity: Float,
        canHide: Boolean = true,
    ) {
        isNestedDragging = false
        val anchors = anchors ?: return
        val target = anchors.target(offset.value, velocity, canHide)
        if (target == anchors.hidden) requestClose(velocity) else move { animateTo(target, velocity) }
    }

    fun expand() {
        val anchors = anchors ?: return
        if (anchors.half != null && offset.targetValue != anchors.full) move { animateTo(anchors.full, 0f) }
    }

    /** Leaves at once and comes back if the owner keeps the sheet. */
    fun requestClose(velocity: Float = 0f) {
        val anchors = anchors ?: return askToClose()
        val rest = if (offset.targetValue == anchors.full) anchors.full else anchors.resting
        askToClose()
        move {
            launch { fade.animateTo(0f, OnvoMotion.fade()) }
            val leaving = launch { if (!reduceMotion) offset.animateTo(anchors.hidden, exit(), velocity) }
            delay(STAY_CHECK_MILLIS)
            if (isStillWanted()) {
                leaving.cancel()
                launch { fade.animateTo(1f, OnvoMotion.fade()) }
                cancelBack()
                animateTo(rest, 0f)
            }
        }
    }

    fun cancelBack() {
        val from = backProgress
        scope.launch { Animatable(from).animateTo(0f, OnvoMotion.control()) { backProgress = value } }
    }

    suspend fun hide() {
        isNestedDragging = false
        val anchors = anchors ?: return
        val leaving = movement
        if (offset.value < anchors.hidden && offset.targetValue != anchors.hidden) leaving?.cancel()
        if (reduceMotion) fade.animateTo(0f, OnvoMotion.fade()) else offset.animateTo(anchors.hidden, exit(), offset.velocity)
    }

    private suspend fun animateTo(
        target: Float,
        velocity: Float,
    ) {
        if (reduceMotion) offset.snapTo(target) else offset.animateTo(target, OnvoMotion.layout(), velocity)
        viewport = container - target
    }

    private fun move(block: suspend CoroutineScope.() -> Unit) {
        isNestedDragging = false
        movement?.cancel()
        movement = scope.launch(block = block)
    }

    private fun exit() = spring<Float>(dampingRatio = 1f, stiffness = 380f, visibilityThreshold = 1f)

    /** Pulls the sheet up before its list scrolls, and down after the list has reached its top. */
    val nestedScroll =
        object : NestedScrollConnection {
            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                val anchors = anchors ?: return Offset.Zero
                if (available.y >= 0f || source != NestedScrollSource.UserInput || offset.value <= anchors.full) return Offset.Zero
                // Programmatic focus bring-into-view dispatches UserInput pre-scroll while an entrance animation is in flight.
                // Never cancel an active animation or hijack a non-Half sheet that the user has not started dragging.
                if (!isNestedDragging && (anchors.half == null || movement?.isActive == true)) return Offset.Zero
                isNestedDragging = true
                return Offset(0f, drag(available.y))
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (available.y <= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
                if (!isNestedDragging && movement?.isActive == true) return Offset.Zero
                isNestedDragging = true
                return Offset(0f, drag(available.y))
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val wasDragging = isNestedDragging
                isNestedDragging = false
                val anchors = anchors ?: return Velocity.Zero
                val isResting = offset.value == anchors.full || offset.value == anchors.half
                if (isResting || (!wasDragging && movement?.isActive == true)) return Velocity.Zero
                settle(available.y)
                return available
            }
        }

    private companion object {
        /** By then every owner that wants to close has done it. */
        const val STAY_CHECK_MILLIS = 280L
    }
}

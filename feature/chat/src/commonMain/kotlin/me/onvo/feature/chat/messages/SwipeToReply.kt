package me.onvo.feature.chat.messages

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoTheme

/** When a pull counts, apart from any view. Lengths are in dp. */
internal object ReplyPull {
    const val DISTANCE = 58f

    /** The message follows the finger and holds back once the pull counts. */
    fun offset(pull: Float): Float {
        val forward = pull.coerceAtLeast(0f)
        return forward.coerceAtMost(DISTANCE) + (forward - DISTANCE).coerceAtLeast(0f) * 0.2f
    }
}

/** Pulling a message toward the end of the line answers it. TalkBack has the same as an action of the message. */
@Composable
internal fun SwipeToReply(
    isEnabled: Boolean,
    onReply: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current.density
    val side = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val reply by rememberUpdatedState(onReply)
    var pull by remember { mutableFloatStateOf(0f) }
    val back = remember { Animatable(0f) }
    var isPulling by remember { mutableStateOf(false) }
    val isReady by remember { derivedStateOf { pull >= ReplyPull.DISTANCE } }
    val dragged =
        rememberDraggableState { delta ->
            val before = pull >= ReplyPull.DISTANCE
            pull = (pull + delta * side / density).coerceIn(0f, ReplyPull.DISTANCE * 3)
            if (!before && pull >= ReplyPull.DISTANCE) haptics.select()
        }
    Box(
        modifier.draggable(
            state = dragged,
            orientation = Orientation.Horizontal,
            enabled = isEnabled,
            onDragStarted = {
                back.stop()
                isPulling = true
            },
            onDragStopped = {
                val counts = pull >= ReplyPull.DISTANCE
                val from = pull
                isPulling = false
                scope.launch {
                    back.snapTo(from)
                    pull = 0f
                    back.animateTo(0f, OnvoMotion.control())
                }
                if (counts) reply()
            },
        ),
        contentAlignment = Alignment.CenterStart,
    ) {
        val shown = { if (isPulling) pull else back.value }
        val isMoving by remember { derivedStateOf { shown() > 0.5f } }
        if (isMoving) ReplyMark(isReady && isPulling) { shown() / ReplyPull.DISTANCE }
        Box(Modifier.graphicsLayer { translationX = ReplyPull.offset(shown()) * density * side }) { content() }
    }
}

@Composable
private fun ReplyMark(
    isReady: Boolean,
    progress: () -> Float,
) {
    val colors = OnvoTheme.colors
    Box(
        Modifier
            .graphicsLayer {
                val shown = progress().coerceIn(0f, 1f)
                alpha = shown
                scaleX = 0.6f + 0.4f * shown
                scaleY = 0.6f + 0.4f * shown
            }.size(34.dp)
            .background(if (isReady) colors.action else colors.fill, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(OnvoIcon.Reply, null, isSolid = isReady, size = 20.dp, tint = if (isReady) colors.onAction else colors.textSecondary)
    }
}

package me.onvo.feature.thread

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/** When a pull counts, apart from any view. Lengths are in dp. */
internal object ReplyPull {
    const val DISTANCE = 58f

    /** The row follows the finger and holds back once the pull counts. */
    fun offset(pull: Float): Float = pull.coerceIn(0f, DISTANCE) + (pull - DISTANCE).coerceAtLeast(0f) * 0.2f
}

/** Pulling a reply toward the end of the line answers it. TalkBack has the same as an action. */
@Composable
internal fun SwipeToReply(
    onReply: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current.density
    val side = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val reply by rememberUpdatedState(onReply)
    val pull = remember { Animatable(0f) }
    val isMoving by remember { derivedStateOf { pull.value > 0.5f } }
    val dragged =
        rememberDraggableState { delta ->
            val before = pull.value
            val next = (before + delta * side / density).coerceIn(0f, ReplyPull.DISTANCE * 3)
            if (before < ReplyPull.DISTANCE && next >= ReplyPull.DISTANCE) haptics.select()
            scope.launch { pull.snapTo(next) }
        }
    Box(
        modifier.draggable(
            state = dragged,
            orientation = Orientation.Horizontal,
            onDragStopped = {
                val counts = pull.value >= ReplyPull.DISTANCE
                scope.launch { pull.animateTo(0f, OnvoMotion.control()) }
                if (counts) reply()
            },
        ),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (isMoving) Mark { pull.value / ReplyPull.DISTANCE }
        Box(Modifier.graphicsLayer { translationX = ReplyPull.offset(pull.value) * density * side }) { content() }
    }
}

@Composable
private fun Mark(progress: () -> Float) {
    val colors = OnvoTheme.colors
    val isReady by remember { derivedStateOf { progress() >= 1f } }
    Box(
        Modifier
            .padding(start = OnvoSpacing.sm)
            .graphicsLayer {
                val shown = progress().coerceIn(0f, 1f)
                alpha = shown
                scaleX = 0.6f + 0.4f * shown
                scaleY = scaleX
            }.size(34.dp)
            .background(if (isReady) colors.action else colors.fill, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(OnvoIcon.Reply, null, isSolid = isReady, size = 20.dp, tint = if (isReady) colors.onAction else colors.textSecondary)
    }
}

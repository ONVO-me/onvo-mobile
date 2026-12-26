package me.onvo.feature.player.controls

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import me.onvo.design.controls.CountBadge
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.pressable
import me.onvo.design.media.CoverAspect
import me.onvo.design.media.CoverImage
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.player.ui.PlayerCorner
import me.onvo.feature.player.ui.PlayerGeometry
import me.onvo.feature.player.ui.PlayerIntent
import me.onvo.feature.player.ui.PlayerState
import me.onvo.feature.player.ui.withoutEdgeGestures

/**
 * The controls as one round button. It can be thrown into any corner and stays there, also in the
 * next game. The microphone keeps a button of its own while voice is on.
 */
@Composable
internal fun CollapsedControls(
    state: PlayerState,
    geometry: PlayerGeometry,
    isQuiet: Boolean,
    onIntent: (PlayerIntent) -> Unit,
) {
    val corner = state.chrome.corner
    val home = geometry.center(corner)
    val place = remember { Animatable(home, Offset.VectorConverter) }
    var isDragging by remember { mutableStateOf(false) }
    val motion = OnvoTheme.motion
    LaunchedEffect(home, isDragging) { if (!isDragging) place.animateTo(home, motion.control()) }
    Box(Modifier.fillMaxSize()) {
        if (state.room?.isAudible == true) {
            // The second button stands on the inner side of the first.
            val side = if (corner.isLeft) 1 else -1
            Box(
                Modifier
                    .centeredOn({ home.x + side * (PlayerGeometry.SMALL_CONTROL + 8) }, { home.y })
                    .controlCapsule(),
            ) { MicButton(state.mic, onIntent, isHeld = state.chrome.isPushToTalk) }
        }
        Orb(state, geometry, place, isDragging, { isDragging = it }, isQuiet, onIntent)
    }
}

@Composable
private fun Orb(
    state: PlayerState,
    geometry: PlayerGeometry,
    place: Animatable<Offset, *>,
    isDragging: Boolean,
    setDragging: (Boolean) -> Unit,
    isQuiet: Boolean,
    onIntent: (PlayerIntent) -> Unit,
) {
    val requests = state.requests
    val hasUnread = state.chat.unread > 0
    val motion = OnvoTheme.motion
    val opacity by animateFloatAsState(if (isQuiet && !isDragging) 0.55f else 1f, motion.fade())
    val size by animateFloatAsState(if (isDragging) 1.12f else 1f, motion.control())
    var isMenuOpen by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val field by rememberUpdatedState(geometry)
    val send by rememberUpdatedState(onIntent)
    val dragging by rememberUpdatedState(setDragging)
    val move = tr("player.a11y.moveControls")
    val label = tr("player.bar.expand")
    val value =
        when {
            requests > 0 -> tr("player.a11y.requests", "count" to requests)
            hasUnread -> tr("player.a11y.unread")
            else -> null
        }

    fun settle(corner: PlayerCorner) {
        send(PlayerIntent.MoveControls(corner))
        dragging(false)
    }

    Box(
        Modifier
            .centeredOn({ place.value.x }, { place.value.y })
            .withoutEdgeGestures()
            .pointerInput(Unit) {
                val velocity = VelocityTracker()
                detectDragGestures(
                    onDragStart = {
                        velocity.resetTracking()
                        dragging(true)
                    },
                    onDragCancel = { dragging(false) },
                    onDragEnd = {
                        val speed = velocity.calculateVelocity()
                        val end = place.value + Offset(speed.x, speed.y) / density * THROW_SECONDS
                        settle(field.corner(end))
                    },
                ) { change, amount ->
                    change.consume()
                    // The button moves below the finger, so its own coordinates do not tell how fast.
                    val next = place.value + amount / density
                    velocity.addPosition(change.uptimeMillis, next * density)
                    send(PlayerIntent.Wake)
                    scope.launch { place.snapTo(next) }
                }
            }.size(PlayerGeometry.SMALL_CONTROL.dp)
            .graphicsLayer {
                scaleX = size
                scaleY = size
            }.pressable(
                { onIntent(PlayerIntent.Collapse(false)) },
                scale = 0.92f,
                shape = CircleShape,
                onLongClick = { isMenuOpen = true },
                longClickLabel = tr("player.bar.menu"),
            ).semantics {
                contentDescription = label
                if (value != null) stateDescription = value
                customActions =
                    listOf(
                        CustomAccessibilityAction(move) {
                            settle(state.chrome.corner.opposite)
                            true
                        },
                    )
            },
        Alignment.Center,
    ) {
        CoverImage(
            state.game?.cover,
            state.title,
            Modifier
                .size(40.dp)
                .graphicsLayer { alpha = opacity }
                .shadow(8.dp, CircleShape)
                .border(1.5.dp, Color.White.copy(alpha = 0.5f), CircleShape),
            CoverAspect.Square,
            radius = 20.dp,
        )
        if (requests > 0) {
            CountBadge(requests, Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-4).dp))
        } else if (hasUnread) {
            UnreadDot(Modifier.align(Alignment.TopEnd))
        }
        OnvoMenu(isMenuOpen, { isMenuOpen = false }, playerMenu(state, onIntent), header = state.title)
    }
}

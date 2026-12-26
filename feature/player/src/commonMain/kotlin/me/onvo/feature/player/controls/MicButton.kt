package me.onvo.feature.player.controls

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.Haptic
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.motion.pop
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.player.ui.MicState
import me.onvo.feature.player.ui.PlayerIntent
import me.onvo.feature.player.ui.PlayerText
import me.onvo.feature.player.ui.micLevelStep

/** How loud the player speaks, from 0 to 1. It is only measured while something watches. */
@Stable
class MicLevel(
    val level: StateFlow<Double> = MutableStateFlow(0.0),
    val watch: suspend () -> Unit = {},
)

/** Apart from the state of the player, because it changes twelve times a second. */
val LocalMicLevel = staticCompositionLocalOf { MicLevel() }

/**
 * The microphone over the game, in the bar and in the capsule of a minimized game.
 *
 * @param isHeld talks only while the button is held. With TalkBack it stays a switch.
 */
@Composable
internal fun MicButton(
    state: MicState,
    onIntent: (PlayerIntent) -> Unit,
    modifier: Modifier = Modifier,
    idleColor: Color = Color.White,
    isHeld: Boolean = false,
) {
    if (state == MicState.Hidden) return
    val colors = OnvoTheme.colors
    val isLive = state == MicState.Live
    val canTalk = state == MicState.Off || state == MicState.Opening || isLive
    val color =
        when (state) {
            MicState.Live -> colors.onAction
            MicState.Opening -> colors.warning
            MicState.ListenOnly -> idleColor.copy(alpha = 0.5f)
            else -> idleColor
        }
    val label = if (isHeld && canTalk) tr("player.voice.holdLabel") else PlayerText.mic(state)
    Box(
        modifier
            .size(OnvoSize.touch)
            .then(
                if (isHeld && canTalk) {
                    Modifier.holdToTalk(label, isLive, onIntent)
                } else {
                    Modifier
                        .pressable(
                            { onIntent(PlayerIntent.TapMic) },
                            enabled = state != MicState.ListenOnly,
                            scale = 0.88f,
                            shape = CircleShape,
                            haptic = Haptic.Tap,
                        ).semantics {
                            contentDescription = label
                            selected = isLive
                        }
                },
            ),
        Alignment.Center,
    ) {
        if (isLive) LevelRing(Modifier.size(36.dp))
        Box(
            Modifier
                .size(36.dp)
                .pop(isLive)
                .background(if (isLive) colors.action else Color.Transparent, CircleShape),
            Alignment.Center,
        ) {
            val isMic = isLive || state == MicState.Plus || (isHeld && canTalk)
            Icon(if (isMic) OnvoIcon.Mic else OnvoIcon.MicOff, null, isSolid = isLive, size = 21.dp, tint = color)
        }
        if (state == MicState.Plus) PlusMark(Modifier.align(Alignment.TopEnd).offset((-7).dp, 7.dp))
    }
}

/** On while the finger is down, off with every way a touch can end. */
@Composable
private fun Modifier.holdToTalk(
    label: String,
    isLive: Boolean,
    onIntent: (PlayerIntent) -> Unit,
): Modifier {
    val send by rememberUpdatedState(onIntent)
    // The button can disappear below the finger, for example when the room ends.
    DisposableEffect(Unit) { onDispose { send(PlayerIntent.Talk(false)) } }
    return pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown().consume()
            send(PlayerIntent.Talk(true))
            try {
                waitForUpOrCancellation()?.consume()
            } finally {
                send(PlayerIntent.Talk(false))
            }
        }
    }.clearAndSetSemantics {
        contentDescription = label
        role = Role.Switch
        selected = isLive
        onClick {
            send(PlayerIntent.TapMic)
            true
        }
    }
}

/** The ring around a live microphone grows with the voice. */
@Composable
internal fun LevelRing(modifier: Modifier = Modifier) {
    val source = LocalMicLevel.current
    val level by source.level.collectAsStateWithLifecycle()
    LaunchedEffect(source) { source.watch() }
    val step = micLevelStep(level)
    val isReduced = LocalReduceMotion.current
    val width by animateFloatAsState(if (step == 0) 0f else 1f + 2f * (if (isReduced) 1 else step), tween(120))
    val color = OnvoTheme.colors.action.copy(alpha = 0.46f)
    Box(modifier.drawBehind { drawCircle(color, size.minDimension / 2 + width.dp.toPx()) })
}

@Composable
private fun PlusMark(modifier: Modifier) = Box(modifier.size(13.dp).background(OnvoTheme.colors.action, CircleShape), Alignment.Center) {
    Icon(OnvoIcon.Plus, null, size = 9.dp, tint = OnvoTheme.colors.onAction)
}

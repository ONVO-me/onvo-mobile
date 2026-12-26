package me.onvo.feature.stories.viewer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import me.onvo.design.components.CharacterCount
import me.onvo.design.components.GrowingTextField
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.Spinner
import me.onvo.design.haptics.Haptic
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.stories.Story
import me.onvo.feature.stories.logic.namedButton

/** Answers a story in private. The text belongs to the story and is still there when the person comes back to it. */
@Composable
internal fun StoryReplyField(
    story: Story,
    state: StoryViewerState,
    isWriting: Boolean,
    focus: FocusRequester,
    onIntent: (StoryViewerIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val text = state.draft
    val length = text.trim().length
    val left = StoryViewerViewModel.REPLY_LIMIT - length
    val canSend = length > 0 && left >= 0 && !state.isSending
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier
            .heightIn(min = 44.dp)
            .background(Color.White.copy(alpha = 0.14f), shape)
            .border(0.5.dp, Color.White.copy(alpha = 0.12f), shape),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            GrowingTextField(
                text = text,
                onTextChange = { onIntent(StoryViewerIntent.Write(it)) },
                prompt = tr("stories.private.placeholder"),
                modifier = Modifier.weight(1f).padding(start = OnvoSpacing.lg, top = 11.dp, bottom = 11.dp, end = OnvoSpacing.sm),
                maxLines = 4,
                enabled = !state.isSending,
                style = OnvoTheme.type.callout.copy(color = Color.White),
                focusRequester = focus,
            )
            AnimatedVisibility(isWriting || length > 0, enter = OnvoTheme.motion.appear, exit = OnvoTheme.motion.disappear) {
                Box(Modifier.size(44.dp), Alignment.Center) {
                    if (state.isSending) {
                        Spinner(color = Color.White)
                    } else {
                        IconButton(
                            OnvoIcon.ArrowUp,
                            tr("stories.private.send"),
                            { onIntent(StoryViewerIntent.SendReply) },
                            surface = IconButtonSurface.Action,
                            enabled = canSend,
                            size = 34.dp,
                        )
                    }
                }
            }
        }
        if (left <= 100) {
            CharacterCount(length, StoryViewerViewModel.REPLY_LIMIT, Modifier.padding(start = OnvoSpacing.lg, bottom = OnvoSpacing.sm))
        }
        val problem =
            when (state.replyProblem) {
                ReplyProblem.NotAccepted -> tr("stories.private.notAccepted", "username" to story.user.username)
                ReplyProblem.Failed -> tr("stories.private.failed")
                ReplyProblem.Offline -> tr("stories.viewer.offlineAction")
                null -> null
            }
        if (problem != null) {
            Hint(
                problem,
                Modifier.padding(start = OnvoSpacing.lg, end = OnvoSpacing.lg, bottom = 10.dp).semantics {
                    liveRegion =
                        LiveRegionMode.Polite
                },
                OnvoIcon.Alert,
                HintTone.Danger,
            )
        }
    }
}

/** One tap sends one of these as the answer. The same signs that people use below messages. */
internal val StorySigns =
    listOf("\u2764\uFE0F", "\uD83D\uDE02", "\uD83D\uDE2E", "\uD83D\uDE0D", "\uD83D\uDE22", "\uD83D\uDC4F", "\uD83D\uDD25")

@Composable
internal fun QuickReactions(
    isEnabled: Boolean,
    onReact: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = OnvoTheme.motion
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = OnvoSpacing.sm),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        StorySigns.forEachIndexed { index, sign ->
            val growth = remember { Animatable(if (motion.isReduced) 1f else 0f) }
            LaunchedEffect(Unit) {
                delay(index * 28L)
                growth.animateTo(1f, OnvoMotion.pop())
            }
            Box(
                Modifier
                    .graphicsLayer {
                        scaleX = growth.value
                        scaleY = growth.value
                        alpha = growth.value.coerceIn(0f, 1f)
                    }.namedButton(
                        tr("stories.react", "sign" to sign),
                        enabled = isEnabled,
                        haptic = Haptic.Tap,
                        scale = 0.8f,
                    ) { onReact(sign) }
                    .size(48.dp),
                Alignment.Center,
            ) {
                // The signs are pictures, and pictures do not grow with the text of the system.
                val size = with(LocalDensity.current) { 30.dp.toSp() }
                Text(sign, fontSize = size, lineHeight = 1.sp * (size.value * 1.2f))
            }
        }
    }
}

package me.onvo.feature.compose.outbox

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.text.Strings
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.Spinner
import me.onvo.design.controls.Toast
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.compose.story.StoryProblems
import me.onvo.feature.compose.story.canRetry
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import org.koin.compose.viewmodel.koinViewModel

/** What is on its way, above the tabs. The offer for `Slot.Outbox`. */
@Composable
internal fun OutboxRoot(viewModel: OutboxStatusViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is OutboxEffect.Posted -> {
                    haptics.success()
                    val view =
                        effect.postId?.let { post ->
                            Toast.Action(Strings.text("feed.composer.view")) { navigator.open(Route.Thread(post)) }
                        }
                    toasts.success(Strings.text(if (effect.isQuote) "postMenu.quoted" else "compose.published"), view)
                }
                OutboxEffect.StoryShared -> {
                    haptics.success()
                    toasts.success(Strings.text("stories.added"))
                }
                OutboxEffect.OpenPost -> navigator.present(Sheet.Compose())
                OutboxEffect.OpenStory -> navigator.present(Sheet.ComposeStory())
            }
        }
    }
    OutboxBar(state, viewModel::onIntent)
}

@Composable
internal fun OutboxBar(
    state: OutboxState,
    onIntent: (OutboxIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Keeps its last words while it leaves.
    var last by remember { mutableStateOf(state) }
    if (state != OutboxState.Quiet) last = state
    AnimatedVisibility(state != OutboxState.Quiet, modifier, enter = OnvoTheme.motion.unfold, exit = OnvoTheme.motion.fold) {
        val isFailure = last is OutboxState.PostFailed || last is OutboxState.StoryFailed
        Box(Modifier.fillMaxWidth().background(if (isFailure) OnvoTheme.colors.dangerSoft else OnvoTheme.colors.canvas)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .padding(start = OnvoSpacing.page, end = OnvoSpacing.sm),
                Arrangement.spacedBy(OnvoSpacing.sm),
                Alignment.CenterVertically,
            ) {
                when (val now = last) {
                    OutboxState.Quiet -> Unit
                    is OutboxState.Sending -> {
                        Spinner(size = 16.dp)
                        Words(tr(if (now.share == null) "compose.posting" else "feed.composer.uploading"), Modifier.weight(1f))
                    }
                    is OutboxState.Waiting -> {
                        Icon(OnvoIcon.Clock, null, size = 16.dp, tint = OnvoTheme.colors.textSecondary)
                        Words(trPlural("compose.waiting", now.count), Modifier.weight(1f))
                    }
                    is OutboxState.PostFailed ->
                        Failure(
                            tr("compose.failed.title"),
                            tr(now.problem.textKey),
                            onIntent,
                            canRetry = !now.problem.losesCard,
                            Modifier.weight(1f),
                        )
                    is OutboxState.StoryFailed ->
                        Failure(
                            tr("compose.failed.story"),
                            StoryProblems.text(now.problem),
                            onIntent,
                            canRetry = now.problem.canRetry,
                            Modifier.weight(1f),
                        )
                }
            }
            (last as? OutboxState.Sending)?.share?.let { ProgressLine(it, Modifier.align(Alignment.BottomStart)) }
        }
    }
}

@Composable
private fun Words(
    text: String,
    modifier: Modifier,
) = Text(text, modifier.padding(vertical = 8.dp), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)

@Composable
private fun Failure(
    title: String,
    reason: String,
    onIntent: (OutboxIntent) -> Unit,
    canRetry: Boolean,
    modifier: Modifier,
) {
    Icon(OnvoIcon.Alert, null, size = 20.dp, tint = OnvoTheme.colors.danger)
    Column(modifier.padding(vertical = OnvoSpacing.sm), Arrangement.spacedBy(1.dp)) {
        Text(title, style = OnvoTheme.type.label)
        Text(reason, style = OnvoTheme.type.caption, color = OnvoTheme.colors.textSecondary)
    }
    OnvoButton(tr("compose.failed.open"), { onIntent(OutboxIntent.Edit) }, kind = ButtonKind.Plain, size = ButtonSize.Small)
    if (canRetry) OnvoButton(tr("compose.retry"), { onIntent(OutboxIntent.Retry) }, kind = ButtonKind.Secondary, size = ButtonSize.Small)
}

@Composable
private fun ProgressLine(
    share: Float,
    modifier: Modifier,
) {
    val shown by animateFloatAsState(share, OnvoTheme.motion.layout(), label = "upload")
    val color = OnvoTheme.colors.ring
    Box(
        modifier
            .fillMaxWidth()
            .height(2.dp)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(share, 0f..1f) }
            .background(OnvoTheme.colors.fill, OnvoShape.pill)
            .drawBehind {
                val width = size.width * shown
                val left = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
                drawRect(
                    color,
                    androidx.compose.ui.geometry
                        .Offset(left, 0f),
                    size.copy(width = width),
                )
            },
    )
}

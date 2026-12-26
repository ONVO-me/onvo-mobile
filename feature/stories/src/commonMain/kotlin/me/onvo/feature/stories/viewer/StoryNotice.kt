package me.onvo.feature.stories.viewer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.unit.dp
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.Spinner
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.stories.Story

/** While the story is looked for, and when there is none. A link that leads nowhere says so. */
@Composable
internal fun StoryNotice(
    state: StoryViewerState,
    onRetry: () -> Unit,
    exits: StoryExits,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), Alignment.Center) {
        if (state.absence == null) {
            Spinner(size = 32.dp, color = Color.White)
        } else {
            Box(
                Modifier.verticalScroll(rememberScrollState()).padding(vertical = 64.dp),
            ) { Absence(state.absence, state.isMember, onRetry, exits) }
        }
        IconButton(
            OnvoIcon.Close,
            tr("stories.viewer.close"),
            exits.onClose,
            Modifier.align(Alignment.TopEnd).padding(OnvoSpacing.md),
            surface = IconButtonSurface.GlassClear,
        )
    }
}

@Composable
private fun Absence(
    absence: StoryAbsence,
    isMember: Boolean,
    onRetry: () -> Unit,
    exits: StoryExits,
) {
    val again = @Composable { OnvoButton(tr("stories.viewer.retry"), onRetry, icon = OnvoIcon.Refresh) }
    when (absence) {
        StoryAbsence.Unavailable ->
            EmptyState(tr("stories.viewer.unavailable"), icon = OnvoIcon.Clock, message = tr("stories.viewer.unavailableBody")) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
                    // It may be for followers only, and those have an account.
                    if (!isMember) OnvoButton(tr("auth.login.submit"), exits.onSignIn)
                    OnvoButton(tr("common.close"), exits.onClose, kind = if (isMember) ButtonKind.Secondary else ButtonKind.Plain)
                }
            }
        StoryAbsence.Failed -> EmptyState(tr("stories.viewer.loadError"), art = EmptyArt.Broken, action = again)
        StoryAbsence.Offline ->
            EmptyState(tr("stories.viewer.offline"), art = EmptyArt.Offline, message = tr("stories.viewer.offlineBody"), action = again)
    }
}

/** TalkBack offers these instead of taps and swipes on the card. */
@Composable
internal fun spokenActions(
    state: StoryViewerState,
    story: Story,
    onIntent: (StoryViewerIntent) -> Unit,
    exits: StoryExits,
): List<CustomAccessibilityAction> {
    fun action(
        label: String,
        intent: StoryViewerIntent,
    ) = CustomAccessibilityAction(label) {
        onIntent(intent)
        true
    }
    val isOwn = state.isOwn(story)
    val next = tr("stories.next")
    val before = tr("stories.prev")
    val comments = tr("stories.viewer.a11y.commentsAction")
    val viewers = tr("stories.viewer.a11y.activityAction")
    val close = tr("stories.viewer.close")
    return buildList {
        add(action(next, StoryViewerIntent.Next))
        add(action(before, StoryViewerIntent.Back))
        if (isOwn || !state.isOver(story.id)) add(action(comments, StoryViewerIntent.Show(StoryPanel.Comments)))
        if (isOwn) add(action(viewers, StoryViewerIntent.Show(StoryPanel.Activity(showsLikes = false))))
        add(
            CustomAccessibilityAction(close) {
                exits.onClose()
                true
            },
        )
    }
}

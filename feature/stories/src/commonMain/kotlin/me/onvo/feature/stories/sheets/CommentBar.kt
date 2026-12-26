package me.onvo.feature.stories.sheets

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.design.components.CharacterCount
import me.onvo.design.components.GrowingTextField
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.OnvoButton
import me.onvo.design.haptics.Haptic
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.domain.stories.StoryComment
import me.onvo.feature.stories.logic.namedButton

/** Where a comment is written, under the own name or as a guest. */
@Composable
internal fun CommentBar(
    state: CommentsState,
    onIntent: (CommentsIntent) -> Unit,
    focus: FocusRequester,
    onSignIn: () -> Unit,
) {
    Box(Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.md, vertical = OnvoSpacing.sm)) {
        when {
            state.isClosed -> Hint(tr("stories.comments.ended"), Modifier.align(Alignment.Center).padding(OnvoSpacing.lg), OnvoIcon.Clock)
            state.me != null -> Field(state, state.me, onIntent, focus)
            else -> Guest(onSignIn)
        }
    }
}

@Composable
private fun Field(
    state: CommentsState,
    me: Author,
    onIntent: (CommentsIntent) -> Unit,
    focus: FocusRequester,
) {
    val haptics = rememberHaptics()
    val motion = OnvoTheme.motion
    Column(Modifier.fillMaxWidth().background(OnvoTheme.colors.fill, OnvoShape.card)) {
        AnimatedVisibility(state.target != null, enter = motion.unfold, exit = motion.fold) {
            state.target?.let { Answering(it) { onIntent(CommentsIntent.Answer(null)) } }
        }
        Row(Modifier.padding(4.dp), Arrangement.spacedBy(4.dp), Alignment.Bottom) {
            IdentityButton(state.isAnonymous, me) { onIntent(CommentsIntent.SetAnonymous(!state.isAnonymous)) }
            GrowingTextField(
                state.draft,
                { onIntent(CommentsIntent.Write(it)) },
                tr(if (state.isAnonymous) "stories.comments.anonPlaceholder" else "stories.addComment"),
                Modifier.weight(1f).padding(vertical = 11.dp),
                maxLines = 5,
                style = OnvoTheme.type.callout,
                focusRequester = focus,
            )
            Box(Modifier.size(46.dp), Alignment.Center) {
                IconButton(
                    OnvoIcon.ArrowUp,
                    tr("stories.send"),
                    {
                        haptics.tap()
                        onIntent(CommentsIntent.Send)
                    },
                    surface = IconButtonSurface.Action,
                    enabled = state.canSend,
                    size = 36.dp,
                )
            }
        }
        Notes(state)
    }
}

/** Whose name stands on the comment. A tap changes it. */
@Composable
private fun IdentityButton(
    isAnonymous: Boolean,
    me: Author,
    onClick: () -> Unit,
) {
    val name = if (isAnonymous) tr("guest.name") else me.name
    Box(
        Modifier
            .namedButton(tr("stories.comments.identity"), haptic = Haptic.Select, scale = 0.9f, onClick = onClick)
            .semantics { stateDescription = name }
            .size(46.dp),
        Alignment.Center,
    ) {
        Avatar(if (isAnonymous) null else me.avatarUrl, name, size = 32.dp, isGuest = isAnonymous)
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(3.dp)
                .size(17.dp)
                .background(OnvoTheme.colors.cardRaised, OnvoShape.pill),
            Alignment.Center,
        ) { Icon(OnvoIcon.Repost, null, size = 11.dp, tint = OnvoTheme.colors.text) }
    }
}

@Composable
private fun Answering(
    target: StoryComment,
    onCancel: () -> Unit,
) {
    val name = if (target.isAnonymous) tr("guest.name") else target.author.name
    Row(Modifier.padding(start = OnvoSpacing.lg, top = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            tr("stories.replyingTo", "name" to name),
            Modifier.weight(1f),
            style = OnvoTheme.type.meta.copy(fontWeight = FontWeight.SemiBold),
            color = OnvoTheme.colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        IconButton(OnvoIcon.Close, tr("common.cancel"), onCancel, size = 32.dp)
    }
}

@Composable
private fun Notes(state: CommentsState) {
    val motion = OnvoTheme.motion
    AnimatedVisibility(state.isAnonymous || state.left <= 100 || state.problem != null, enter = motion.unfold, exit = motion.fold) {
        Column(
            Modifier.padding(start = OnvoSpacing.lg, end = OnvoSpacing.lg, bottom = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
            Arrangement.spacedBy(4.dp),
        ) {
            if (state.isAnonymous) {
                Text(tr("stories.comments.anonNote"), style = OnvoTheme.type.caption, color = OnvoTheme.colors.textSecondary)
            }
            when (state.problem) {
                CommentProblem.ParentGone -> Hint(tr("stories.comments.parentGone"), icon = OnvoIcon.Alert, tone = HintTone.Danger)
                CommentProblem.TooFast -> Hint(tr("toast.rateLimited"), icon = OnvoIcon.Clock, tone = HintTone.Danger)
                null -> Unit
            }
            if (state.left <= 100) CharacterCount(state.draft.trim().length, StoryComment.MAX_LENGTH)
        }
    }
}

@Composable
private fun Guest(onSignIn: () -> Unit) {
    val surface = Modifier.fillMaxWidth().background(OnvoTheme.colors.fill, OnvoShape.card).padding(OnvoSpacing.lg)
    val words = @Composable { modifier: Modifier ->
        Text(tr("stories.guest.prompt"), modifier, style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
    }
    val button = @Composable { OnvoButton(tr("auth.login.submit"), onSignIn) }
    if (isLargeText()) {
        Column(surface, Arrangement.spacedBy(OnvoSpacing.sm)) {
            words(Modifier)
            button()
        }
    } else {
        Row(surface, Arrangement.spacedBy(OnvoSpacing.md), Alignment.CenterVertically) {
            words(Modifier.weight(1f))
            button()
        }
    }
}

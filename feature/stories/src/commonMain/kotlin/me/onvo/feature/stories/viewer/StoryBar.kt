package me.onvo.feature.stories.viewer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import me.onvo.design.components.CappedText
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.OnvoButton
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.motion.AnimatedCount
import me.onvo.design.motion.pop
import me.onvo.design.text.formatCount
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.stories.Story
import me.onvo.feature.stories.logic.namedButton

/** What can be done about the story, under the card: answer and like, or see who did. */
@Composable
internal fun StoryBar(
    story: Story,
    state: StoryViewerState,
    isWriting: Boolean,
    focus: FocusRequester,
    onIntent: (StoryViewerIntent) -> Unit,
    onShare: (Story) -> Unit,
    onSignIn: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isOwn = state.isOwn(story)
    val viewers = @Composable {
        CountButton(OnvoIcon.Eye, story.views, tr("stories.activity.a11y.viewers", "count" to story.views)) {
            onIntent(StoryViewerIntent.Show(StoryPanel.Activity(showsLikes = false)))
        }
    }
    val like = @Composable { LikeButton(story, isOwn, onIntent) }
    val share = @Composable { IconButton(OnvoIcon.Share, tr("stories.viewer.share"), { onShare(story) }) }
    val comments = @Composable {
        IconButton(OnvoIcon.Comment, tr("stories.comments"), { onIntent(StoryViewerIntent.Show(StoryPanel.Comments)) })
    }
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Row(
            modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = OnvoSpacing.md, vertical = 10.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            when {
                state.isOver(story.id) -> {
                    // Its author can still read what came of it.
                    if (isOwn) viewers()
                    Spacer(Modifier.weight(1f))
                    OnvoButton(tr("common.close"), onClose, kind = ButtonKind.Secondary)
                    Spacer(Modifier.weight(1f))
                    if (isOwn) comments()
                }
                isOwn -> {
                    viewers()
                    Spacer(Modifier.weight(1f))
                    like()
                    share()
                    comments()
                }
                state.isMember -> {
                    StoryReplyField(story, state, isWriting, focus, onIntent, Modifier.weight(1f))
                    AnimatedVisibility(
                        !isWriting,
                        enter = fadeIn(OnvoMotion.fade()) + expandHorizontally(OnvoMotion.control()),
                        exit = fadeOut(OnvoMotion.fade()) + shrinkHorizontally(OnvoMotion.control()),
                    ) {
                        Row(Modifier.padding(start = OnvoSpacing.xs)) {
                            like()
                            share()
                            comments()
                        }
                    }
                }
                isLargeText() ->
                    Column(Modifier.weight(1f), Arrangement.spacedBy(OnvoSpacing.sm)) {
                        GuestPrompt(Modifier)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OnvoButton(tr("auth.login.submit"), onSignIn, size = ButtonSize.Small)
                            share()
                            comments()
                        }
                    }
                else -> {
                    Row(Modifier.weight(1f), Arrangement.spacedBy(OnvoSpacing.sm), Alignment.CenterVertically) {
                        GuestPrompt(Modifier.weight(1f))
                        OnvoButton(tr("auth.login.submit"), onSignIn, size = ButtonSize.Small)
                    }
                    share()
                    comments()
                }
            }
        }
    }
}

@Composable
private fun GuestPrompt(modifier: Modifier) =
    Text(tr("stories.guest.prompt"), modifier, style = OnvoTheme.type.meta, color = Color.White.copy(alpha = 0.8f))

@Composable
private fun LikeButton(
    story: Story,
    isOwn: Boolean,
    onIntent: (StoryViewerIntent) -> Unit,
) {
    val haptics = rememberHaptics()
    Row(verticalAlignment = Alignment.CenterVertically) {
        LikeBurst(story) {
            IconButton(
                icon = OnvoIcon.Heart,
                label = tr(if (story.liked) "stories.like.undo" else "stories.like"),
                onClick = {
                    haptics.tap()
                    onIntent(StoryViewerIntent.ToggleLike)
                },
                modifier = Modifier.pop(story.liked),
                isOn = story.liked,
                tint = OnvoTheme.colors.heart,
            )
        }
        if (story.likes > 0) {
            val label = tr("stories.like.a11y.count", "count" to story.likes)
            // Only the author may see who it was.
            val opens =
                if (isOwn) {
                    Modifier.namedButton(label) { onIntent(StoryViewerIntent.Show(StoryPanel.Activity(showsLikes = true))) }
                } else {
                    Modifier.clearAndSetSemantics { contentDescription = label }
                }
            Row(opens.heightIn(min = 44.dp).padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) { Count(story.likes) }
        }
    }
}

/** An icon with a number that opens a list. The number is there from the first look on, also when it is zero. */
@Composable
private fun CountButton(
    icon: OnvoIcon,
    count: Int,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .namedButton(label, onClick = onClick)
            .heightIn(min = 44.dp)
            .widthIn(min = OnvoSize.touch)
            .padding(horizontal = OnvoSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, size = 24.dp, tint = Color.White)
        Count(count)
    }
}

@Composable
private fun Count(count: Int) = CappedText {
    val text = formatCount(count)
    AnimatedCount(count.toLong(), Modifier.clearAndSetSemantics {}, OnvoTheme.type.label, Color.White) {
        if (it ==
            count.toLong()
        ) {
            text
        } else {
            it.toString()
        }
    }
}

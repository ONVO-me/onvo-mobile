package me.onvo.feature.games.replies

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import me.onvo.design.components.InlineErrorState
import me.onvo.design.components.SkeletonRow
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.CommentList
import me.onvo.domain.games.GameComment

/** A comment with the replies below it. */
@Composable
internal fun CommentThread(
    comment: GameComment,
    state: RepliesState,
    taps: CommentTaps,
    modifier: Modifier = Modifier,
    highlighted: String? = null,
) {
    val isOpen = comment.id in state.discussion.openThreads
    // Stays known while the thread closes, so that it has something to fold away.
    val thread = state.discussion.threads[comment.id]
    Column(modifier.fillMaxWidth()) {
        CommentRow(comment, state, taps, Modifier.highlight(comment.id == highlighted).padding(top = 10.dp), isThreadOpen = isOpen)
        AnimatedVisibility(
            isOpen && thread != null,
            enter = fadeIn(OnvoTheme.motion.fade()) + expandVertically(OnvoTheme.motion.layout()),
            exit = fadeOut(OnvoTheme.motion.fade()) + shrinkVertically(OnvoTheme.motion.layout()),
        ) {
            Column(Modifier.padding(start = 46.dp)) {
                thread?.items?.forEach { reply ->
                    key(reply.id) {
                        CommentRow(reply, state, taps, Modifier.highlight(reply.id == highlighted).padding(top = 6.dp), isReply = true)
                    }
                }
                if (thread != null) Ending(thread) { taps.onIntent(RepliesIntent.MoreOfThread(comment)) }
            }
        }
    }
}

@Composable
private fun Ending(
    thread: CommentList,
    onMore: () -> Unit,
) {
    when {
        thread.error != null -> InlineErrorState(thread.error, onMore)
        !thread.isLoaded -> SkeletonRow(Modifier.padding(vertical = 10.dp), avatar = 28.dp, margin = 0.dp)
        thread.hasMore ->
            OnvoButton(tr("games.replies.more"), onMore, kind = ButtonKind.Plain, size = ButtonSize.Small, isLoading = thread.isLoadingMore)
    }
}

/** A soft light behind the comment a link was about. It reaches a little over the text. */
@Composable
private fun Modifier.highlight(isOn: Boolean): Modifier {
    val color by animateColorAsState(OnvoTheme.colors.accentSoft.let { if (isOn) it else it.copy(alpha = 0f) }, OnvoTheme.motion.fade())
    return drawBehind {
        if (color.alpha == 0f) return@drawBehind
        val reach = OnvoSpacing.sm.toPx()
        drawRoundRect(color, Offset(-reach, 0f), Size(size.width + 2 * reach, size.height), CornerRadius(OnvoRadius.lg.toPx()))
    }
}

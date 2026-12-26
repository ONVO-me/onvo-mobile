package me.onvo.feature.games.replies

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import me.onvo.design.components.InfoNote
import me.onvo.design.components.SectionHeader
import me.onvo.design.components.SkeletonRow
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.feature.games.page.PageWords
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route

/** The newest comments on the game page, with the place to write one. */
@Composable
internal fun GameRepliesSection(
    game: Game,
    state: RepliesState,
    taps: CommentTaps,
    focus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val navigator = LocalNavigator.current
    val list = state.discussion.comments
    val seeAll = { navigator.open(Route.GameReplies(game.id)) }
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md)) {
        SectionHeader(tr("games.replies.title"), count = game.replyCount.takeIf { it > 0 })
        ReplyComposer(state, taps.onIntent, focus)
        val error = list.error
        when {
            list.items.isNotEmpty() -> {
                val shown = list.items.take(MOST_COMMENTS)
                Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xs)) {
                    shown.forEach { comment -> key(comment.id) { CommentThread(comment, state, taps) } }
                }
                if (list.items.size > shown.size || list.hasMore) {
                    OnvoButton(tr("games.replies.all"), seeAll, kind = ButtonKind.Secondary, fullWidth = true)
                }
            }
            error != null ->
                InfoNote(
                    PageWords.failure(error, "games.replies.load.failed"),
                    icon = OnvoIcon.Alert,
                    actionTitle = tr("games.error.retry"),
                    onAction = { taps.onIntent(RepliesIntent.Refresh) },
                )
            list.isLoaded -> Text(tr("games.replies.empty"), style = OnvoTheme.type.callout, color = OnvoTheme.colors.textSecondary)
            else -> Column { repeat(2) { SkeletonRow(avatar = 36.dp, margin = 0.dp) } }
        }
    }
}

private const val MOST_COMMENTS = 3

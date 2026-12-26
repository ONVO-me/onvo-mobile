package me.onvo.shared.posts.sheets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.error.AppError
import me.onvo.core.format.OnvoFormat
import me.onvo.core.result.AppResult
import me.onvo.core.result.map
import me.onvo.core.state.LoadState
import me.onvo.core.state.begin
import me.onvo.core.state.finish
import me.onvo.core.state.value
import me.onvo.design.components.Choice
import me.onvo.design.components.EmptyState
import me.onvo.design.components.ErrorState
import me.onvo.design.components.SegmentedPills
import me.onvo.design.components.SkeletonList
import me.onvo.design.components.SkeletonRow
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.SheetStyle
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostsRepository
import me.onvo.domain.posts.Reposter
import me.onvo.shared.people.FollowButton
import me.onvo.shared.people.PersonRow
import me.onvo.shared.posts.desk.LocalPostCommands
import me.onvo.shared.posts.postServices

enum class ReactionKind { Likes, Reposts }

/** One line of the sheet. One person can be here for a repost and again for every quote. */
data class Reaction(
    val id: String,
    val person: Author,
    val quote: Reposter.Quote? = null,
)

/** Who liked and who reposted a post. */
@Composable
fun ReactionsSheet(
    post: Post,
    onDismiss: () -> Unit,
) {
    val services = postServices()
    val commands = LocalPostCommands.current
    val likes = post.counts.likes
    // Who reposted a post that only some may see is nobody's business.
    val reposts = if (post.canRepost) post.counts.reposts else 0
    var tab by rememberSaveable { mutableStateOf(if (likes > 0 || reposts == 0) ReactionKind.Likes else ReactionKind.Reposts) }
    var lists by remember { mutableStateOf(emptyMap<ReactionKind, LoadState<ImmutableList<Reaction>>>()) }
    var attempt by remember { mutableIntStateOf(0) }
    val list = lists[tab] ?: LoadState.Loading
    LaunchedEffect(tab, attempt) {
        if (services == null || list.value != null) return@LaunchedEffect
        lists += tab to list.begin()
        lists += tab to (lists[tab] ?: LoadState.Loading).finish(services.posts.reactions(post.id, tab))
    }
    OnvoSheet(onDismiss, SheetStyle.Half) {
        ReactionsList(
            tab = tab,
            likes = likes,
            reposts = reposts,
            list = list,
            onTab = { tab = it },
            onRetry = { attempt++ },
            onOpenPerson = {
                onDismiss()
                commands.openProfile(it)
            },
        )
    }
}

internal suspend fun PostsRepository.reactions(
    messageId: String,
    kind: ReactionKind,
): AppResult<ImmutableList<Reaction>, AppError> = when (kind) {
    ReactionKind.Likes -> likers(messageId).map { rows -> rows.map { Reaction(it.id, it.user) }.toImmutableList() }
    ReactionKind.Reposts -> reposters(messageId).map { rows -> rows.map { Reaction(it.id, it.user, it.quote) }.toImmutableList() }
}

@Composable
internal fun ReactionsList(
    tab: ReactionKind,
    likes: Int,
    reposts: Int,
    list: LoadState<ImmutableList<Reaction>>,
    onTab: (ReactionKind) -> Unit,
    onRetry: () -> Unit,
    onOpenPerson: (Author) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        val hasBoth = likes > 0 && reposts > 0
        val one = if (tab == ReactionKind.Likes) "post.likesLabel" to likes else "post.repostsLabel" to reposts
        SheetHeader(if (hasBoth) tr("post.interactions") else titled(tr(one.first), one.second))
        if (hasBoth) {
            // The numbers come from the post. The lists can be shorter: they end at fifty and leave
            // out people who hide their likes.
            SegmentedPills(
                selection = tab,
                choices =
                    persistentListOf(
                        Choice(ReactionKind.Likes, titled(tr("post.likesLabel"), likes), OnvoIcon.Heart),
                        Choice(ReactionKind.Reposts, titled(tr("post.repostsLabel"), reposts), OnvoIcon.Repost),
                    ),
                onSelect = onTab,
                modifier = Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.sm),
                fullWidth = true,
            )
        }
        when (list) {
            LoadState.Idle, LoadState.Loading -> SkeletonList(8) { SkeletonRow(avatar = 46.dp) }
            is LoadState.Failed -> ErrorState(list.problem, onRetry = onRetry)
            is LoadState.Loaded -> People(list.content, tab, onOpenPerson)
        }
    }
}

private fun titled(
    name: String,
    count: Int,
) = if (count > 0) "$name · ${OnvoFormat.compact(count)}" else name

@Composable
private fun People(
    rows: ImmutableList<Reaction>,
    tab: ReactionKind,
    onOpen: (Author) -> Unit,
) {
    if (rows.isEmpty()) {
        EmptyState(tr("search.noResults"), icon = if (tab == ReactionKind.Likes) OnvoIcon.Heart else OnvoIcon.Repost)
        return
    }
    val commands = LocalPostCommands.current
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.sm)) {
        items(rows, key = { it.id }) { row ->
            Column {
                PersonRow(row.person, onClick = { onOpen(row.person) }) { FollowButton(row.person) }
                val text = row.quote?.body
                if (!text.isNullOrBlank()) QuoteLine(text) { onOpen(row.person) }
            }
        }
    }
}

/** What they said about it. The list does not name the post of the quote, so the profile has it. */
@Composable
private fun QuoteLine(
    text: String,
    onOpen: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(onClick = onOpen)
            .heightIn(min = OnvoSize.touch)
            .padding(start = 58.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(OnvoIcon.Quote, null, size = 14.dp, tint = OnvoTheme.colors.textSecondary)
        Text(text, style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

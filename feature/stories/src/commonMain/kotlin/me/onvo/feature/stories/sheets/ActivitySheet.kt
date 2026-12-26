package me.onvo.feature.stories.sheets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.time.Clock
import kotlinx.collections.immutable.persistentListOf
import me.onvo.core.state.LoadState
import me.onvo.design.components.Choice
import me.onvo.design.components.EmptyState
import me.onvo.design.components.ErrorState
import me.onvo.design.components.InfoNote
import me.onvo.design.components.SegmentedPills
import me.onvo.design.components.SkeletonList
import me.onvo.design.components.SkeletonRow
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.SheetHeader
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.RelativeTimeText
import me.onvo.design.text.formatCount
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.domain.stories.StoryViewer
import me.onvo.feature.stories.logic.timeLeft
import me.onvo.shared.people.PersonRow

/** Who saw and who liked the own story. */
@Composable
internal fun ColumnScope.ActivitySheet(
    state: ActivityState,
    onIntent: (ActivityIntent) -> Unit,
    onShare: () -> Unit,
    onPerson: (Author) -> Unit,
    onLeave: () -> Unit = {},
    clock: Clock = Clock.System,
) {
    val end = state.story?.expiresAt?.takeIf { it > clock.now() }
    SheetHeader(tr("stories.activity.title"), subtitle = end?.let { tr("stories.viewer.endsIn", "time" to timeLeft(it - clock.now())) })
    SegmentedPills(
        selection = state.showsLikes,
        choices =
            persistentListOf(
                Choice(false, tr("stories.viewers"), OnvoIcon.Eye, state.viewerCount),
                Choice(true, tr("stories.likes"), OnvoIcon.Heart, state.likeCount),
            ),
        onSelect = { onIntent(ActivityIntent.Choose(it)) },
        modifier = Modifier.padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.sm),
        fullWidth = true,
        label = tr("stories.activity.title"),
    )
    when (val shown = state.shown) {
        LoadState.Idle, LoadState.Loading -> SkeletonList(6, Modifier.padding(top = OnvoSpacing.md)) { SkeletonRow() }
        is LoadState.Failed ->
            ErrorState(
                shown.problem,
                onRetry = { onIntent(ActivityIntent.Load) },
                message = tr(if (state.showsLikes) "stories.activity.likesError" else "stories.activity.viewersError"),
            )
        is LoadState.Loaded ->
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(start = OnvoSpacing.page, end = OnvoSpacing.page, bottom = OnvoSpacing.xl),
            ) {
                if (state.hidesSomebody) {
                    item(
                        "note",
                    ) { InfoNote(tr("stories.activity.privateNote"), Modifier.padding(vertical = OnvoSpacing.sm), OnvoIcon.Lock) }
                }
                if (shown.content.isEmpty() && state.count == 0) item("empty") { Nobody(state.showsLikes, onShare) }
                items(shown.content, key = { it.id }, contentType = { "person" }) { viewer ->
                    ViewerRow(viewer, showsLike = !state.showsLikes, onPerson, onLeave, Modifier.animateItem())
                }
                if (state.isCut) {
                    item("latest") {
                        Text(
                            tr("stories.activity.latest", "count" to formatCount(state.most)),
                            Modifier.fillMaxWidth().padding(vertical = OnvoSpacing.lg),
                            style = OnvoTheme.type.meta,
                            color = OnvoTheme.colors.textSecondary,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
    }
}

@Composable
private fun Nobody(
    isAboutLikes: Boolean,
    onShare: () -> Unit,
) = EmptyState(
    title = tr(if (isAboutLikes) "stories.noLikes" else "stories.noViewers"),
    modifier = Modifier.fillMaxWidth().padding(top = OnvoSpacing.xl),
    icon = if (isAboutLikes) OnvoIcon.Heart else OnvoIcon.Eye,
    message = tr("stories.activity.emptyHint"),
) { OnvoButton(tr("stories.viewer.share"), onShare, icon = OnvoIcon.Share) }

@Composable
private fun ViewerRow(
    viewer: StoryViewer,
    showsLike: Boolean,
    onPerson: (Author) -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier,
) {
    val person = viewer.user ?: Author.Guest
    PersonRow(
        person,
        modifier,
        hasMenu = !person.isGuest,
        onClick = if (person.isGuest) null else ({ onPerson(person) }),
        onLeave = onLeave,
    ) {
        Row(Modifier.heightIn(min = 44.dp), Arrangement.spacedBy(OnvoSpacing.sm), Alignment.CenterVertically) {
            RelativeTimeText(viewer.viewedAt)
            if (showsLike && viewer.liked) {
                Icon(OnvoIcon.Heart, tr("stories.activity.a11y.liked"), isSolid = true, size = 18.dp, tint = OnvoTheme.colors.heart)
            }
        }
    }
}

package me.onvo.shared.posts.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.onvo.core.error.AppError
import me.onvo.core.error.isOffline
import me.onvo.core.paging.PagedState
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.ErrorState
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.Spinner
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.posts.Post

/** The last row: more is coming, more failed, or this was everything. */
@Composable
fun PostListEnd(
    state: PagedState<Post>,
    onRetry: () -> Unit,
) {
    val loading = tr("common.loading")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(OnvoSpacing.lg),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            state.moreError != null -> {
                Text(
                    tr("timeline.loadError"),
                    Modifier.weight(1f, fill = false),
                    OnvoTheme.colors.textSecondary,
                    style = OnvoTheme.type.meta,
                )
                OnvoButton(tr("timeline.retry"), onRetry, kind = ButtonKind.Secondary, size = ButtonSize.Small)
            }
            state.hasMore ->
                Spinner(
                    Modifier.semantics {
                        contentDescription = loading
                        liveRegion = LiveRegionMode.Polite
                    },
                    color = OnvoTheme.colors.textTertiary,
                )
            state.items.size > 3 -> Text(tr("timeline.caughtUp"), color = OnvoTheme.colors.textSecondary, style = OnvoTheme.type.meta)
        }
    }
}

/** The page could not be loaded and there is nothing saved. */
@Composable
fun PostListFailure(
    error: AppError,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ErrorState(error, modifier, onRetry, message = if (error.isOffline) tr("feed.home.offlineEmpty.text") else null)
}

/** A list that has no posts and no better words for it. */
@Composable
fun NoPosts(modifier: Modifier = Modifier) = EmptyState(tr("discover.empty"), modifier, art = EmptyArt.Timeline)

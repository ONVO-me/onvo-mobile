package me.onvo.feature.rooms.create

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import me.onvo.design.components.InfoNote
import me.onvo.design.components.LoadMoreEffect
import me.onvo.design.components.SearchField
import me.onvo.design.components.SectionHeader
import me.onvo.design.components.isLargeText
import me.onvo.design.components.pressableRow
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.feature.rooms.create.CreateContract.Chooser
import me.onvo.feature.rooms.create.CreateContract.Intent
import me.onvo.feature.rooms.parts.ChoiceGameRow
import me.onvo.feature.rooms.parts.LinkField
import me.onvo.feature.rooms.parts.gameChoices
import me.onvo.shared.cards.rooms.HostGameTile

/** The game a new room is for: played last, saved, every other one, or from a link. */
@Composable
internal fun GameChooser(
    state: Chooser,
    onIntent: (Intent) -> Unit,
    onPaste: () -> Unit,
) {
    val list = rememberLazyListState()
    LoadMoreEffect(list, state.found) { onIntent(Intent.MoreGames) }
    Column(Modifier.fillMaxSize()) {
        SearchField(
            state.text,
            { onIntent(Intent.Search(it)) },
            tr("rooms.filter.searchGames"),
            Modifier.padding(horizontal = OnvoSpacing.page).padding(bottom = OnvoSpacing.sm),
            isLoading = state.found.isRefreshing,
        )
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, PaddingValues(bottom = OnvoSpacing.xl)) {
            if (state.isSolo) {
                item("solo") { InfoNote(tr("rooms.paste.solo"), Modifier.padding(OnvoSpacing.page), OnvoIcon.Person) }
            }
            if (state.text.isBlank()) {
                if (state.recent.isNotEmpty()) item("recent") { Shelf(tr("rooms.recent"), state.recent, onIntent) }
                if (state.saved.isNotEmpty()) item("saved") { Shelf(tr("rooms.saved"), state.saved, onIntent) }
                if (state.recent.isNotEmpty() || state.saved.isNotEmpty()) {
                    item("popular") {
                        SectionHeader(tr("rooms.popular"), Modifier.padding(horizontal = OnvoSpacing.page).padding(top = OnvoSpacing.lg))
                    }
                }
            }
            gameChoices(state.found, { onIntent(Intent.RetrySearch) }, { onIntent(Intent.MoreGames) }) { game ->
                ChoiceGameRow(game, Modifier.pressableRow { onIntent(Intent.Choose(game)) }) {
                    Icon(OnvoIcon.ChevronRight, null, size = 18.dp, tint = OnvoTheme.colors.textTertiary)
                }
            }
            // For what the list can not offer.
            if (state.text.isBlank()) {
                item("link") {
                    LinkField(
                        state.link,
                        { onIntent(Intent.TypeLink(it)) },
                        { onIntent(Intent.RetryLink) },
                        { onIntent(Intent.Choose(it)) },
                        tr("rooms.create"),
                        Modifier.padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.xl),
                        onPaste,
                    )
                }
            }
        }
    }
}

@Composable
private fun Shelf(
    title: String,
    games: List<Game>,
    onIntent: (Intent) -> Unit,
) {
    Column(Modifier.padding(top = OnvoSpacing.md), Arrangement.spacedBy(OnvoSpacing.md)) {
        SectionHeader(title, Modifier.padding(horizontal = OnvoSpacing.page))
        LazyRow(
            contentPadding = PaddingValues(horizontal = OnvoSpacing.page),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        ) {
            items(games, key = { it.id }) { game ->
                HostGameTile(game, { onIntent(Intent.Choose(game)) }, Modifier.width(if (isLargeText()) 220.dp else 150.dp))
            }
        }
    }
}

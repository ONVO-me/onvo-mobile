package me.onvo.feature.rooms.directory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.paging.PagedState
import me.onvo.design.components.LoadMoreEffect
import me.onvo.design.components.SearchField
import me.onvo.design.components.pressableRow
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.SheetStyle
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.motion.pop
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameLimits
import me.onvo.domain.games.GamesRepository
import me.onvo.feature.rooms.parts.ChoiceGameRow
import me.onvo.feature.rooms.parts.GameSearch
import me.onvo.feature.rooms.parts.gameChoices
import org.koin.compose.koinInject

/** Limits the rooms to some games. Nothing changes until Apply. */
@Composable
internal fun GameFilterSheet(
    chosen: List<Game>,
    onApply: (List<Game>) -> Unit,
    onDismiss: () -> Unit,
    games: GamesRepository = koinInject(),
) {
    val scope = rememberCoroutineScope()
    val search = remember(games) { GameSearch(scope, games) }
    LaunchedEffect(search) { search.load() }
    val text by search.text.collectAsStateWithLifecycle()
    val found by search.found.collectAsStateWithLifecycle()
    OnvoSheet(onDismiss, SheetStyle.Tall) {
        GameFilterContent(chosen, text, found, search::search, search::retry, search::loadMore, onApply)
    }
}

@Composable
internal fun ColumnScope.GameFilterContent(
    chosen: List<Game>,
    text: String,
    found: PagedState<Game>,
    onSearch: (String) -> Unit,
    onRetry: () -> Unit,
    onMore: () -> Unit,
    onApply: (List<Game>) -> Unit,
) {
    var choice by remember { mutableStateOf(chosen) }
    val ids = choice.mapTo(HashSet()) { it.id }
    val isFull = choice.size >= GameLimits.directoryGames
    val list = rememberLazyListState()
    val status =
        when {
            choice.isEmpty() -> tr("rooms.filter.allGames")
            isFull -> tr("rooms.filter.max", "max" to GameLimits.directoryGames)
            else -> tr("rooms.filter.selected", "count" to choice.size)
        }
    SheetHeader(tr("rooms.filter.game"), subtitle = status)
    SearchField(
        text,
        onSearch,
        tr("rooms.filter.searchGames"),
        Modifier.padding(horizontal = OnvoSpacing.page).padding(bottom = OnvoSpacing.sm),
        isLoading = found.isRefreshing,
    )
    LoadMoreEffect(list, found, onLoadMore = onMore)
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), list) {
        gameChoices(found, onRetry, onMore) { game ->
            val isChosen = game.id in ids
            FilterRow(game, isChosen, isEnabled = isChosen || !isFull) {
                choice = if (isChosen) choice.filterNot { it.id == game.id } else choice + game
            }
        }
    }
    Column(Modifier.padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.md)) {
        Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
            if (choice.isNotEmpty()) {
                OnvoButton(tr("rooms.filter.clearAll"), { choice = emptyList() }, kind = ButtonKind.Secondary, size = ButtonSize.Large)
            }
            OnvoButton(tr("rooms.filter.apply"), { onApply(choice) }, Modifier.weight(1f), size = ButtonSize.Large, fullWidth = true)
        }
    }
}

@Composable
private fun FilterRow(
    game: Game,
    isChosen: Boolean,
    isEnabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = OnvoTheme.colors
    ChoiceGameRow(
        game,
        Modifier
            .pressableRow(isEnabled, role = Role.Checkbox, onClick = onClick)
            .semantics { selected = isChosen }
            .alpha(if (isEnabled) 1f else 0.42f),
    ) {
        Icon(
            if (isChosen) OnvoIcon.CheckCircle else OnvoIcon.PlusCircle,
            null,
            Modifier.pop(isChosen),
            isSolid = isChosen,
            size = 24.dp,
            tint = if (isChosen) colors.accent else colors.textTertiary,
        )
    }
}

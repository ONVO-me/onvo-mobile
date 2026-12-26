package me.onvo.feature.games.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.toImmutableList
import me.onvo.design.components.ChipBar
import me.onvo.design.components.Choice
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.domain.games.GameCategory
import me.onvo.feature.games.state.GameListIntent
import me.onvo.feature.games.state.GameListState

/** Genres side by side, and the button for everything else that narrows a list. */
@Composable
internal fun GenreBar(
    list: GameListState,
    onIntent: (GameListIntent) -> Unit,
    margin: Dp,
    modifier: Modifier = Modifier,
) {
    val language = LocalLanguage.current
    val all = tr("games.genre.all")
    val names = GameCategory.entries.map { tr(it.titleKey) }
    val choices =
        remember(language) {
            buildList<Choice<GameCategory?>> {
                add(Choice(null, all))
                GameCategory.entries.forEachIndexed { index, genre -> add(Choice(genre, names[index])) }
            }.toImmutableList()
        }
    Row(modifier.padding(end = margin), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        ChipBar(
            list.query.category,
            choices,
            { onIntent(GameListIntent.Genre(it)) },
            Modifier.weight(1f),
            label = tr("games.genre.label"),
            margin = margin,
        )
        FilterButton(list, onIntent)
    }
}

/** Opens the filters, and counts the ones in use. */
@Composable
internal fun FilterButton(
    list: GameListState,
    onIntent: (GameListIntent) -> Unit,
    modifier: Modifier = Modifier,
    surface: IconButtonSurface = IconButtonSurface.Fill,
) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    IconButton(
        OnvoIcon.Sliders,
        tr(if (list.isFiltered) "games.filters.active" else "games.filters"),
        { isOpen = true },
        modifier,
        surface = surface,
        badge = list.filterCount,
    )
    if (isOpen) FilterSheet(list, onIntent) { isOpen = false }
}

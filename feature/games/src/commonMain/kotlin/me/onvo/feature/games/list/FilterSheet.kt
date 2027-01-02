package me.onvo.feature.games.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.Chip
import me.onvo.design.components.ChipRow
import me.onvo.design.components.FlowLayout
import me.onvo.design.components.ToggleRow
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.GameQuery
import me.onvo.feature.games.state.GameExtras
import me.onvo.feature.games.state.GameListIntent
import me.onvo.feature.games.state.GameListOrigin
import me.onvo.feature.games.state.GameListState

/** Every choice works at once, and the games behind the sheet follow. */
@Composable
internal fun FilterSheet(
    list: GameListState,
    onIntent: (GameListIntent) -> Unit,
    onDismiss: () -> Unit,
) = OnvoSheet(onDismiss) {
    SheetHeader(
        tr("games.filters"),
        trailing = {
            if (list.isFiltered) {
                OnvoButton(
                    tr("games.filters.clear"),
                    { onIntent(GameListIntent.ClearFilters) },
                    kind = ButtonKind.Plain,
                    size = ButtonSize.Small,
                )
            }
        },
    )
    FilterChoices(list, onIntent, onDismiss)
}

@Composable
internal fun FilterChoices(
    list: GameListState,
    onIntent: (GameListIntent) -> Unit,
    onDone: () -> Unit,
) = Column(
    Modifier.verticalScroll(rememberScrollState()).padding(top = OnvoSpacing.sm, bottom = OnvoSpacing.lg),
    Arrangement.spacedBy(OnvoSpacing.xl),
) {
    Group(tr("games.filters.sort")) {
        for (sort in GameQuery.Sort.entries) {
            Option(tr(sort.titleKey(list.origin)), list.query.sort == sort) { onIntent(GameListIntent.Sort(sort)) }
        }
    }
    Group(tr("games.filters.mode")) {
        for (mode in GameQuery.Mode.entries) {
            Option(tr(mode.titleKey), list.query.mode == mode) { onIntent(GameListIntent.Mode(mode)) }
        }
    }
    if (list.query.mode != GameQuery.Mode.Solo) {
        Group(tr("games.filters.group")) {
            val extras = list.extras
            Option(tr("games.filters.group.any"), extras.group == null) { onIntent(GameListIntent.Wish(extras.copy(group = null))) }
            for (group in GameExtras.groups) {
                val title = tr("games.filters.group.from", "count" to OnvoFormat.leftToRight(group.toString()))
                Option(title, extras.group == group) { onIntent(GameListIntent.Wish(extras.copy(group = group))) }
            }
        }
    }
    ToggleRow(
        tr("games.filters.guests"),
        list.extras.guests,
        { onIntent(GameListIntent.Wish(list.extras.copy(guests = it))) },
        detail = tr("games.filters.guests.detail"),
        icon = OnvoIcon.PersonPlus,
    )
    OnvoButton(
        tr("games.filters.done"),
        onDone,
        Modifier.padding(horizontal = OnvoSpacing.page),
        size = ButtonSize.Large,
        fullWidth = true,
    )
}

@Composable
private fun Group(
    title: String,
    options: @Composable () -> Unit,
) = Column(Modifier.padding(horizontal = OnvoSpacing.page), Arrangement.spacedBy(OnvoSpacing.md)) {
    Text(title, Modifier.semantics { heading() }, style = OnvoTheme.type.headline)
    FlowLayout { options() }
}

@Composable
private fun Option(
    title: String,
    isOn: Boolean,
    onClick: () -> Unit,
) = Chip(title, onClick, isOn = isOn, role = Role.RadioButton)

/** What narrows the list right now. A tap takes one of them away. */
@Composable
internal fun ActiveFilters(
    list: GameListState,
    onIntent: (GameListIntent) -> Unit,
    margin: Dp,
    modifier: Modifier = Modifier,
) {
    val extras = list.extras
    ChipRow(modifier, margin) {
        if (list.query.sort != list.base.sort) {
            Active(tr(list.query.sort.titleKey(list.origin))) { onIntent(GameListIntent.Sort(list.base.sort)) }
        }
        if (list.query.mode != list.base.mode) {
            Active(tr(list.query.mode.titleKey)) { onIntent(GameListIntent.Mode(list.base.mode)) }
        }
        extras.group?.let {
            Active(tr("games.filters.group.summary", "count" to it)) { onIntent(GameListIntent.Wish(extras.copy(group = null))) }
        }
        if (extras.guests) {
            Active(tr("games.filters.guests")) { onIntent(GameListIntent.Wish(extras.copy(guests = false))) }
        }
    }
}

@Composable
private fun Active(
    title: String,
    onClear: () -> Unit,
) = Chip(title, onClear, isOn = true, showsClear = true)

internal fun GameQuery.Sort.titleKey(origin: GameListOrigin): String = when (this) {
    GameQuery.Sort.Standard -> origin.standardSortKey
    GameQuery.Sort.Popular -> "games.sort.popular"
    GameQuery.Sort.Rating -> "games.sort.rating"
}

internal val GameQuery.Mode.titleKey: String
    get() =
        when (this) {
            GameQuery.Mode.All -> "games.filters.mode.all"
            GameQuery.Mode.Online -> "games.filters.multiplayer"
            GameQuery.Mode.Solo -> "games.filters.mode.solo"
            GameQuery.Mode.Interactive -> "games.filters.mode.interactive"
        }

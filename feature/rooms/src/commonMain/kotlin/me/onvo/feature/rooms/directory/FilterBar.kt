package me.onvo.feature.rooms.directory

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.design.components.Chip
import me.onvo.design.components.ChipRow
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.Haptic
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverPlaceholder
import me.onvo.design.media.RemoteImage
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.feature.rooms.directory.DirectoryContract.Intent
import me.onvo.feature.rooms.directory.DirectoryContract.State
import me.onvo.shared.cards.game.GameWords

/** The chips above the rooms. They stay in reach while the list scrolls. */
@Composable
internal fun FilterBar(
    state: State,
    onIntent: (Intent) -> Unit,
    margin: Dp,
    modifier: Modifier = Modifier,
) {
    Row(modifier.background(OnvoTheme.colors.canvas).padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        ChipRow(Modifier.weight(1f), margin) {
            if (!state.isOneGame) GameChip(state.games, onIntent)
            Chip(tr("rooms.filter.openSeats"), { onIntent(Intent.ToggleOpenSeats) }, isOn = state.filter.openSeats)
            if (!state.isMember && state.offersGuestFilter) {
                Chip(tr("rooms.filter.guests"), { onIntent(Intent.ToggleGuests) }, isOn = state.filter.guests)
            }
        }
        // Large text has one layout only, so there is nothing to choose.
        if (!isLargeText()) {
            val name = tr(if (state.showsRows) "rooms.view.list" else "rooms.view.grid")
            IconButton(
                if (state.showsRows) OnvoIcon.Grid else OnvoIcon.List,
                tr("rooms.view.label"),
                { onIntent(Intent.ToggleLayout) },
                Modifier.padding(end = margin - 10.dp).semantics { stateDescription = name },
            )
        }
    }
}

/** With the art of the chosen games, and its own cross to let go of them. */
@Composable
private fun GameChip(
    games: List<Game>,
    onIntent: (Intent) -> Unit,
) {
    val colors = OnvoTheme.colors
    val isLimited = games.isNotEmpty()
    val ink by animateColorAsState(if (isLimited) colors.canvas else colors.text, OnvoTheme.motion.fade())
    val surface by animateColorAsState(if (isLimited) colors.text else colors.fill, OnvoTheme.motion.fade())
    val title =
        when (games.size) {
            0 -> tr("rooms.filter.allGames")
            1 -> GameWords.title(games[0])
            else -> tr("rooms.filter.games", "count" to games.size)
        }
    val name = tr("rooms.filter.game")
    Box(Modifier.heightIn(min = OnvoSize.touch), Alignment.Center) {
        Row(Modifier.clip(OnvoShape.pill).background(surface), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier
                    .pressable({ onIntent(Intent.ChooseGames(true)) }, haptic = Haptic.Select, scale = 0.95f)
                    .semantics {
                        contentDescription = name
                        stateDescription = title
                    }.heightIn(min = 36.dp)
                    .padding(start = 14.dp, end = if (isLimited) 4.dp else 12.dp, top = 6.dp, bottom = 6.dp),
                Arrangement.spacedBy(7.dp),
                Alignment.CenterVertically,
            ) {
                if (isLimited) Covers(games) else Icon(OnvoIcon.Games, null, size = 17.dp, tint = ink)
                // The strip scrolls, so nothing else would ever cut a long title off.
                Label(title, Modifier.widthIn(max = 200.dp), OnvoTheme.type.meta.copy(fontWeight = FontWeight.SemiBold), ink)
                if (!isLimited) Icon(OnvoIcon.ChevronDown, null, size = 13.dp, tint = ink)
            }
            if (isLimited) {
                Box(
                    Modifier
                        .pressable(
                            { onIntent(Intent.SetGames(emptyList())) },
                            label = tr("rooms.filter.clearGames"),
                            haptic = Haptic.Select,
                        ).size(36.dp),
                    Alignment.Center,
                ) { Icon(OnvoIcon.Close, null, size = 13.dp, tint = ink) }
            }
        }
    }
}

@Composable
private fun Covers(games: List<Game>) {
    Row(horizontalArrangement = Arrangement.spacedBy((-7).dp)) {
        for (game in games.take(3)) {
            RemoteImage(
                game.cover,
                null,
                Modifier.size(20.dp).clip(OnvoShape.sm).border(1.dp, OnvoTheme.colors.text, OnvoShape.sm),
            ) { CoverPlaceholder(game.title, showsInitial = false) }
        }
    }
}

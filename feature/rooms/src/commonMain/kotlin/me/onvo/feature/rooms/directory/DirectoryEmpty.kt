package me.onvo.feature.rooms.directory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.onvo.design.components.Card
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.SectionHeader
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.feature.rooms.directory.DirectoryContract.Intent
import me.onvo.feature.rooms.directory.DirectoryContract.State
import me.onvo.shared.cards.rooms.HostGameTile

/** Nobody has a room open. The page then helps to open the first one. */
@Composable
internal fun DirectoryEmpty(
    state: State,
    onIntent: (Intent) -> Unit,
    onHost: (Game?) -> Unit,
    onIdeas: () -> Unit,
) {
    val games = state.hosts
    val isFiltered = state.games.isNotEmpty()
    Column(Modifier.fillMaxWidth().padding(top = OnvoSpacing.sm), Arrangement.spacedBy(OnvoSpacing.section)) {
        EmptyState(
            tr("rooms.empty.title"),
            art = EmptyArt.Rooms,
            message =
                tr(
                    when {
                        games.isEmpty() -> "rooms.empty.noGames"
                        isFiltered -> "rooms.game.empty"
                        else -> "rooms.empty.body"
                    },
                ),
        ) {
            if (games.isEmpty()) {
                OnvoButton(tr("rooms.empty.ideas"), onIdeas, icon = OnvoIcon.Sparkles, kind = ButtonKind.Secondary)
            } else {
                OnvoButton(hostTitle(state), { onHost(state.onlyGame) }, icon = OnvoIcon.Plus, size = ButtonSize.Large)
            }
        }
        if (games.size > 1 || (games.isNotEmpty() && !isFiltered)) HostTiles(games, onHost)
        Steps { onIntent(Intent.JoinByLink(true)) }
    }
}

@Composable
private fun HostTiles(
    games: List<Game>,
    onHost: (Game?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
        SectionHeader(tr("rooms.empty.pick"))
        BoxWithConstraints {
            val columns = if (isLargeText()) 1 else (maxWidth / 162.dp).toInt().coerceIn(1, 6)
            Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg)) {
                for (row in games.chunked(columns)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
                        for (game in row) HostGameTile(game, { onHost(game) }, Modifier.weight(1f))
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Steps(onLink: () -> Unit) {
    Card(spacing = OnvoSpacing.lg) {
        Text(tr("rooms.how.title"), Modifier.semantics { heading() }, style = OnvoTheme.type.headline)
        Step(OnvoIcon.Games, "rooms.how.game")
        Step(OnvoIcon.Hand, "rooms.how.approval")
        Step(OnvoIcon.Share, "rooms.how.share")
        OnvoButton(tr("rooms.link.title"), onLink, icon = OnvoIcon.Link, kind = ButtonKind.Secondary, fullWidth = true)
    }
}

@Composable
private fun Step(
    icon: OnvoIcon,
    key: String,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
        Icon(icon, null, size = 21.dp, tint = OnvoTheme.colors.accent)
        Text(tr(key), Modifier.weight(1f), style = OnvoTheme.type.callout, color = OnvoTheme.colors.textSecondary)
    }
}

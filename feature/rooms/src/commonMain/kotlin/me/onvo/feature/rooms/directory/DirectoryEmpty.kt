package me.onvo.feature.rooms.directory

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import me.onvo.design.components.Card
import me.onvo.design.components.SectionHeader
import me.onvo.design.components.cardSurface
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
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
    val message =
        tr(
            when {
                games.isEmpty() -> "rooms.empty.noGames"
                isFiltered -> "rooms.game.empty"
                else -> "rooms.empty.body"
            },
        )
    Column(Modifier.fillMaxWidth().padding(top = OnvoSpacing.sm), Arrangement.spacedBy(OnvoSpacing.section)) {
        EmptyHeroCard(message) {
            if (games.isEmpty()) {
                OnvoButton(
                    tr("rooms.empty.ideas"),
                    onIdeas,
                    icon = OnvoIcon.Sparkles,
                    kind = ButtonKind.Secondary,
                    size = ButtonSize.Large,
                    fullWidth = true,
                )
            } else {
                OnvoButton(
                    hostTitle(state),
                    { onHost(state.onlyGame) },
                    icon = OnvoIcon.Plus,
                    size = ButtonSize.Large,
                    fullWidth = true,
                )
            }
        }
        if (games.size > 1 || (games.isNotEmpty() && !isFiltered)) HostTiles(games, onHost)
        Steps { onIntent(Intent.JoinByLink(true)) }
    }
}

@Composable
private fun EmptyHeroCard(
    message: String,
    action: @Composable () -> Unit,
) {
    val colors = OnvoTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .cardSurface(OnvoShape.xxl)
            .padding(OnvoSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
    ) {
        // Seats around a table: two taken, one waiting.
        Row(
            modifier = Modifier.clearAndSetSemantics {},
            horizontalArrangement = Arrangement.spacedBy((-10).dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SeatCircle(OnvoIcon.People, colors.action, colors.onAction)
            SeatCircle(OnvoIcon.Games, colors.text, colors.canvas, Modifier.zIndex(1f).scale(1.16f))
            SeatCircle(OnvoIcon.Plus, colors.fill, colors.text)
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        ) {
            Text(tr("rooms.empty.title"), style = OnvoTheme.type.title, color = colors.text, textAlign = TextAlign.Center)
            Text(message, style = OnvoTheme.type.callout, color = colors.textSecondary, textAlign = TextAlign.Center)
        }
        action()
    }
}

@Composable
private fun SeatCircle(
    icon: OnvoIcon,
    ground: Color,
    ink: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .size(60.dp)
            .background(ground, CircleShape)
            .border(3.dp, OnvoTheme.colors.card, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, size = 24.dp, tint = ink)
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
        NumberedStep(1, "rooms.how.game")
        NumberedStep(2, "rooms.how.approval")
        NumberedStep(3, "rooms.how.share")
        OnvoButton(tr("rooms.link.title"), onLink, icon = OnvoIcon.Link, kind = ButtonKind.Secondary, fullWidth = true)
    }
}

@Composable
private fun NumberedStep(
    number: Int,
    key: String,
) {
    val colors = OnvoTheme.colors
    Row(
        modifier = Modifier.semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(28.dp).background(colors.action, CircleShape).clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = number.toString(),
                style = OnvoTheme.type.label.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onAction,
            )
        }
        Text(tr(key), Modifier.weight(1f), style = OnvoTheme.type.callout, color = colors.text)
    }
}

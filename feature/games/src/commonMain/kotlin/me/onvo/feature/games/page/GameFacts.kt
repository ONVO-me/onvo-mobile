package me.onvo.feature.games.page

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.CappedText
import me.onvo.design.components.ChipRow
import me.onvo.design.components.Hairline
import me.onvo.design.components.LiveDot
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.motion.AnimatedCount
import me.onvo.design.text.Label
import me.onvo.design.text.tabular
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.domain.games.GamePlayerOptions.Orientation
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.shared.cards.game.GameWords

/**
 * What decides whether somebody taps Play, at one glance: how good, with how many, what kind.
 * The cells scroll sideways, and the ones that lead somewhere can be tapped.
 */
@Composable
internal fun GameFacts(
    state: GamePageState,
    game: Game,
    onRatings: () -> Unit,
    modifier: Modifier = Modifier,
    margin: Dp,
) {
    val navigator = LocalNavigator.current
    val cells =
        buildList<@Composable () -> Unit> {
            game.playersOnline?.takeIf { it > 0 }?.let { online -> add { PlayingNow(online) } }
            game.ratingAverage?.takeIf { game.ratingCount > 0 && !state.isLink }?.let { average ->
                add { Rating(average, game.ratingCount, onRatings) }
            }
            add { Players(game) }
            add {
                Fact(tr("games.genre.label"), Modifier.pressable(onClick = { navigator.open(Route.Genre(game.category.wire)) })) {
                    Value(tr(game.category.titleKey))
                }
            }
            game.plays?.takeIf { it > 0 }?.let { plays -> add { Plays(plays) } }
            access(state, game)?.let { (key, icon) ->
                add {
                    // Read aloud, the short word does not say what guests can do.
                    val spoken = tr(if (game.allowsGuests) "games.page.guests.rooms" else key)
                    Fact(tr(key), Modifier.clearAndSetSemantics { contentDescription = spoken }) {
                        Icon(icon, null, size = 22.dp, tint = OnvoTheme.colors.text)
                    }
                }
            }
            if (game.player.orientation != Orientation.Any) add { Turned(game.player.orientation) }
        }
    CappedText(max = 1.6f) {
        ChipRow(modifier.height(IntrinsicSize.Min), margin = margin) {
            cells.forEachIndexed { index, cell ->
                if (index > 0) Hairline(Modifier.padding(vertical = 8.dp, horizontal = 6.dp), isVertical = true)
                cell()
            }
        }
    }
}

/** Who may start this game without an account. A link has a line of its own for that. */
private fun access(
    state: GamePageState,
    game: Game,
): Pair<String, OnvoIcon>? = when {
    state.isLink -> null
    game.allowsGuests -> "games.page.guests" to OnvoIcon.PersonCheck
    !state.isMember -> "games.page.account" to OnvoIcon.Lock
    else -> null
}

@Composable
private fun Rating(
    average: Double,
    count: Int,
    onClick: () -> Unit,
) {
    val number = OnvoFormat.average(average)
    val votes = trPlural("games.rating.count", count, "count" to OnvoFormat.compact(count))
    Fact(
        votes,
        Modifier.pressable(onClick = onClick).semantics { contentDescription = "$number, $votes" },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Value(number)
            Icon(OnvoIcon.Star, null, isSolid = true, size = 17.dp, tint = OnvoTheme.colors.star)
        }
    }
}

@Composable
private fun Players(game: Game) {
    if (game.isMultiplayer) {
        val spoken = GameWords.players(game)
        Fact(tr("games.info.players"), Modifier.clearAndSetSemantics { contentDescription = spoken }) { Value(GameWords.range(game)) }
    } else {
        Fact(tr("games.card.solo")) { Icon(OnvoIcon.Person, null, isSolid = true, size = 22.dp, tint = OnvoTheme.colors.text) }
    }
}

@Composable
private fun Plays(count: Int) = Fact(tr("games.page.plays")) {
    AnimatedCount(count, style = OnvoTheme.type.title2.tabular(), color = OnvoTheme.colors.text) { OnvoFormat.compact(it) }
}

@Composable
private fun PlayingNow(count: Int) = Fact(tr("games.page.playing")) {
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
        LiveDot()
        AnimatedCount(count, style = OnvoTheme.type.title2.tabular(), color = OnvoTheme.colors.accent) { OnvoFormat.compact(it) }
    }
}

@Composable
private fun Turned(orientation: Orientation) = Fact(tr(PageWords.orientationKey(orientation))) {
    val icon = if (orientation == Orientation.Landscape) OnvoIcon.RotatePhone else OnvoIcon.PhoneDevice
    Icon(icon, null, size = 22.dp, tint = OnvoTheme.colors.text)
}

@Composable
private fun Value(text: String) = Label(text, style = OnvoTheme.type.title2.tabular(), color = OnvoTheme.colors.text)

/** A strong value above its quiet name. */
@Composable
private fun Fact(
    name: String,
    modifier: Modifier = Modifier,
    value: @Composable () -> Unit,
) {
    Column(
        modifier.widthIn(min = 76.dp).semantics(mergeDescendants = true) {}.padding(horizontal = 6.dp, vertical = 6.dp),
        Arrangement.spacedBy(4.dp),
        Alignment.CenterHorizontally,
    ) {
        Row(Modifier.height(28.dp), verticalAlignment = Alignment.CenterVertically) { value() }
        Label(name, style = OnvoTheme.type.caption, color = OnvoTheme.colors.textSecondary)
    }
}

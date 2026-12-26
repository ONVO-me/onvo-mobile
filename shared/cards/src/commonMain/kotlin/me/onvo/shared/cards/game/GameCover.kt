package me.onvo.shared.cards.game

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.CappedText
import me.onvo.design.components.FactPill
import me.onvo.design.components.LiveDot
import me.onvo.design.components.PillSurface
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverAspect
import me.onvo.design.media.CoverImage
import me.onvo.design.text.Label
import me.onvo.design.text.tabular
import me.onvo.design.theme.OnvoColors
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.navigation.coverSource

/**
 * The cover of a game with who plays it right now.
 *
 * @param place names the cover on this screen, such as "featured/mosslight". The page of the game
 *   grows out of it when [GameTaps.open] gets the same name.
 */
@Composable
fun GameCover(
    game: Game,
    modifier: Modifier = Modifier,
    aspect: Float = CoverAspect.Wide,
    radius: Dp = OnvoRadius.xl,
    place: String? = null,
    showsPlayers: Boolean = true,
    isCritical: Boolean = false,
    overlay: (@Composable BoxScope.() -> Unit)? = null,
) = CoverImage(
    url = game.cover,
    title = GameWords.title(game),
    modifier = modifier.coverSource(place, RoundedCornerShape(radius)),
    aspect = aspect,
    radius = radius,
    isCritical = isCritical,
) {
    if (showsPlayers) PlayersBadge(game, Modifier.align(Alignment.BottomEnd).padding(8.dp))
    overlay?.invoke(this)
}

/** People playing right now, else how many can play. Nothing for a solo game that nobody plays. */
@Composable
fun PlayersBadge(
    game: Game,
    modifier: Modifier = Modifier,
) {
    val playing = game.playersOnline ?: 0
    // The cover does not grow with the text, and a save button stands above the badge.
    CappedText {
        when {
            playing > 0 -> LivePill(OnvoFormat.compact(playing), modifier)
            game.isMultiplayer -> FactPill(GameWords.range(game), modifier, OnvoIcon.People, PillSurface.OnArt)
        }
    }
}

/** A lemon dot that breathes and a word, readable on any art: people are here right now. */
@Composable
fun LivePill(
    text: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.background(Color.Black.copy(alpha = 0.62f), OnvoShape.pill).padding(horizontal = 10.dp, vertical = 5.dp),
        Arrangement.spacedBy(6.dp),
        Alignment.CenterVertically,
    ) {
        LiveDot(color = OnvoColors.Lemon)
        Label(
            text,
            style =
                OnvoTheme.type.caption
                    .copy(fontWeight = FontWeight.SemiBold)
                    .tabular(),
            color = Color.White,
        )
    }
}

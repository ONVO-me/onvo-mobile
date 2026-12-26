package me.onvo.shared.cards.game

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.pressable
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverAspect
import me.onvo.design.media.artScrim
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.navigation.GameFocus

/**
 * A game in a grid. The cover and the title open the game, the score its ratings, and the creator
 * their profile. A long press offers the rest.
 *
 * @param place names the part of the screen, such as "store". The same game can be on screen more
 *   than once, and the page has to grow out of the cover that was tapped.
 */
@Composable
fun GameGridCard(
    game: Game,
    place: String,
    modifier: Modifier = Modifier,
    taps: GameTaps = gameTaps(),
) {
    val cover = "$place/${game.id}"
    val open = { taps.open(game, cover) }
    Column(
        modifier.cardVoice(GameWords.spoken(game), gameMenu(game, taps), GameWords.title(game), open),
        Arrangement.spacedBy(10.dp),
    ) {
        Box {
            GameCover(game, Modifier.pressable(onClick = open), place = cover)
            if (!game.isLink) CoverSaveButton(game, Modifier.align(Alignment.TopEnd), taps)
        }
        val score = Modifier.pressable({ taps.open(game, cover, GameFocus.Ratings) }).padding(vertical = 4.dp)
        val isLarge = isLargeText()
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    GameWords.title(game),
                    Modifier.weight(1f).pressable(onClick = open),
                    style = OnvoTheme.type.headline,
                    maxLines = if (isLarge) 3 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!isLarge) GameScore(game, score)
            }
            if (isLarge) GameScore(game, score)
            GameCreatorLine(game, Modifier.pressable({ taps.openCreator(game) }).padding(vertical = 4.dp))
        }
    }
}

/**
 * A game in a list: a small cover, its name and maker, and a button that starts it. In a ranking
 * it carries its [rank] and score instead.
 */
@Composable
fun GameRow(
    game: Game,
    place: String,
    modifier: Modifier = Modifier,
    rank: Int? = null,
    taps: GameTaps = gameTaps(),
) {
    val cover = "$place/${game.id}"
    val open = { taps.open(game, cover) }
    val isLarge = isLargeText()
    val words = GameWords.spoken(game, prefix = rank?.let { tr("games.topRated.rank", "rank" to it) })
    Row(
        modifier.fillMaxWidth().cardVoice(words, gameMenu(game, taps), GameWords.title(game), open).padding(vertical = OnvoSpacing.sm),
        Arrangement.spacedBy(OnvoSpacing.md),
        Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).pressable(onClick = open),
            Arrangement.spacedBy(OnvoSpacing.md),
            Alignment.CenterVertically,
        ) {
            if (rank != null) {
                Label(
                    rank.toString(),
                    Modifier.widthIn(min = 22.dp),
                    style = OnvoTheme.type.title.copy(fontWeight = FontWeight.Bold),
                    color = if (rank <= 3) OnvoTheme.colors.text else OnvoTheme.colors.textTertiary,
                )
            }
            GameCover(
                game,
                Modifier.width(if (rank == null) 72.dp else 60.dp),
                CoverAspect.Square,
                OnvoRadius.lg,
                cover,
                showsPlayers = false,
            )
            Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                Text(
                    GameWords.title(game),
                    style = OnvoTheme.type.headline,
                    maxLines = if (isLarge) 3 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
                GameCreatorLine(game, faceSize = 18.dp)
                if (rank == null || isLarge) GameFacts(game)
            }
        }
        if (rank == null) {
            IconButton(
                OnvoIcon.Play,
                tr(taps.playKey(game)),
                { taps.play(game) },
                surface = IconButtonSurface.Fill,
                isOn = true,
                tint = OnvoTheme.colors.text,
            )
        } else if (!isLarge) {
            GameScore(game, Modifier.pressable({ taps.open(game, cover, GameFocus.Ratings) }).padding(vertical = OnvoSpacing.sm))
        }
    }
}

/** The score, and how many can play. */
@Composable
private fun GameFacts(game: Game) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        GameScore(game)
        Label(GameWords.players(game), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
    }
}

/**
 * One large game with its words on the art: the head of a shelf, a feed or an empty page.
 *
 * @param height of the art, as width divided by height.
 */
@Composable
fun GameFeatureCard(
    game: Game,
    place: String,
    modifier: Modifier = Modifier,
    aspect: Float = CoverAspect.Wide,
    taps: GameTaps = gameTaps(),
) {
    val cover = "$place/${game.id}"
    val open = { taps.open(game, cover) }
    Box(modifier.cardVoice(GameWords.spoken(game), gameMenu(game, taps), GameWords.title(game), open)) {
        GameCover(
            game,
            Modifier.fillMaxWidth().pressable(onClick = open),
            aspect,
            OnvoRadius.xxl,
            cover,
            showsPlayers = false,
            isCritical = true,
        ) {
            Row(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .artScrim()
                    .padding(OnvoSpacing.lg)
                    .padding(top = OnvoSpacing.xxl),
                Arrangement.spacedBy(OnvoSpacing.md),
                Alignment.Bottom,
            ) {
                Column(Modifier.weight(1f), Arrangement.spacedBy(OnvoSpacing.xs)) {
                    Text(
                        GameWords.title(game),
                        style = OnvoTheme.type.title2,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    GameCreatorLine(game, color = Color.White.copy(alpha = 0.78f))
                }
                OnvoButton(tr("games.play.short"), { taps.play(game) }, icon = OnvoIcon.Play, size = ButtonSize.Small)
            }
        }
        PlayersBadge(game, Modifier.align(Alignment.TopStart).padding(OnvoSpacing.md))
        if (!game.isLink) CoverSaveButton(game, Modifier.align(Alignment.TopEnd).padding(OnvoSpacing.xs), taps)
    }
}

/**
 * A game in one line: the filter of a list, what a composer attached, where a message came from.
 *
 * @param onClick null takes the usual tap, which opens the game.
 */
@Composable
fun GameChip(
    game: Game,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val taps = gameTaps()
    Row(
        modifier
            .pressable({ if (onClick != null) onClick() else taps.open(game) })
            .background(OnvoTheme.colors.fill, OnvoShape.md)
            .padding(OnvoSpacing.xs)
            .padding(end = OnvoSpacing.sm),
        Arrangement.spacedBy(OnvoSpacing.sm),
        Alignment.CenterVertically,
    ) {
        GameCover(game, Modifier.size(32.dp), CoverAspect.Square, OnvoRadius.sm, showsPlayers = false)
        Label(GameWords.title(game), Modifier.weight(1f, fill = false))
        trailing?.invoke()
    }
}

package me.onvo.shared.cards.game

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.core.format.OnvoFormat
import me.onvo.design.badges.MemberName
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.Haptic
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.motion.pop
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoColors
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game

/** The bookmark, with a small pop when it turns solid. */
@Composable
fun SaveIcon(
    isSaved: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    tint: Color = OnvoTheme.colors.text,
) = Icon(OnvoIcon.Bookmark, null, modifier.pop(isSaved), isSolid = isSaved, size = size, tint = tint)

/** Saves a game from its cover. Dark behind the icon, so that it reads on any art. */
@Composable
fun CoverSaveButton(
    game: Game,
    modifier: Modifier = Modifier,
    taps: GameTaps = gameTaps(),
) {
    val label = tr(if (game.isSaved) "games.unsave" else "games.save")
    Box(
        modifier
            .size(OnvoSize.touch)
            .pressable({ taps.setSaved(game, !game.isSaved) }, haptic = Haptic.Tap, scale = 0.88f)
            .semantics { contentDescription = label },
        Alignment.Center,
    ) {
        Box(Modifier.size(34.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape), Alignment.Center) {
            SaveIcon(game.isSaved, size = 18.dp, tint = if (game.isSaved) OnvoColors.Lemon else Color.White)
        }
    }
}

/** The average with a star, or "New" for a game without votes. */
@Composable
fun GameScore(
    game: Game,
    modifier: Modifier = Modifier,
    color: Color = OnvoTheme.colors.text,
) {
    val average = game.ratingAverage
    if (average != null && game.ratingCount > 0) {
        Row(modifier, Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            Icon(OnvoIcon.Star, null, isSolid = true, size = 15.dp, tint = OnvoTheme.colors.star)
            Label(OnvoFormat.average(average), style = OnvoTheme.type.meta, color = color)
        }
    } else {
        Label(tr("games.card.new"), modifier, style = OnvoTheme.type.meta, color = OnvoTheme.colors.accent)
    }
}

/** The face and name of the person behind a game. */
@Composable
fun GameCreatorLine(
    game: Game,
    modifier: Modifier = Modifier,
    faceSize: Dp = 20.dp,
    color: Color = OnvoTheme.colors.textSecondary,
) {
    val creator = game.creatorProfile
    Row(modifier, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Avatar(creator.avatarUrl, GameWords.creatorName(game), size = faceSize)
        MemberName(
            GameWords.creatorName(game),
            isVerified = creator.isVerified,
            membershipBadge = creator.membershipBadge,
            creatorBadge = creator.creatorBadge,
            badges = creator.badges,
            style = OnvoTheme.type.meta,
            color = color,
        )
    }
}

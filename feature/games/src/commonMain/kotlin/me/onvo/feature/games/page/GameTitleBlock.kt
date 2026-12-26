package me.onvo.feature.games.page

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.design.badges.MemberName
import me.onvo.design.components.Hint
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.pressable
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.shared.cards.game.GameWords
import me.onvo.shared.people.FollowButton

/** The name of the game and the person behind it. */
@Composable
internal fun GameTitleBlock(
    state: GamePageState,
    game: Game,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md)) {
        Text(
            GameWords.title(game),
            Modifier.fillMaxWidth().semantics { heading() },
            style = OnvoTheme.type.display.copy(textDirection = TextDirection.Content),
            color = OnvoTheme.colors.text,
            maxLines = if (isLargeText()) 5 else 3,
            overflow = TextOverflow.Ellipsis,
        )
        if (isLargeText()) {
            Creator(game, Modifier.fillMaxWidth())
            Follow(state)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md), verticalAlignment = Alignment.CenterVertically) {
                Creator(game, Modifier.weight(1f))
                Follow(state)
            }
        }
        if (state.isLink) {
            Hint(
                tr(PageWords.linkAccessKey(game, state.isMember)),
                icon = if (game.allowsGuests) OnvoIcon.Globe else OnvoIcon.Lock,
            )
        }
    }
}

@Composable
private fun Creator(
    game: Game,
    modifier: Modifier,
) {
    val navigator = LocalNavigator.current
    val creator = game.creatorProfile
    val name = GameWords.creatorName(game)
    Row(
        modifier.pressable(onClick = { navigator.open(Route.Profile(game.creator)) }),
        Arrangement.spacedBy(10.dp),
        Alignment.CenterVertically,
    ) {
        Avatar(creator.avatarUrl, name, size = 42.dp)
        Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) {
            MemberName(
                name,
                isVerified = creator.isVerified,
                membershipBadge = creator.membershipBadge,
                creatorBadge = creator.creatorBadge,
                badges = creator.badges,
                style = OnvoTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
            )
            Label(GameWords.handle(game.creator), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
        }
    }
}

/** Comes once the server said how the two are related, so it never changes under a finger. */
@Composable
private fun Follow(state: GamePageState) {
    val creator = state.creator ?: return
    if (!state.isCreator) FollowButton(creator)
}

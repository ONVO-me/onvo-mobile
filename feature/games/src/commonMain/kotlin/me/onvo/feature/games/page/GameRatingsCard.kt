package me.onvo.feature.games.page

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.persistentListOf
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.Card
import me.onvo.design.components.Hairline
import me.onvo.design.components.RatingBars
import me.onvo.design.components.RatingInput
import me.onvo.design.components.RatingStars
import me.onvo.design.components.SectionHeader
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.Label
import me.onvo.design.text.tabular
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game

/** What players think, and the own vote. Links have no votes. */
@Composable
internal fun GameRatingsCard(
    state: GamePageState,
    game: Game,
    onRate: (Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md)) {
        SectionHeader(tr("games.rating.title"))
        Card(Modifier.animateContentSize(OnvoTheme.motion.layout()), spacing = OnvoSpacing.lg) {
            val average = game.ratingAverage?.takeIf { game.ratingCount > 0 }
            if (average == null) {
                Text(tr("games.rating.first"), style = OnvoTheme.type.callout, color = OnvoTheme.colors.textSecondary)
            } else if (isLargeText()) {
                Average(average, game.ratingCount)
                Bars(game)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.xl), verticalAlignment = Alignment.CenterVertically) {
                    Average(average, game.ratingCount)
                    Bars(game, Modifier.weight(1f))
                }
            }
            // The creator can not vote, and says nothing about it either.
            if (!state.isCreator) {
                if (average != null) Hairline()
                OwnVote(state, onRate)
            }
        }
    }
}

@Composable
private fun Average(
    average: Double,
    count: Int,
) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    // The stars below say the same to a screen reader.
    Label(OnvoFormat.average(average), Modifier.clearAndSetSemantics {}, OnvoTheme.type.number.tabular(), OnvoTheme.colors.text)
    RatingStars(average, size = 15.dp)
    Label(
        trPlural("games.rating.count", count, "count" to OnvoFormat.compact(count)),
        style = OnvoTheme.type.caption,
        color = OnvoTheme.colors.textSecondary,
    )
}

@Composable
private fun Bars(
    game: Game,
    modifier: Modifier = Modifier,
) = RatingBars(game.ratingDistribution ?: persistentListOf(0, 0, 0, 0, 0), modifier)

@Composable
private fun OwnVote(
    state: GamePageState,
    onRate: (Int?) -> Unit,
) {
    if (!state.isMember) {
        // Asks for the account first. The stars are there after it.
        OnvoButton(tr("games.rating.signIn"), { onRate(null) }, icon = OnvoIcon.Star, kind = ButtonKind.Secondary, fullWidth = true)
        return
    }
    val vote = state.vote
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xs)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 34.dp), Arrangement.spacedBy(OnvoSpacing.md), Alignment.CenterVertically) {
            Label(
                tr(if (vote == null) "games.rating.rate" else "games.rating.yours"),
                Modifier.weight(1f),
                OnvoTheme.type.headline,
                OnvoTheme.colors.text,
            )
            if (vote != null) {
                OnvoButton(
                    tr("games.rating.remove"),
                    { onRate(null) },
                    // Its text ends where the card's text ends.
                    Modifier.offset(x = 14.dp),
                    kind = ButtonKind.Plain,
                    size = ButtonSize.Small,
                    enabled = state.canRate,
                )
            }
        }
        // The touch areas of the stars are wider than the stars.
        RatingInput(vote, onRate, Modifier.offset(x = (-8).dp), size = 34.dp, enabled = state.canRate)
    }
}

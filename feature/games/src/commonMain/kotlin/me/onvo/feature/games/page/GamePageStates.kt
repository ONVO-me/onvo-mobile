package me.onvo.feature.games.page

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.core.error.AppError
import me.onvo.design.components.Card
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.ErrorState
import me.onvo.design.components.SkeletonBox
import me.onvo.design.components.SkeletonCircle
import me.onvo.design.components.SkeletonLine
import me.onvo.design.components.SkeletonText
import me.onvo.design.components.skeleton
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.navigation.AppLink
import me.onvo.navigation.LocalNavigator

/** The shape of the page while its first answer is on the way. */
@Composable
internal fun GamePageSkeleton(
    artHeight: Dp,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth().skeleton(), Arrangement.spacedBy(OnvoSpacing.lg)) {
        SkeletonBox(Modifier.fillMaxWidth().height(artHeight), 0.dp)
        Column(Modifier.padding(horizontal = OnvoSpacing.page), Arrangement.spacedBy(OnvoSpacing.lg)) {
            SkeletonLine(width = 220.dp, height = 30.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                SkeletonCircle(size = 42.dp)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkeletonLine(width = 120.dp)
                    SkeletonLine(width = 80.dp, height = 10.dp)
                }
            }
            SkeletonBox(Modifier.fillMaxWidth().height(52.dp), 26.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                repeat(2) { SkeletonBox(Modifier.weight(1f).height(44.dp), 22.dp) }
            }
            SkeletonText(lines = 3)
        }
    }
}

private fun goneKey(isLink: Boolean) = if (isLink) {
    "games.link.gone" to "games.link.gone.body"
} else {
    "games.unavailable.title" to
        "games.unavailable.body"
}

/** Below the art of a game that was there a moment ago. */
@Composable
internal fun GameGoneNote(
    isLink: Boolean,
    modifier: Modifier = Modifier,
) {
    val navigator = LocalNavigator.current
    val (title, body) = goneKey(isLink)
    Card(modifier) {
        Text(tr(title), style = OnvoTheme.type.headline, color = OnvoTheme.colors.text)
        Text(tr(body), style = OnvoTheme.type.callout, color = OnvoTheme.colors.textSecondary)
        OnvoButton(tr("games.page.browse"), { navigator.open(AppLink.Store()) }, icon = OnvoIcon.Games, kind = ButtonKind.Secondary)
    }
}

/** A page that never had anything to show. */
@Composable
internal fun GamePageProblem(
    state: GamePageState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val navigator = LocalNavigator.current
    val phase = state.phase
    if (phase is GamePagePhase.Failed) {
        val isService = phase.error is AppError.Network.ServerError
        ErrorState(phase.error, modifier, onRetry, message = if (isService) tr("games.unavailable.service") else null)
        return
    }
    val (title, body) = goneKey(state.isLink)
    EmptyState(tr(title), modifier, EmptyArt.Games, message = tr(body)) {
        OnvoButton(tr("games.page.browse"), { navigator.open(AppLink.Store()) }, icon = OnvoIcon.Games)
    }
}

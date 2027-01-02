package me.onvo.feature.games.page

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.glass.glass
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverImage
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.build.BuildSessionsLookup
import me.onvo.domain.games.Game
import me.onvo.navigation.AppLink
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import me.onvo.shared.cards.game.GameWords
import org.koin.compose.koinInject

internal fun PlayAction.titleKey(game: Game): String = when {
    this == PlayAction.Back -> "player.bar.back"
    game.isInteractive -> "links.action.${game.linkAction.wire}"
    this == PlayAction.Play -> "games.play"
    else -> "games.play.signIn"
}

internal fun PlayAction.icon(game: Game): OnvoIcon = when {
    game.isInteractive -> OnvoIcon.Plus
    this == PlayAction.SignIn -> OnvoIcon.SignIn
    else -> OnvoIcon.Play
}

/** Play, and below it what else a player or the creator can do with the game. */
@Composable
internal fun GameActions(
    state: GamePageState,
    game: Game,
    onIntent: (GamePageIntent) -> Unit,
    modifier: Modifier = Modifier,
    play: Modifier = Modifier,
    buildSessions: BuildSessionsLookup = koinInject(),
) {
    val navigator = LocalNavigator.current
    val sessions by buildSessions.sessions.collectAsStateWithLifecycle()
    val buildChat = sessions.firstOrNull { it.game == game.id }

    LaunchedEffect(state.isCreator) {
        if (state.isCreator) buildSessions.load()
    }

    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        OnvoButton(
            tr(state.playAction.titleKey(game)),
            { onIntent(GamePageIntent.Play) },
            play,
            icon = state.playAction.icon(game),
            size = ButtonSize.Large,
            fullWidth = true,
        )
        if (state.canManage) {
            buildChat?.let { chat ->
                OnvoButton(
                    tr("studio.project.edit"),
                    { navigator.open(Route.BuildChat(chat.id)) },
                    Modifier.fillMaxWidth(),
                    icon = OnvoIcon.Sparkles,
                    kind = ButtonKind.Secondary,
                    fullWidth = true,
                )
            }
            val ownerPair =
                listOf(
                    Second("games.owner.manage", OnvoIcon.Settings) { navigator.open(AppLink.Project(game.id)) },
                    Second(if (game.pinned) "games.owner.unpin" else "games.owner.pin", OnvoIcon.Pin) {
                        if (game.pinned) onIntent(GamePageIntent.TogglePinned) else navigator.present(Sheet.PinGame(game.id))
                    },
                )
            ActionPair(ownerPair)
        } else {
            val playerPair =
                buildList {
                    add(
                        Second("games.share.short", OnvoIcon.Share) {
                            navigator.present(Sheet.ShareGame(game.id))
                        },
                    )
                    if (!state.isLink && !state.isCreator) {
                        add(
                            Second("games.remix", OnvoIcon.Shuffle) {
                                navigator.asMember(SignInReason.Build) { navigator.present(Sheet.Remix(game.id)) }
                            },
                        )
                    }
                }
            ActionPair(playerPair)
        }
    }
}

@Composable
private fun ActionPair(items: List<Second>) {
    if (isLargeText()) {
        items.forEach { it.Button(Modifier.fillMaxWidth()) }
    } else {
        items.chunked(2).forEach { line ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { line.forEach { it.Button(Modifier.weight(1f)) } }
        }
    }
}

private class Second(
    val titleKey: String,
    val icon: OnvoIcon,
    val onClick: () -> Unit,
) {
    @Composable
    fun Button(modifier: Modifier) = OnvoButton(tr(titleKey), onClick, modifier, icon, ButtonKind.Secondary, fullWidth = true)
}

/** Follows the reader once the large button is gone, so that playing is always one tap away. */
@Composable
internal fun PlayBarContent(
    state: GamePageState,
    game: Game,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().glass(shape = OnvoShape.card).padding(8.dp),
        Arrangement.spacedBy(OnvoSpacing.md),
        Alignment.CenterVertically,
    ) {
        if (!isLargeText()) {
            CoverImage(game.cover, game.title, Modifier.width(72.dp), radius = OnvoRadius.lg)
            Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) {
                Label(GameWords.title(game), style = OnvoTheme.type.label, color = OnvoTheme.colors.text)
                Label(GameWords.players(game), style = OnvoTheme.type.caption, color = OnvoTheme.colors.textSecondary)
            }
        }
        OnvoButton(
            tr(if (state.playAction == PlayAction.Play && !game.isInteractive) "games.play.short" else state.playAction.titleKey(game)),
            onPlay,
            if (isLargeText()) Modifier.weight(1f) else Modifier,
            icon = state.playAction.icon(game),
            fullWidth = isLargeText(),
        )
    }
}

package me.onvo.feature.games.page

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
import me.onvo.domain.games.Game
import me.onvo.navigation.AppLink
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import me.onvo.shared.cards.game.GameWords

internal val PlayAction.titleKey: String
    get() =
        when (this) {
            PlayAction.Play -> "games.play"
            PlayAction.SignIn -> "games.play.signIn"
            PlayAction.Back -> "player.bar.back"
        }

internal val PlayAction.icon: OnvoIcon
    get() = if (this == PlayAction.SignIn) OnvoIcon.SignIn else OnvoIcon.Play

/** Play, and below it what else a player or the creator can do with the game. */
@Composable
internal fun GameActions(
    state: GamePageState,
    game: Game,
    onIntent: (GamePageIntent) -> Unit,
    modifier: Modifier = Modifier,
    play: Modifier = Modifier,
) {
    val navigator = LocalNavigator.current
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        OnvoButton(
            tr(state.playAction.titleKey),
            { onIntent(GamePageIntent.Play) },
            play,
            icon = state.playAction.icon,
            size = ButtonSize.Large,
            fullWidth = true,
        )
        val pair =
            buildList {
                if (game.online && game.isMultiplayer) {
                    add(
                        Second("games.playTogether", OnvoIcon.People) {
                            navigator.asMember(SignInReason.Host) { navigator.present(Sheet.CreateRoom(game.id)) }
                        },
                    )
                }
                if (state.canRemix) {
                    add(
                        Second(
                            "games.remix",
                            OnvoIcon.Shuffle,
                        ) { navigator.asMember(SignInReason.Build) { navigator.open(AppLink.Remix(game.id)) } },
                    )
                }
                if (state.canManage) {
                    add(Second("games.owner.manage", OnvoIcon.Hammer) { navigator.open(AppLink.Project(game.id)) })
                    val pin = if (game.pinned) "games.owner.unpin" else "games.owner.pin"
                    add(Second(pin, OnvoIcon.Pin) { onIntent(GamePageIntent.TogglePinned) })
                }
            }
        if (isLargeText()) {
            pair.forEach { it.Button(Modifier.fillMaxWidth()) }
        } else {
            // Two beside each other. The creator of a multiplayer game has three.
            pair.chunked(2).forEach { line ->
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { line.forEach { it.Button(Modifier.weight(1f)) } }
            }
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
            tr(if (state.playAction == PlayAction.Play) "games.play.short" else state.playAction.titleKey),
            onPlay,
            if (isLargeText()) Modifier.weight(1f) else Modifier,
            icon = state.playAction.icon,
            fullWidth = isLargeText(),
        )
    }
}

package me.onvo.feature.player.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import me.onvo.core.text.Strings
import me.onvo.design.controls.ToastCenter
import me.onvo.domain.play.PlayStage
import me.onvo.feature.player.controls.LocalMicLevel
import me.onvo.feature.player.controls.MicLevel
import me.onvo.feature.player.dock.NowPlayingCapsule
import me.onvo.feature.player.host.PlayerWindow
import me.onvo.navigation.AppLink
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.MembershipTopic
import me.onvo.navigation.Navigator
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import me.onvo.platform.share.ShareLauncher
import me.onvo.platform.system.Clipboard
import me.onvo.platform.system.ShareSheet
import me.onvo.play.contract.PlayGame
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** The running game above everything else, for `Slot.Player`. */
@Composable
internal fun PlayerSlot() {
    val model = koinViewModel<PlayerViewModel>()
    val state by model.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val clipboard = koinInject<Clipboard>()
    val share = koinInject<ShareSheet>()
    val shareLauncher = koinInject<ShareLauncher>()
    val toasts = remember { ToastCenter() }
    LaunchedEffect(model, navigator) {
        model.effects.collect { effect ->
            when (effect) {
                is PlayerEffect.Copy -> {
                    clipboard.copy(effect.text)
                    toasts.success(Strings.text(if (effect.isLink) "player.room.linkCopied" else "inbox.message.copied"))
                }
                is PlayerEffect.ShareLink -> {
                    if (effect.title != null) {
                        shareLauncher.share("${effect.title}\n${effect.url}", title = effect.title)
                    } else {
                        share.shareUrl(effect.url)
                    }
                }
                is PlayerEffect.NotSent -> toasts.error(effect.error)
                else -> navigator.follow(effect, model)
            }
        }
    }
    val player = state.player
    PlayerWindow(
        stage = player?.stage ?: PlayStage.None,
        orientation =
            player?.game?.player?.orientation?.let { wanted ->
                PlayGame.Orientation.entries.firstOrNull { it.name == wanted.name }
            },
        keepsAwake = player?.isRunning == true,
        onExpand = { model.onIntent(PlayerIntent.Expand) },
    )
    WithMicLevel(model) { PlayerLayer(player, model::onIntent, toasts) }
}

/** The capsule of a minimized game above the bottom bar, for `Slot.NowPlaying`. */
@Composable
internal fun NowPlayingSlot() {
    val model = koinViewModel<PlayerViewModel>()
    val state by model.state.collectAsStateWithLifecycle()
    WithMicLevel(model) { NowPlayingCapsule(state.player, model::onIntent) }
}

@Composable
private fun WithMicLevel(
    model: PlayerViewModel,
    content: @Composable () -> Unit,
) {
    val state by model.state.collectAsStateWithLifecycle()
    val key = state.player?.key
    val level =
        remember(key) {
            val ui = model.ui
            if (ui == null) MicLevel(MutableStateFlow(0.0)) else MicLevel(ui.level) { ui.watchLevel() }
        }
    CompositionLocalProvider(LocalMicLevel provides level, content)
}

/** Everything here puts the game away first. Its room and voice go on. */
private fun Navigator.follow(
    effect: PlayerEffect,
    model: PlayerViewModel,
) {
    when (effect) {
        is PlayerEffect.OpenGame -> open(Route.Game(effect.id))
        is PlayerEffect.OpenProfile -> open(Route.Profile(effect.username))
        is PlayerEffect.ShareGame -> present(Sheet.ShareGame(effect.id, effect.room))
        is PlayerEffect.OpenLink -> openUrl(effect.url)
        is PlayerEffect.Copy, is PlayerEffect.ShareLink, is PlayerEffect.NotSent -> Unit
        PlayerEffect.Plans -> asMember(SignInReason.Plans) { present(Sheet.Membership(AppLink.Plan.Plus, MembershipTopic.Voice)) }
        is PlayerEffect.SignIn ->
            asMember(SignInReason.Join) {
                val room = effect.room
                if (room == null) {
                    model.reopen(effect.request)
                } else {
                    // The invitation is shown again, with its own way in.
                    model.closeForMember()
                    present(Sheet.RoomPreview(effect.request.gameId, room))
                }
            }
    }
}

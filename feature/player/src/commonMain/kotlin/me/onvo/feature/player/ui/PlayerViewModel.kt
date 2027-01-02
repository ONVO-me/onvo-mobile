package me.onvo.feature.player.ui

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import me.onvo.design.haptics.Haptic
import me.onvo.design.haptics.Haptics
import me.onvo.domain.games.PersonalLinkSpot
import me.onvo.domain.people.FollowsRepository
import me.onvo.domain.play.PlayRequest
import me.onvo.domain.play.PlayStage
import me.onvo.domain.play.openLink
import me.onvo.feature.player.PlayCenterImpl
import me.onvo.feature.player.session.PlayParts
import me.onvo.mvi.MviViewModel
import me.onvo.platform.network.NetworkStatus
import me.onvo.platform.system.Clipboard

/** The running game with its interface. Null when nothing is open. */
data class PlayerHostState(
    val player: PlayerState? = null,
)

/** Follows the one running game and gives every game an interface of its own. */
class PlayerViewModel(
    private val center: PlayCenterImpl,
    private val parts: PlayParts,
    private val clipboard: Clipboard,
    private val network: NetworkStatus,
    private val follows: FollowsRepository,
) : MviViewModel<PlayerHostState, PlayerIntent, PlayerEffect>(PlayerHostState()) {
    private val haptics = parts.haptics.asTouch()

    /** The interface of the open game, for what is too quick or too small for the state. */
    var ui: PlayerUi? = null
        private set

    private val stage =
        object : PlayerUi.Stage {
            override fun minimize() = center.minimize()

            override fun expand() = center.expand()

            override fun close() = center.close()

            override fun openLink(
                spot: PersonalLinkSpot,
                fresh: Boolean,
            ) = center.openLink(spot, fresh = fresh)
        }

    init {
        @OptIn(ExperimentalCoroutinesApi::class)
        center.session
            .onEach { session ->
                ui?.close()
                ui =
                    session?.let {
                        PlayerUi(
                            it,
                            stage,
                            haptics,
                            parts.preferences,
                            parts.system::openAppSettings,
                            clipboard::paste,
                            { network.isOnline.value },
                            viewModelScope,
                            ::send,
                        )
                    }
            }.flatMapLatest { ui?.state ?: flowOf(null) }
            .combine(center.stage) { player, stage -> player?.copy(stage = stage) }
            // Without a session the last picture stays until the screen has closed.
            .onEach { update { PlayerHostState(it?.takeIf { player -> player.stage != PlayStage.None }) } }
            .launchIn(viewModelScope)
        followBlocks()
    }

    /** Tells the room which accounts are blocked, also when somebody is blocked while it runs. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun followBlocks() {
        combine(center.session, follows.relationships.map { it.blocked }.distinctUntilChanged()) { session, blocked ->
            session?.setBlockedAccounts(blocked)
        }.launchIn(viewModelScope)
        center.session
            .flatMapLatest { it?.state ?: flowOf(null) }
            .map { state -> state?.room?.id?.takeIf { state.hasAccount } }
            .distinctUntilChanged()
            .filterNotNull()
            .onEach { follows.loadBlocked() }
            .launchIn(viewModelScope)
    }

    override fun onIntent(intent: PlayerIntent) {
        ui?.onIntent(intent)
    }

    /** After a sign-in. The game of the guest belongs to nobody any more. */
    fun reopen(request: PlayRequest) {
        center.close()
        center.open(request)
    }

    fun closeForMember() = center.close()

    override fun onCleared() {
        ui?.close()
        ui = null
    }
}

/** The touches of the design, played by the device itself, because a view model has no view. */
private fun me.onvo.platform.system.Haptics.asTouch() = Haptics { haptic ->
    when (haptic) {
        Haptic.Select -> selection()
        Haptic.Tap -> light()
        Haptic.Thud -> heavy()
        Haptic.Success -> success()
        Haptic.Warning -> warning()
        Haptic.Failure -> error()
    }
}

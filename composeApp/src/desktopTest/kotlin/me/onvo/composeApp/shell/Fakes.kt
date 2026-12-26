package me.onvo.composeApp.shell

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.live.AccountCounts
import me.onvo.domain.live.AccountTopics
import me.onvo.domain.live.LiveUpdates
import me.onvo.domain.people.Author
import me.onvo.domain.play.NowPlaying
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.play.PlayRequest
import me.onvo.domain.play.PlayStage
import me.onvo.domain.play.RoomEntryStatus
import me.onvo.domain.session.LoginEnding
import me.onvo.domain.session.ServerNotice
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.platform.network.NetworkStatus

internal val mia = SessionState.Member(Author("1", "mia", "Mia"))

internal class FakeSession(
    first: SessionState = mia,
) : SessionStore {
    override val state = MutableStateFlow(first)
    override val ended = MutableStateFlow<LoginEnding?>(null)
    override val isRegionBlocked = MutableStateFlow(false)
    override val notice = MutableStateFlow<ServerNotice?>(null)
    override val guestAvatarUrl = MutableStateFlow<String?>(null)
    var refreshes = 0
    var isStillBlocked = false

    override fun lookAround() {
        state.value = SessionState.Guest
    }

    override fun acknowledgeEnding() {
        ended.value = null
    }

    override fun dismissNotice(id: String) {
        notice.value = null
    }

    override suspend fun refresh(): EmptyResult<AppError> {
        refreshes += 1
        return AppResult.Success(Unit)
    }

    override suspend fun checkRegion(): EmptyResult<AppError> {
        isRegionBlocked.value = isStillBlocked
        return AppResult.Success(Unit)
    }
}

internal class FakeLive : LiveUpdates {
    override val isConnected = MutableStateFlow(false)
    override val counts = MutableStateFlow<AccountCounts?>(null)
    var retries = 0

    override fun changes(of: AccountTopics): Flow<AccountTopics> = emptyFlow()

    override fun start() {
        isConnected.value = true
    }

    override fun stop() {
        isConnected.value = false
    }

    override fun retryNow() {
        retries += 1
    }
}

internal class FakeNetwork : NetworkStatus {
    override val isOnline = MutableStateFlow(true)
}

internal class FakePlay : PlayCenter {
    override val stage = MutableStateFlow(PlayStage.None)
    override val nowPlaying = MutableStateFlow<NowPlaying?>(null)
    override val pendingSwitch = MutableStateFlow<PlayRequest?>(null)
    override val roomEntry = MutableStateFlow<RoomEntryStatus>(RoomEntryStatus.Idle)

    override fun open(request: PlayRequest) = expand()

    override fun confirmSwitch() = cancelSwitch()

    override fun cancelSwitch() {
        pendingSwitch.value = null
    }

    override fun minimize() {
        stage.value = PlayStage.Minimized
    }

    override fun expand() {
        stage.value = PlayStage.FullScreen
    }

    override fun close() {
        stage.value = PlayStage.None
    }

    override fun cancelRoomEntry() = Unit

    override suspend fun leaveRoom() = Unit

    override suspend fun endRoom() = true

    override fun showInvite() = Unit

    override fun setMicOn(isOn: Boolean) = Unit

    override fun prefetch(gameId: String) = Unit
}

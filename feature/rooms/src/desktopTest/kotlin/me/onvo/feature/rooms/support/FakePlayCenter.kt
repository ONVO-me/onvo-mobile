package me.onvo.feature.rooms.support

import kotlinx.coroutines.flow.MutableStateFlow
import me.onvo.domain.play.NowPlaying
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.play.PlayEntry
import me.onvo.domain.play.PlayRequest
import me.onvo.domain.play.PlayStage
import me.onvo.domain.play.RoomEntryStatus

/** Behaves like the player up to the point where the room service would answer. */
class FakePlayCenter : PlayCenter {
    override val stage = MutableStateFlow(PlayStage.None)
    override val nowPlaying = MutableStateFlow<NowPlaying?>(null)
    override val pendingSwitch = MutableStateFlow<PlayRequest?>(null)
    override val roomEntry = MutableStateFlow<RoomEntryStatus>(RoomEntryStatus.Idle)

    val requests = mutableListOf<PlayRequest>()
    val prefetched = mutableListOf<String>()
    var isInviteShown = false
    var endsRoom = true

    /** The game a player sits in before the test starts. */
    fun playing(
        game: String,
        room: String? = null,
        isHost: Boolean = false,
        stage: PlayStage = PlayStage.Minimized,
    ) {
        this.stage.value = stage
        nowPlaying.value = NowPlaying(game, game, null, roomId = room, roomName = room, isHost = isHost)
    }

    override fun open(request: PlayRequest) {
        val room = nowPlaying.value?.roomId
        if (room != null && (request.entry as? PlayEntry.Join)?.roomId != room) pendingSwitch.value = request else start(request)
    }

    private fun start(request: PlayRequest) {
        requests += request
        stage.value = PlayStage.FullScreen
        if (nowPlaying.value?.gameId != request.gameId) nowPlaying.value = null
        roomEntry.value =
            when (request.entry) {
                PlayEntry.Solo -> RoomEntryStatus.Idle
                is PlayEntry.Join -> RoomEntryStatus.Entering(creating = false)
                is PlayEntry.Create -> RoomEntryStatus.Entering(creating = true)
            }
    }

    override fun confirmSwitch() {
        val request = pendingSwitch.value ?: return
        pendingSwitch.value = null
        start(request)
    }

    override fun cancelSwitch() {
        pendingSwitch.value = null
    }

    override fun minimize() {
        if (stage.value != PlayStage.None) stage.value = PlayStage.Minimized
    }

    override fun expand() {
        if (stage.value != PlayStage.None) stage.value = PlayStage.FullScreen
    }

    override fun close() {
        stage.value = PlayStage.None
        nowPlaying.value = null
        roomEntry.value = RoomEntryStatus.Idle
    }

    override fun cancelRoomEntry() {
        roomEntry.value = RoomEntryStatus.Idle
    }

    override suspend fun leaveRoom() {
        nowPlaying.value = nowPlaying.value?.copy(roomId = null, roomName = null)
    }

    override suspend fun endRoom(): Boolean {
        if (endsRoom) leaveRoom()
        return endsRoom
    }

    override fun showInvite() {
        isInviteShown = true
        expand()
    }

    override fun setMicOn(isOn: Boolean) = Unit

    override fun prefetch(gameId: String) {
        prefetched += gameId
    }

    /** The room service gave a seat. */
    fun seat(
        room: String,
        isHost: Boolean = false,
    ) {
        val game = requests.last().gameId
        roomEntry.value = RoomEntryStatus.Idle
        nowPlaying.value = NowPlaying(game, game, null, roomId = room, roomName = room, isHost = isHost)
    }

    fun refuse(
        code: String?,
        textKey: String = "player.error.$code",
    ) {
        roomEntry.value = RoomEntryStatus.Failed(code, textKey)
    }
}

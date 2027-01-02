package me.onvo.feature.player

import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.core.result.AppResult
import me.onvo.domain.games.Game
import me.onvo.domain.play.NowPlaying
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.play.PlayEntry
import me.onvo.domain.play.PlayRequest
import me.onvo.domain.play.PlayStage
import me.onvo.domain.play.ReturnableRoom
import me.onvo.domain.play.RoomEntryStatus
import me.onvo.domain.play.RoomJoinOptions
import me.onvo.feature.player.service.OngoingRoom
import me.onvo.feature.player.service.RoomCommands
import me.onvo.feature.player.service.RoomNews
import me.onvo.feature.player.session.AppState
import me.onvo.feature.player.session.PlayParts
import me.onvo.feature.player.session.PlayPhase
import me.onvo.feature.player.session.PlaySession
import me.onvo.feature.player.session.PlaySessionState
import me.onvo.feature.player.session.PlayerPanel
import me.onvo.feature.player.session.PlayerWords
import me.onvo.feature.player.session.RoomEntryState
import me.onvo.feature.player.session.SeatRecord
import me.onvo.feature.player.session.SeatRecordStore
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.RoomCommand
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.contract.RoomWait
import me.onvo.play.voice.VoiceMachine

/**
 * The one running game, with everything that only the player's own screens may use.
 *
 * It belongs to the main thread, and [scope] has to run there: it lives as long as the app and
 * outlives every game, so that a room still hears of the departure.
 */
class PlayCenterImpl(
    private val parts: PlayParts,
    private val scope: CoroutineScope,
) : PlayCenter {
    private val currentStage = MutableStateFlow(PlayStage.None)
    override val stage: StateFlow<PlayStage> = currentStage.asStateFlow()

    private val currentSession = MutableStateFlow<PlaySession?>(null)

    /** The opened game, for the player's overlay. */
    val session: StateFlow<PlaySession?> = currentSession.asStateFlow()

    private val playing = MutableStateFlow<NowPlaying?>(null)
    override val nowPlaying: StateFlow<NowPlaying?> = playing.asStateFlow()

    private val waiting = MutableStateFlow<PlayRequest?>(null)
    override val pendingSwitch: StateFlow<PlayRequest?> = waiting.asStateFlow()

    private val lostSeat = MutableStateFlow<ReturnableRoom?>(null)
    override val returnable: StateFlow<ReturnableRoom?> = lostSeat.asStateFlow()

    private val seats = SeatRecordStore(parts.preferences)
    private var lostRecord: SeatRecord? = null

    /** Grows with everything that may have changed what is stored. */
    private val downloads = MutableStateFlow(0)

    /** Builds the player removed. They only come back to be played. */
    private val removed = mutableSetOf<String>()

    /** The people in the room only change what the rest of the app shows, not the game. */
    private var watching: Job? = null
    private val system = parts.system

    init {
        system.appState.onEach(::appChanged).launchIn(scope)
        system.networkChanges.onEach { currentSession.value?.reconnectNow() }.launchIn(scope)
        system.isOnline.onEach { currentSession.value?.voice?.setOnline(it) }.launchIn(scope)
        system.memoryPressure.onEach { currentSession.value?.releaseMemory() }.launchIn(scope)
        system.taskRemoved.onEach { swipedAway() }.launchIn(scope)
        parts.account.changes
            .onEach { accountChanged() }
            .launchIn(scope)
        scope.launch { lookForLostSeat() }
        system.commands =
            RoomCommands(
                onMic = ::setMicOn,
                onListen = { currentSession.value?.voice?.setPaused(false) },
                onLeave = ::leaveFromOutside,
            )
    }

    /** From outside the app. The game stays where it is, alone and asleep. */
    private fun leaveFromOutside() {
        val session = currentSession.value ?: return
        if (session.room == null) session.cancelEntry() else scope.launch { session.leaveRoomNow() }
    }

    /** On the way from one room to the next one of the same game. */
    private var switching: RoomEntryStatus? = null
    private val entering = MutableStateFlow<RoomEntryStatus>(RoomEntryStatus.Idle)
    override val roomEntry: StateFlow<RoomEntryStatus> = entering.asStateFlow()

    // Opening

    /** Opens a game. The game that is already running is brought back instead of restarted. */
    override fun open(request: PlayRequest) {
        lostSeat.value = null
        entering.value = RoomEntryStatus.Idle
        val session = currentSession.value
        if (session == null || !isRunning(request, session)) {
            if (session?.room != null) waiting.value = request else replaceSession(request)
            return
        }
        if (leadsElsewhere(request.entry, session.room)) {
            waiting.value = request
            return
        }
        expand()
        session.enter(request.entry)
        activityChanged(session)
    }

    override fun confirmSwitch() {
        val request = waiting.value ?: return
        waiting.value = null
        entering.value = RoomEntryStatus.Idle
        val session = currentSession.value
        if (session == null || !isRunning(request, session)) return replaceSession(request)
        expand()
        val switch = RoomEntryStatus.Entering(request.entry is PlayEntry.Create)
        switching = switch
        entering.value = switch
        scope.launch {
            session.leaveRoomNow()
            switching = null
            if (currentSession.value !== session) return@launch
            session.enter(request.entry)
            activityChanged(session)
        }
    }

    override fun cancelSwitch() {
        waiting.value = null
    }

    /** A failed game is opened from the start, unless its room still goes on. */
    private fun isRunning(
        request: PlayRequest,
        session: PlaySession,
    ): Boolean {
        if (request.fresh) return false
        if (session.phase is PlayPhase.Failed && session.room == null) return false
        return session.gameId == request.gameId &&
            session.request.previewVersion == request.previewVersion &&
            session.request.link?.id == request.link?.id
    }

    private fun leadsElsewhere(
        entry: PlayEntry,
        room: RoomSnapshot?,
    ): Boolean = room != null &&
        when (entry) {
            PlayEntry.Solo -> false
            is PlayEntry.Join -> entry.roomId != room.id
            is PlayEntry.Create -> true
        }

    private fun replaceSession(request: PlayRequest) {
        end(currentSession.value)
        switching = null
        waiting.value = null
        val session = PlaySession(request, parts, scope)
        session.onAccountChange = { if (currentSession.value === session) close() }
        session.onActivity = { if (currentSession.value === session) activityChanged(session) }
        session.onNews = { news ->
            if (system.appState.value == AppState.Background) tell(news, session)
        }
        session.onGameMoved = { move ->
            if (currentSession.value === session) {
                val next = PlayRequest(move.game, PlayEntry.Solo)
                replaceSession(next)
                currentSession.value?.take(move.link)
            }
        }
        currentSession.value = session
        setStage(PlayStage.FullScreen)
        session.setAppState(system.appState.value)
        session.voice.setOnline(system.isOnline.value)
        watching =
            scope.launch {
                launch { session.state.collect { activityChanged(session) } }
                launch {
                    session.state.first { it.phase == PlayPhase.Running }
                    downloads.update { it + 1 }
                }
                // A quiet room is still a room to come back to.
                while (true) {
                    parts.time.sleep(1.minutes)
                    rememberSeat(session, session.room)
                }
            }
        session.start()
        activityChanged(session)
    }

    // Rooms

    private suspend fun <T> onMain(work: suspend CoroutineScope.() -> T): T = withContext(scope.coroutineContext.minusKey(Job), work)

    override fun cancelRoomEntry() {
        currentSession.value?.cancelEntry()
        entering.value = RoomEntryStatus.Idle
    }

    override suspend fun leaveRoom() {
        withContext(scope.coroutineContext.minusKey(Job)) { currentSession.value?.leaveRoomNow() }
    }

    override suspend fun endRoom(): Boolean = onMain {
        try {
            currentSession.value?.takeIf { it.room?.isHost == true }?.perform(RoomCommand.End) != null
        } catch (_: PlayError) {
            false
        }
    }

    override fun showInvite() {
        val session = currentSession.value ?: return
        if (session.room == null) return
        expand()
        session.setPanel(PlayerPanel.Invite)
    }

    // Stage

    override fun minimize() {
        if (currentSession.value != null) setStage(PlayStage.Minimized)
    }

    override fun expand() {
        if (currentSession.value != null) setStage(PlayStage.FullScreen)
    }

    /** Leaves the room and ends the game. */
    override fun close() {
        waiting.value = null
        val session = currentSession.value ?: return
        end(session)
        switching = null
        currentSession.value = null
        setStage(PlayStage.None)
        playing.value = null
        entering.value = RoomEntryStatus.Idle
        system.showRoom(null)
    }

    private fun end(session: PlaySession?) {
        watching?.cancel()
        watching = null
        session?.close()
        seats.clear()
    }

    private fun setStage(stage: PlayStage) {
        currentStage.value = stage
        currentSession.value?.setPresented(stage == PlayStage.FullScreen)
    }

    override fun setMicOn(isOn: Boolean) {
        currentSession.value?.voice?.setMicOpen(isOn)
    }

    // What the others see

    private fun activityChanged(session: PlaySession) {
        val room = session.room
        val voice = session.voice.state.value
        val isMicOn = if (voice.canSpeak) voice.mic != VoiceMachine.Mic.Off else null
        val isReconnecting = room?.status == RoomSnapshot.Status.Reconnecting
        val art =
            session.state.value.game
                ?.cover
        playing.value =
            NowPlaying(
                gameId = session.gameId,
                title = session.title,
                imageUrl = art,
                roomId = room?.id,
                roomName = room?.name,
                isHost = room?.isHost == true,
                people = room?.connectedPlayers ?: 0,
                isMicOn = isMicOn,
                isReconnecting = isReconnecting,
            )
        entering.value = switching ?: entryStatus(session.state.value)
        system.showRoom(
            if (!session.needsBackgroundTime) {
                null
            } else {
                OngoingRoom(
                    gameId = session.gameId,
                    gameTitle = session.title,
                    artUrl = art,
                    roomId = room?.id,
                    roomName = room?.name,
                    people = room?.connectedPlayers ?: 0,
                    isMicOn = isMicOn,
                    hasVoice = session.voice.keepsAppRunning,
                    isPaused = voice.isPaused,
                    isReconnecting = isReconnecting,
                    isHost = room?.isHost == true,
                )
            },
        )
        rememberSeat(session, room)
    }

    private fun entryStatus(state: PlaySessionState): RoomEntryStatus {
        val error = state.entryError
        val failure = state.entryBlockedBy
        return when (val entry = state.entry) {
            is RoomEntryState.Entering -> RoomEntryStatus.Entering(entry.creating)
            is RoomEntryState.Waiting ->
                when (val wait = entry.wait) {
                    is RoomWait.Queue -> RoomEntryStatus.Queued(wait.position)
                    is RoomWait.Approval -> RoomEntryStatus.AwaitingApproval(Instant.fromEpochMilliseconds(wait.expiresAt))
                    RoomWait.Capacity -> RoomEntryStatus.AwaitingCapacity
                }
            RoomEntryState.Idle ->
                when {
                    error != null -> RoomEntryStatus.Failed(error.code, PlayerWords.error(error.code))
                    failure != null -> RoomEntryStatus.Failed(null, PlayerWords.failure(failure))
                    else -> RoomEntryStatus.Idle
                }
        }
    }

    private fun tell(
        news: RoomNews,
        session: PlaySession,
    ) = system.tell(news, session.gameId, session.title, session.room?.id)

    // Surroundings

    private fun appChanged(state: AppState) {
        if (state == AppState.Active) system.clearNews()
        val session = currentSession.value ?: return
        session.setAppState(state)
        if (state != AppState.Active) return
        session.reconnectNow()
        scope.launch { accountChanged() }
    }

    /** Explicit swipe-away from recents closes cleanly without posting a false HostAway alert. */
    private fun swipedAway() {
        currentSession.value ?: return
        close()
    }

    /** A game belongs to the login that opened it. */
    private suspend fun accountChanged() {
        val session = currentSession.value ?: return
        if (session.hasOtherAccount() && currentSession.value === session) close()
    }

    /** Downloads a game before it is opened, when that costs the player nothing. */
    override fun prefetch(gameId: String) {
        val game = parts.catalog.known(gameId) ?: return
        // A private build comes from the API with its own rights, and only when it is played.
        if (!system.allowsPrefetch || game.isLink || game.sha256 in removed) return
        scope.launch {
            parts.launcher.prefetch(game)
            downloads.update { it + 1 }
        }
    }

    override fun warmUp() {
        parts.hosts.warmUp()
    }

    override fun downloadSize(gameId: String): Flow<Long?> = downloads
        .map {
            release(gameId)?.let { parts.launcher.size(it) }
        }.distinctUntilChanged()

    override suspend fun removeDownload(gameId: String): Boolean = onMain {
        if (currentSession.value?.gameId == gameId) return@onMain false
        val game = release(gameId) ?: return@onMain false
        repeat(REMOVALS) {
            if (parts.launcher.remove(game)) {
                removed += game.sha256
                downloads.update { it + 1 }
                return@onMain true
            }
            // A game that was just closed lets go of its files a moment later.
            parts.time.sleep(400.milliseconds)
        }
        false
    }

    private suspend fun release(gameId: String): Game? =
        parts.catalog.known(gameId) ?: (parts.catalog.card(gameId, fresh = false) as? AppResult.Success)?.value

    // A seat that outlives the app

    private fun rememberSeat(
        session: PlaySession,
        room: RoomSnapshot?,
    ) {
        if (room == null || session.isPreview) return seats.clear()
        seats.save(
            SeatRecord(
                gameId = session.gameId,
                roomId = room.id,
                roomName = room.name,
                isHost = room.isHost,
                isAnonymous = room.me?.anonymous == true,
                isSpectator = room.me?.spectator == true,
                nickname = room.me?.nickname,
                account = session.accountID,
                seenAt = parts.time.now(),
            ),
        )
    }

    private suspend fun lookForLostSeat() {
        val record = seats.load() ?: return
        val isRecent = parts.time.now() - record.seenAt in 0..LONGEST_ABSENCE
        if (!isRecent || parts.account.accountID() != record.account) return seats.clear()
        val answer = parts.catalog.room(record.gameId, record.roomId)
        // Something was opened meanwhile.
        if (currentSession.value != null) return
        if (answer !is AppResult.Success) return
        lostRecord = record
        lostSeat.value = ReturnableRoom(record.gameId, record.roomId, record.roomName, record.isHost)
    }

    override fun takeSeatBack() {
        val record = lostRecord ?: return
        lostRecord = null
        open(
            PlayRequest(
                record.gameId,
                PlayEntry.Join(
                    record.roomId,
                    RoomJoinOptions(anonymous = record.isAnonymous, spectator = record.isSpectator, guestName = record.nickname),
                ),
            ),
        )
    }

    override fun forgetSeat() {
        lostRecord = null
        lostSeat.value = null
        seats.clear()
    }

    private companion object {
        /** After this nobody expects to come back to a room. */
        const val LONGEST_ABSENCE = 10 * 60_000L
        const val REMOVALS = 3
    }
}

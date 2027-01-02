package me.onvo.feature.player.session

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import me.onvo.core.result.AppResult
import me.onvo.core.text.Strings
import me.onvo.design.icons.OnvoIcon
import me.onvo.domain.games.Game
import me.onvo.domain.games.LinksRepository
import me.onvo.domain.play.PlayActivityApi
import me.onvo.domain.play.PlayEntry
import me.onvo.domain.play.PlayRequest
import me.onvo.feature.player.chat.RoomChatModel
import me.onvo.feature.player.host.GameHost
import me.onvo.feature.player.host.GameHostFactory
import me.onvo.feature.player.service.PlaySystem
import me.onvo.feature.player.service.RoomNews
import me.onvo.feature.player.voice.VoiceModel
import me.onvo.feature.player.voice.VoiceNews
import me.onvo.feature.player.voice.VoiceVolumes
import me.onvo.feature.player.voice.afterReturn
import me.onvo.platform.system.Haptics
import me.onvo.play.contract.GamePanelRequest
import me.onvo.play.contract.GameViewport
import me.onvo.play.contract.GraphicsValue
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.ReleaseNotice
import me.onvo.play.contract.RoomBenefits
import me.onvo.play.contract.RoomCommand
import me.onvo.play.contract.RoomJoinOptions
import me.onvo.play.contract.RoomListing
import me.onvo.play.contract.RoomMove
import me.onvo.play.contract.RoomOptions
import me.onvo.play.contract.RoomPerson
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.contract.SessionEvent
import me.onvo.play.voice.VoiceIssue
import me.onvo.play.voice.VoiceMachine
import me.onvo.play.voice.VoiceTransport

/** Everything a screen shows about the running game, apart from its chat and its voice. */
data class PlaySessionState(
    /** Null until the card is there. A restart for a new release replaces it. */
    val game: Game? = null,
    val warning: GameRun.LaunchWarning? = null,
    val link: PersonalLinkDesk.State? = null,
    val phase: PlayPhase = PlayPhase.Preparing(),
    /** The page with the game, for the player's overlay. Null until there is one to show. */
    val host: GameHost? = null,
    /** False for guests. They can join open rooms, but not host one or follow people. */
    val hasAccount: Boolean = false,
    val isPreview: Boolean = false,
    val room: RoomSnapshot? = null,
    val entry: RoomEntryState = RoomEntryState.Idle,
    /** The room of an invitation while the player is on the way into it, once it has answered. */
    val invited: RoomListing? = null,
    /** Why the last try to enter a room failed, for the form it came from. The next try clears it. */
    val entryError: PlayError? = null,
    /** The way into a room ended because the game did not start. The next try clears it. */
    val entryBlockedBy: PlayFailure? = null,
    /** How the last room ended without the player's wish, to offer the way back. */
    val ending: RoomEnding? = null,
    val hostReturn: HostReturn? = null,
    /** Public profiles by seat. Guests and anonymous players are absent. */
    val people: ImmutableMap<String, RoomPerson> = persistentMapOf(),
    /** My own public profile, for the identity choice before entering. */
    val me: RoomPerson? = null,
    /** The open part of the sheet. A game may ask for one after a touch. */
    val panel: PlayerPanel? = null,
    val notice: PlayNotice? = null,
    /** A newer build is live. With `reloadAt` it restarts for everyone. */
    val release: ReleaseNotice? = null,
    val hasLook: Boolean = false,
    val graphicsOptions: ImmutableList<GraphicsOption> = persistentListOf(),
    val settings: PlaySettings = PlaySettings(),
    val hasSoloSave: Boolean = false,
) {
    /** The game has rooms. A private build of the creator never has. */
    val isOnline: Boolean get() = game?.online == true && !isPreview
}

/** What a session is made of. The same for every game, so there is one of these. */
class PlayParts(
    val launcher: PlayLauncher,
    val hosts: GameHostFactory,
    val account: PlayAccount,
    val catalog: PlayCatalog,
    val system: PlaySystem,
    val haptics: Haptics,
    val preferences: PlayPreferences,
    /** One for each session, because it holds the audio of its room. */
    val transport: (CoroutineScope) -> VoiceTransport,
    val time: PlayTime = PlayTime(),
    val activity: PlayActivityApi? = null,
    val links: LinksRepository? = null,
    val defaultGraphics: Map<String, GraphicsValue> = emptyMap(),
)

/**
 * One opened game, from the first tap until it is closed. Screens collect [state] and call the
 * functions here; `GameSession` underneath holds the rules. It belongs to the main thread.
 *
 * @param parent the scope of the play center. It has to outlive the session.
 */
class PlaySession(
    val request: PlayRequest,
    private val parts: PlayParts,
    private val parent: CoroutineScope,
) {
    private val scope = CoroutineScope(parent.coroutineContext + SupervisorJob(parent.coroutineContext[Job]))
    private val store = PlaySettingsStore(parts.preferences, parts.defaultGraphics)
    val gameId: String get() = request.gameId
    val isPreview: Boolean get() = request.previewVersion != null

    // Parts

    private val notices = PlayNotices(scope, parts.time) { parts.system.isScreenReaderOn }
    private val run =
        GameRun(
            gameId = request.gameId,
            previewVersion = request.previewVersion,
            card = if (request.previewVersion == null) parts.catalog.known(request.gameId) else null,
            settings = store.load(request.gameId),
            launcher = parts.launcher,
            hosts = parts.hosts,
            account = parts.account,
            scope = scope,
            farewells = parent,
            time = parts.time,
            activityApi = parts.activity,
            fromRoom = request.entry != PlayEntry.Solo,
            linkSpot = request.link,
            links = parts.links,
        )
    private val status = RoomStatus(scope, parts.time, parts.haptics)
    private val roster = RoomPeople(scope) { room -> run.current().service.people(room) }
    private val releases = ReleaseWatcher(scope, parts.catalog::releases, parts.time)
    val chat =
        RoomChatModel(
            deliver = { text, target, reply -> run.current().session.chat(text, target, reply) },
            sendReaction = { emoji, messageId, target -> run.current().session.react(emoji, messageId, target) },
            now = parts.time.now,
            wait = parts.time.sleep,
        )
    val voice =
        VoiceModel(parts.transport(scope), scope, VoiceVolumes(parts.preferences)) {
            run.current().session.voiceAccess()
        }

    // State

    private val shown = MutableStateFlow(PlaySessionState(game = run.game, isPreview = isPreview, settings = run.settings))
    val state: StateFlow<PlaySessionState> = shown.asStateFlow()

    val room: RoomSnapshot? get() = status.room
    val phase: PlayPhase get() = run.phase

    /** The name of the game in the language of the app. Empty until the card is there. */
    val title: String get() =
        run.game
            ?.text(Strings.language.value)
            ?.title
            .orEmpty()
    val entry: RoomEntryState get() = shown.value.entry

    /** Who plays, for the seat that outlives the app. Null is a guest. */
    val accountID: String? get() = run.accountID

    /** The player looks at the app right now. */
    val isInFront: Boolean get() = run.appState == AppState.Active

    /** The seat in a room, or the wait for one, goes on outside the app. */
    val needsBackgroundTime: Boolean get() = room != null || entry.isBusy

    /** The account changed under the running game. Nobody else may go on with it. */
    var onAccountChange: () -> Unit = {}

    /** Something the rest of the app or the system shows may have changed. */
    var onActivity: () -> Unit = {}

    /** Worth a notification while the app is in the background. */
    var onNews: (RoomNews) -> Unit = {}

    /** The host switched the room to another game; the center opens the new game and hands over the link. */
    var onGameMoved: (RoomMove) -> Unit = {}

    /** A room link carried over from a game switch, waiting for the new page to start. */
    private var movedLink: me.onvo.play.contract.RoomLink? = null

    /** The way into a room that waits for the game to run. */
    private var pendingEntry: Way? = null
    private var isSetUp = false
    private var blockedAccounts: Set<String> = emptySet()

    /** Why the microphone went off while the player was outside the app. */
    private var missedVoice: VoiceIssue? = null

    /** How to get into a room, in the words of the play service. */
    private sealed interface Way {
        data class Join(
            val room: String,
            val options: RoomJoinOptions,
        ) : Way

        data class Create(
            val options: RoomOptions,
        ) : Way
    }

    init {
        way(request.entry)?.takeIf { !isPreview }?.let { way ->
            pendingEntry = way
            change { copy(entry = RoomEntryState.Entering(way is Way.Create)) }
        }
        run.onEvent = ::handle
        run.onChange = ::runChanged
        run.onOffline = {
            show(PlayNotice(Strings.text("player.load.offlineSaved"), OnvoIcon.Offline))
        }
        status.notify = notices::offer
        status.onRequest = { request ->
            room?.let { onNews(RoomNews.Request(PlayerWords.name(request), it.name)) }
        }
        status.isRoomVisible = { shown.value.panel == PlayerPanel.Room }
        roster.onNames = {
            recognizeVoices()
            applyBlocks()
        }
        voice.onNews = ::voiceChanged
        voice.onActivity = { onActivity() }
        releases.onRestart = ::restart
        @OptIn(ExperimentalCoroutinesApi::class)
        val linkChanges = run.link.flatMapLatest { it?.state ?: flowOf(null) }.drop(1)
        merge(
            run.state.drop(1),
            linkChanges,
            status.state.drop(1),
            roster.bySeat.drop(1),
            releases.notice.drop(1),
            notices.current.drop(1),
        ).onEach { publish() }.launchIn(scope)
    }

    /** Puts the states of all parts into the one that screens see. */
    private fun publish() = change {
        val runState = run.state.value
        val status = status.state.value
        copy(
            game = runState.game,
            warning = runState.warning,
            link = run.link.value?.state?.value,
            phase = runState.phase,
            host = runState.host,
            hasAccount = runState.hasAccount,
            hasLook = runState.hasLook,
            graphicsOptions = runState.graphics.toImmutableList(),
            room = status.room,
            ending = status.ending,
            hostReturn = status.hostReturn,
            people = roster.bySeat.value.toImmutableMap(),
            release = releases.notice.value,
            notice = notices.current.value,
        )
    }

    fun acceptWarning(id: String) = run.accept(id)

    fun decideLink(yes: Boolean) {
        run.link.value?.decide(yes)
    }

    fun markLinkShared() {
        run.link.value?.shared()
    }

    fun dismissLinkOutdated() {
        run.link.value?.sawOutdated()
    }

    // Game

    /** Loads and runs the game. Called once by the play center. Rooms only accept the live build. */
    fun start() {
        val way = pendingEntry
        run.launch(needsCurrent = way != null || request.fresh || request.link != null)
        if (way is Way.Join) lookUpInvitation(way.room)
    }

    /** Only its name, for the time the game still loads. The engine that joins comes later. */
    private fun lookUpInvitation(id: String) {
        scope.launch {
            val answer = parts.catalog.room(gameId, id) as? AppResult.Success ?: return@launch
            // Another try may already be on its way.
            if ((pendingEntry as? Way.Join)?.room == id) change { copy(invited = answer.value.toListing()) }
        }
    }

    /**
     * The way on from a failure, a stopped page or a new release. A room goes on when only the
     * page has to come back.
     */
    fun reload() {
        val isOldBuild = releases.notice.value != null || shown.value.entryError?.code == "conflict"
        if (run.engine == null || isOldBuild) restart() else run.reloadPage()
    }

    /** Starts over with the build that is live now. Its rooms are new ones. */
    private fun restart() {
        end()
        change { copy(entryError = null) }
        setEntry(RoomEntryState.Idle)
        isSetUp = false
        run.launch(needsCurrent = true)
    }

    private fun runChanged() {
        (run.phase as? PlayPhase.Failed)?.let { failed ->
            if (pendingEntry != null) {
                cancelEntry()
                change { copy(entryBlockedBy = failed.failure) }
            }
            setPanel(null)
        }
        releases.setStreaming(run.phase == PlayPhase.Running && room == null && run.isPresented && isInFront)
        publish()
        onActivity()
    }

    /** The size of the game and what covers it. Called on every change; the game is told while it runs. */
    fun setViewport(viewport: GameViewport) {
        if (viewport != run.viewport) run.viewport = viewport
    }

    /** The player is in front, or small above the tab bar. */
    fun setPresented(presented: Boolean) {
        if (!presented) setPanel(null)
        run.isPresented = presented
    }

    fun setAppState(state: AppState) {
        run.appState = state
        voice.setInBackground(state == AppState.Background)
        if (state != AppState.Active) return
        notices.takeMissed()?.let { if (room == null) show(it) }
        tellMissedVoice()
    }

    fun releaseMemory() = run.releaseMemory()

    fun setPanel(panel: PlayerPanel?) {
        if (panel == shown.value.panel) return
        change { copy(panel = panel) }
        if (panel != null) {
            show(null)
            refreshSoloSave()
        }
        run.isCovered = panel != null
    }

    /** Shows a short message at once. Null clears the one that is there. */
    fun show(notice: PlayNotice?) = notices.show(notice)

    /** The message was read or answered. The one behind it follows. */
    fun dismissNotice() = notices.dismiss()

    fun setSettings(settings: PlaySettings) {
        if (settings == shown.value.settings) return
        change { copy(settings = settings) }
        store.save(settings, gameId)
        run.settings = settings
    }

    /** Clears the save the game uses when it plays alone, and starts it again. */
    fun resetSoloSave() {
        val session = run.engine?.session ?: return
        if (room != null) return
        scope.launch {
            session.resetSoloSave()
            change { copy(hasSoloSave = false) }
            run.reloadPage()
        }
    }

    private fun refreshSoloSave() {
        val session = run.engine?.session ?: return
        scope.launch {
            val hasSave = session.hasSoloSave()
            change { copy(hasSoloSave = hasSave) }
        }
    }

    fun dismissRelease() = releases.dismiss()

    // Events

    private fun handle(event: SessionEvent) {
        when (event) {
            is SessionEvent.Ready -> gameStarted()
            SessionEvent.Failed -> Unit
            is SessionEvent.Entering ->
                if (!event.isEntering) {
                    setEntry(RoomEntryState.Idle)
                } else if (!entry.isBusy) {
                    setEntry(RoomEntryState.Entering(creating = false))
                }
            // A cancelled try can still have an answer on its way.
            is SessionEvent.Waiting -> if (entry.isBusy) setEntry(RoomEntryState.Waiting(event.wait))
            is SessionEvent.Entered -> entered(event.room, event.created)
            is SessionEvent.Room -> if (status.update(event.room)) followRoom()
            is SessionEvent.Left -> left(event.reason)
            is SessionEvent.Chat -> {
                val from = event.message.from
                chat.receive(event.message, isMine = from == room?.selfID, senderName = name(from))
            }
            is SessionEvent.Reaction -> chat.receiveReaction(event.reaction)
            is SessionEvent.Release -> releases.receive(event.notice)
            is SessionEvent.Positions -> voice.move(event.seats)
            is SessionEvent.Panel -> gameAsked(event.request)
            is SessionEvent.EntryFailed -> entryFailed(event.error)
        }
    }

    private fun gameStarted() {
        if (!isSetUp) {
            isSetUp = true
            voice.owner = run.accountID
            releases.run(run.engine?.game)
            runChanged()
            recordPlay()
            loadMe()
        }
        movedLink?.let { link ->
            movedLink = null
            scope.launch { run.engine?.session?.take(link) }
            return
        }
        pendingEntry?.let {
            pendingEntry = null
            enter(it)
        }
    }

    /** Only for members and games in the Store. */
    private fun recordPlay() {
        val state = run.state.value
        val game = state.game ?: return
        // The legacy endpoint records another game.start. Never call both for the same launch.
        if (parts.activity != null || !state.hasAccount || isPreview || game.isLink) return
        scope.launch { parts.catalog.recordPlay(game.id, game.version) }
    }

    private fun loadMe() {
        val service = run.engine?.service ?: return
        if (!run.state.value.hasAccount || !shown.value.isOnline) return
        scope.launch {
            val me =
                try {
                    service.me()
                } catch (_: PlayError) {
                    null
                }
            change { copy(me = me) }
        }
    }

    private fun entered(
        room: RoomSnapshot,
        created: Boolean,
    ) {
        val hasWaited = entry is RoomEntryState.Waiting
        setEntry(RoomEntryState.Idle)
        change { copy(entryError = null) }
        // A minimized game stays small. Whoever made the room from its sheet goes on there.
        setPanel(PlayerPanel.Room.takeIf { created && (run.isPresented || shown.value.panel == PlayerPanel.Room) })
        status.enter(room, created)
        if (hasWaited) onNews(RoomNews.Admitted(room.name))
        parts.haptics.success()
        followRoom()
    }

    private fun left(reason: String?) {
        if (reason == "game_changed") {
            val last = room
            val engine = run.engine
            if (last != null && engine != null) {
                voice.leaveGame(keepsCall = last.keepsVoice)
                scope.launch {
                    val move =
                        try {
                            engine.session.followRoom()
                        } catch (_: PlayError) {
                            null
                        }
                    if (move != null) {
                        onGameMoved(move)
                    } else {
                        left(reason = "closed")
                    }
                }
                return
            }
        }
        // `leaveRoomNow` may have been here before the event.
        val last = room?.name
        if (last == null && reason == null) return
        status.leave(reason)
        chat.reset()
        setPanel(null)
        followRoom()
        if (reason == null) return
        if (last != null && PlayerWords.isRoomOver(reason)) onNews(RoomNews.Ended(last))
        val message = PlayNotice(Strings.text(PlayerWords.ending(reason)), tone = PlayNotice.Tone.Bad)
        show(message)
        if (!isInFront) notices.keepForReturn(message)
        parts.haptics.warning()
    }

    /** Everything that hangs on the room, after any change of it. */
    private fun followRoom() {
        roster.follow(room)
        chat.update(room)
        voice.update(room)
        recognizeVoices()
        applyBlocks()
        run.isInRoom = room != null
        runChanged()
    }

    /** The game only opens the shared interface. The player still decides what happens there. */
    private fun gameAsked(request: GamePanelRequest) {
        if (!shown.value.isOnline || !run.isInteractive) return
        when (request) {
            GamePanelRequest.Room -> setPanel(PlayerPanel.Room)
            GamePanelRequest.Chat -> setPanel(PlayerPanel.Chat)
            is GamePanelRequest.Profile ->
                if (request.seat in roster.bySeat.value) setPanel(PlayerPanel.Profile(request.seat))
        }
    }

    private fun entryFailed(error: PlayError) {
        setEntry(RoomEntryState.Idle)
        if (error == PlayError.sessionChanged) return onAccountChange()
        if (error == PlayError.cancelled) return
        change { copy(entryError = error) }
        parts.haptics.error()
        // The form shows it where the player looks.
        if (shown.value.panel != PlayerPanel.Room) complain(PlayerWords.errorText(error))
    }

    private fun complain(text: String) = show(PlayNotice(text, OnvoIcon.Alert, PlayNotice.Tone.Bad))

    // Voice

    /** The chosen volumes belong to accounts, and only the room knows who sits where. */
    private fun recognizeVoices() = voice.recognize(roster.bySeat.value.mapValues { it.value.id })

    /** The accounts this player blocked. Nobody reads or hears them in a room either. */
    fun setBlockedAccounts(accounts: Set<String>) {
        if (accounts == blockedAccounts) return
        blockedAccounts = accounts
        applyBlocks()
    }

    private fun applyBlocks() {
        val seats =
            roster.bySeat.value
                .filterValues { it.id in blockedAccounts }
                .keys
        chat.setBlocked(seats, room)
        voice.setBlocked(seats)
    }

    /** With the room open its voice box says it. */
    private fun voiceChanged(news: VoiceNews) {
        if (room == null || shown.value.panel == PlayerPanel.Room) return
        when (news) {
            is VoiceNews.Failed -> {
                if (!isInFront) missedVoice = news.issue
                val action =
                    PlayNotice
                        .Action(Strings.text("player.voice.openSettings"), parts.system::openAppSettings)
                        .takeIf { news.issue == VoiceIssue.MicrophoneDenied }
                show(PlayNotice(Strings.text(PlayerWords.voiceIssue(news.issue)), OnvoIcon.MicOff, PlayNotice.Tone.Bad, action))
                parts.haptics.error()
            }
            VoiceNews.Paused ->
                show(
                    PlayNotice(
                        Strings.text("player.voice.offline"),
                        OnvoIcon.Headphones,
                        action = PlayNotice.Action(Strings.text("player.voice.listen"), voice::retry),
                    ),
                )
        }
    }

    /** Somebody who talked with the phone in a pocket has to know that nobody hears them any more. */
    private fun tellMissedVoice() {
        val missed = missedVoice ?: return
        missedVoice = null
        val now = voice.state.value
        if (room == null || !now.canSpeak || now.mic != VoiceMachine.Mic.Off) return
        voiceChanged(VoiceNews.Failed(missed.afterReturn(now.link)))
    }

    // Room actions

    /** "Lina", "@lina", "Guest 4F2A": the same names the browser player shows. */
    fun name(seat: String): String = roster.name(seat, room)

    fun createRoom(options: RoomOptions) = enter(Way.Create(options))

    fun joinRoom(
        id: String,
        options: RoomJoinOptions = RoomJoinOptions(),
    ) = enter(Way.Join(id, options))

    fun enter(entry: PlayEntry) {
        way(entry)?.let(::enter)
    }

    /** A game that still starts gets there as soon as it runs. */
    private fun enter(way: Way) {
        if (isPreview || run.game?.online == false || room != null) return
        change { copy(entryError = null, entryBlockedBy = null) }
        status.clearEnding()
        setEntry(RoomEntryState.Entering(way is Way.Create))
        val session = run.engine?.session
        if (run.phase != PlayPhase.Running || session == null) {
            pendingEntry = way
            return
        }
        scope.launch {
            when (way) {
                is Way.Create -> session.createRoom(way.options)
                is Way.Join -> session.joinRoom(way.room, way.options)
            }
        }
    }

    fun cancelEntry() {
        pendingEntry = null
        change { copy(entryError = null, entryBlockedBy = null) }
        setEntry(RoomEntryState.Idle)
        run.engine?.session?.cancelEntry()
    }

    fun leaveRoom() {
        scope.launch { leaveRoomNow() }
    }

    /** Returns when the service knows about it, so that the next room can follow. */
    suspend fun leaveRoomNow() {
        val engine = run.engine ?: return
        val left = room ?: return
        engine.session.leaveRoom()
        // The event takes another way here. The next room can not wait for it.
        if (room?.id == left.id) left(reason = null)
        // Only the login that owns the room is told that it may come back.
        if (!left.isHost) return
        val info =
            try {
                engine.service.info(left.id)
            } catch (_: PlayError) {
                return
            }
        if (run.engine === engine) status.holdOwnRoom(info)
    }

    /** Carries a room link over from a previous game after a room switch. */
    fun take(link: me.onvo.play.contract.RoomLink) {
        val session = run.engine?.session
        if (run.phase == PlayPhase.Running && session != null) {
            scope.launch { session.take(link) }
        } else {
            movedLink = link
        }
    }

    /** Switches the whole room to another game. Host only. */
    suspend fun switchGame(to: Game) {
        try {
            run.current().session.switchGame(to.id)
        } catch (error: PlayError) {
            complain(PlayerWords.errorText(error, inRoom = room != null))
            parts.haptics.error()
            throw error
        }
    }

    /**
     * Sends a room command. A refusal becomes a notice and is also thrown for forms that show it.
     * @throws PlayError
     */
    suspend fun perform(command: RoomCommand) {
        try {
            run.current().session.perform(command)
        } catch (error: PlayError) {
            complain(PlayerWords.errorText(error, inRoom = room != null))
            parts.haptics.error()
            throw error
        }
    }

    /** @throws PlayError */
    suspend fun publicRooms(): List<RoomListing> = run.current().service.rooms()

    /** @throws PlayError */
    suspend fun roomInfo(id: String): RoomListing = run.current().service.info(id)

    /** @throws PlayError */
    suspend fun benefits(): RoomBenefits = run.current().service.benefits()

    /** The network path changed, or the app came back. */
    fun reconnectNow() {
        val session = run.engine?.session ?: return
        if (room != null) scope.launch { session.reconnectNow() }
    }

    /** True when another account is signed in than the one that opened the game. */
    suspend fun hasOtherAccount(): Boolean = run.hasOtherAccount()

    // End

    /**
     * Leaves the room, ends the page and lets go of everything. The result is done when the
     * service knows that the seat is free.
     */
    fun close(): Job {
        val closing = end()
        notices.stop()
        voice.stop()
        // The state of the end still reaches the screens, then nothing of this session goes on.
        publish()
        scope.cancel()
        return closing
    }

    private fun end(): Job {
        pendingEntry = null
        setPanel(null)
        val ending = run.end()
        releases.stop()
        status.stop()
        chat.reset()
        followRoom()
        return ending
    }

    // Small parts

    private fun setEntry(entry: RoomEntryState) {
        val old = shown.value.entry
        change { copy(entry = entry, invited = if (entry.isBusy) invited else null) }
        if (entry.isBusy != old.isBusy) onActivity()
    }

    private inline fun change(new: PlaySessionState.() -> PlaySessionState) {
        shown.value = shown.value.new()
    }

    private companion object {
        fun way(entry: PlayEntry): Way? = when (entry) {
            PlayEntry.Solo -> null
            is PlayEntry.Join -> Way.Join(entry.roomId, entry.options.toPlay())
            is PlayEntry.Create -> Way.Create(entry.options.toPlay())
        }
    }
}

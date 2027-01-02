package me.onvo.feature.player.session

import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import me.onvo.domain.games.Game
import me.onvo.domain.games.LinksRepository
import me.onvo.domain.games.PersonalLinkSpot
import me.onvo.domain.play.PlayActivityApi
import me.onvo.feature.player.host.GameDocument
import me.onvo.feature.player.host.GameHost
import me.onvo.feature.player.host.GameHostFactory
import me.onvo.play.contract.GameViewport
import me.onvo.play.contract.GraphicsValue
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.SessionEvent

/**
 * The game itself: getting it onto the device, starting its page, bringing the page back, and
 * telling it what the player sees and hears. It knows nothing about rooms, except that a page in
 * a room has to keep running. It belongs to the main thread.
 *
 * @param scope ends with the session.
 * @param farewells outlives the session, so that a room hears of the departure.
 */
class GameRun(
    private val gameId: String,
    private val previewVersion: Int?,
    card: Game?,
    settings: PlaySettings,
    private val launcher: PlayLauncher,
    private val hosts: GameHostFactory,
    private val account: PlayAccount,
    private val scope: CoroutineScope,
    private val farewells: CoroutineScope,
    private val time: PlayTime = PlayTime(),
    private val activityApi: PlayActivityApi? = null,
    private val fromRoom: Boolean = false,
    private val linkSpot: PersonalLinkSpot? = null,
    private val links: LinksRepository? = null,
) {
    @OptIn(ExperimentalUuidApi::class)
    data class LaunchWarning(
        val id: String = Uuid.random().toString(),
        val creator: String,
        val unreviewed: Boolean,
    )

    data class State(
        /** A restart for a new release replaces it. Null until the card is there. */
        val game: Game? = null,
        val warning: LaunchWarning? = null,
        val phase: PlayPhase = PlayPhase.Preparing(),
        val host: GameHost? = null,
        val hasAccount: Boolean = false,
        val hasLook: Boolean = false,
        val graphics: List<GraphicsOption> = emptyList(),
    )

    private val current = MutableStateFlow(State(game = card))
    val state: StateFlow<State> = current.asStateFlow()
    val game: Game? get() = current.value.game
    val warning: LaunchWarning? get() = current.value.warning
    val phase: PlayPhase get() = current.value.phase
    val host: GameHost? get() = current.value.host
    val isPreview: Boolean get() = previewVersion != null

    private val currentLink = MutableStateFlow<PersonalLinkDesk?>(null)
    val link: StateFlow<PersonalLinkDesk?> = currentLink.asStateFlow()
    private var permission: CompletableDeferred<Unit>? = null

    /** Room and interface events. `Ready` arrives after the game was set up. */
    var onEvent: (SessionEvent) -> Unit = {}

    /** The phase or what the player sees of the game changed. */
    var onChange: () -> Unit = {}

    /** The game runs from this device because there is no connection. */
    var onOffline: () -> Unit = {}

    // What the page is told

    var settings: PlaySettings = settings
        set(value) {
            field = value
            sendSettings()
        }
    var viewport: GameViewport? = null
        set(value) {
            field = value
            sendViewport()
        }
    var isPresented = true
        set(value) {
            field = value
            visibilityChanged()
        }
    var appState = AppState.Active
        set(value) {
            field = value
            visibilityChanged()
        }

    /** Something of the player lies above the game. */
    var isCovered = false
        set(value) {
            field = value
            updatePresence()
        }
    var isInRoom = false
        set(value) {
            if (field == value) return
            field = value
            updatePresence()
        }

    var engine: PlayEngine? = null
        private set

    /** Null for guests. */
    var accountID: String? = null
        private set

    /** The sign-in that opened the game, once it was looked up. */
    private var sessionID: String? = null
    private var isIdentified = false

    /** The page ended while nobody saw it. It comes back with the player. */
    private var needsPage = false

    /** A hidden page that others depend on is brought back once, not in a loop. */
    private var hasRevivedHidden = false
    private var sentFocus: Boolean? = null
    private var sentSound: Boolean? = null
    private var launching: Job? = null
    private var starting: Job? = null
    private var listening: Job? = null
    private var activity: PlayActivity? = null

    /** @throws PlayError before the game has an engine */
    fun current(): PlayEngine = engine ?: throw PlayError("unavailable")

    /** Whether the game is in front of the player and nothing lies above it. */
    val isInteractive: Boolean get() = host?.presence == GameHost.Presence.Interactive

    /** True when another account is signed in than the one that opened the game. */
    suspend fun hasOtherAccount(): Boolean {
        // A game that never got as far as an engine asks again when it is tried again.
        if (phase is PlayPhase.Failed && engine == null) return false
        return isIdentified && account.sessionID() != sessionID
    }

    // Start

    /** @param needsCurrent only the build that is live now will do. */
    fun launch(needsCurrent: Boolean) = prepare {
        hosts.warmUp()
        val sessionID = account.sessionID()
        val accountID = account.accountID()
        this.sessionID = sessionID
        isIdentified = true
        change { copy(hasAccount = sessionID != null) }
        val launch =
            launcher.launch(
                gameId,
                previewVersion,
                game,
                needsCurrent,
                isSignedIn = sessionID != null,
                onResolved = { release ->
                    confirmIfNeeded(release)
                    beginActivity(release)
                },
            ) { fraction ->
                scope.launch { downloaded(fraction) }
            }
        begin(launch, accountID)
    }

    /** Only the fresh release may ask; an old dialog cannot admit a replacement launch. */
    private suspend fun confirmIfNeeded(release: Game) {
        if (!release.needsStoreWarning) return
        if (release.creator.isBlank()) throw PlayFailureException(PlayFailure.Service)
        val notice = LaunchWarning(creator = release.creator, unreviewed = release.storeStatus == "unlisted")
        val deferred = CompletableDeferred<Unit>()
        permission?.cancel()
        permission = deferred
        change { copy(game = release, warning = notice) }
        try {
            deferred.await()
        } finally {
            if (permission === deferred) {
                permission = null
                change { copy(warning = null) }
            }
        }
    }

    fun accept(warningId: String) {
        if (current.value.warning?.id != warningId) return
        change { copy(warning = null) }
        permission?.complete(Unit)
        permission = null
    }

    private fun cancelLaunch() {
        launching?.cancel()
        change { copy(warning = null) }
        permission?.cancel()
        permission = null
    }

    private fun beginActivity(game: Game) {
        val api = activityApi ?: return
        if (isPreview || game.version <= 0) return
        val source =
            when {
                game.isLink -> "link"
                fromRoom -> "room"
                else -> "unknown"
            }
        activity?.end()
        activity = PlayActivity(api, game.id, game.version, sessionID, source, time, farewells) { host?.idleMs }
    }

    /** Replaces only the page, from the stored copy. The room goes on. */
    fun reloadPage() {
        val host = host
        val game = game
        if (host == null || game == null) return launch(needsCurrent = false)
        needsPage = false
        if (activity?.needsRetry == true) beginActivity(game)
        prepare { show(launcher.document(game, isPreview), host) }
    }

    /**
     * Under memory pressure a sleeping game gives its page back. Its save is kept, and the page
     * returns with the player.
     */
    fun releaseMemory() {
        if (host?.presence != GameHost.Presence.Paused || phase != PlayPhase.Running) return
        host?.unload()
        needsPage = true
        setPhase(PlayPhase.Preparing())
    }

    private fun prepare(work: suspend () -> Unit) {
        starting?.cancel()
        setPhase(PlayPhase.Preparing())
        cancelLaunch()
        launching =
            scope.launch {
                try {
                    work()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    fail(PlayFailure.of(error))
                }
            }
    }

    private fun downloaded(fraction: Double) {
        // Reports from other threads can arrive late or out of order.
        val known = phase as? PlayPhase.Preparing ?: return
        if (host != null || fraction <= (known.progress ?: 0.0)) return
        change { copy(phase = PlayPhase.Preparing(fraction)) }
    }

    private suspend fun begin(
        launch: PlayLaunch,
        accountID: String?,
    ) {
        this.accountID = accountID
        val engine = launcher.engine(launch.game, isPreview, sessionID, accountID)
        this.engine = engine
        listening =
            scope.launch {
                engine.session.events.collect { if (this@GameRun.engine === engine) receive(it) }
            }
        val host = hosts.create(engine.session)
        host.onStop = ::pageStopped
        change { copy(game = launch.game, host = host) }
        sendViewport()
        if (launch.game.isInteractive && !isPreview && links != null) {
            val desk =
                PersonalLinkDesk(
                    game = launch.game,
                    initialSpot = linkSpot ?: PersonalLinkSpot(launch.game.id, null),
                    links = links,
                    nowMs = time.now,
                )
            currentLink.value = desk
            // Whose link it is must be known before the page starts so its first view gets the role.
            desk.prepare()
            desk.onRole = {
                scope.launch { engine.session.setPersonalLink(desk.port) }
            }
            engine.session.setPersonalLink(desk.port)
        } else {
            currentLink.value = null
        }
        if (launch.isOffline) onOffline()
        show(launch.document, host)
    }

    private fun show(
        document: GameDocument,
        host: GameHost,
    ) {
        setPhase(PlayPhase.Preparing())
        host.load(document)
        starting =
            scope.launch {
                var seconds = 0
                while (seconds < START_LIMIT) {
                    time.sleep(1.seconds)
                    // The system slows pages of an app in the background down. That is not the game's fault.
                    if (appState == AppState.Active) seconds += 1
                }
                fail(PlayFailure.StartFailed, timeout = true)
            }
    }

    private fun receive(event: SessionEvent) {
        when (event) {
            is SessionEvent.Ready -> started(event.hasLook, GraphicsOption.offered(event.graphics))
            SessionEvent.Failed -> return fail(PlayFailure.StartFailed)
            else -> Unit
        }
        onEvent(event)
    }

    private fun started(
        hasLook: Boolean,
        graphics: List<GraphicsOption>,
    ) {
        starting?.cancel()
        change { copy(hasLook = hasLook, graphics = graphics) }
        // A new page knows nothing yet.
        sentFocus = null
        sentSound = null
        activity?.ready()
        setPhase(PlayPhase.Running)
        sendSettings()
    }

    // End of a page

    /** The page goes with it. It could still be busy, or play on below the message. */
    private fun fail(
        failure: PlayFailure,
        timeout: Boolean = false,
    ) {
        activity?.fail(failure, timeout)
        host?.unload()
        setPhase(PlayPhase.Failed(failure))
        starting?.cancel()
    }

    private fun pageStopped() {
        if (isPresented && appState == AppState.Active) {
            return fail(if (phase == PlayPhase.Running) PlayFailure.Stopped else PlayFailure.StartFailed)
        }
        // Memory got tight while the player was elsewhere. That is no failure to talk about.
        starting?.cancel()
        needsPage = true
        setPhase(PlayPhase.Preparing())
        bringPageBack()
    }

    /** At once for a player who sees it. Out of sight only for a room, whose world may live in it. */
    private fun bringPageBack() {
        if (!needsPage) return
        val isSeen = isPresented && appState == AppState.Active
        if (!isSeen) {
            if (!isInRoom || hasRevivedHidden) return
            hasRevivedHidden = true
        }
        reloadPage()
    }

    /** Ends the page and the engine, and with it a room. The result is done when the service knows that the seat is free. */
    fun end(): Job {
        activity?.end()
        activity = null
        cancelLaunch()
        currentLink.value?.cancel()
        currentLink.value = null
        starting?.cancel()
        listening?.cancel()
        host?.tearDown()
        needsPage = false
        val ended = engine
        engine = null
        change { copy(host = null) }
        return farewells.launch { ended?.session?.close() }
    }

    // What the page is told

    private fun setPhase(new: PlayPhase) {
        change { copy(phase = new) }
        updatePresence()
    }

    private fun visibilityChanged() {
        if (isPresented && appState == AppState.Active) hasRevivedHidden = false
        updatePresence()
        bringPageBack()
    }

    private fun updatePresence() {
        host?.presence = presence()
        activity?.presence(isInteractive, isInRoom)
        host?.isAsleep = appState == AppState.Background && !isInRoom
        sendFocus()
        sendSound()
        onChange()
    }

    private fun presence(): GameHost.Presence = when {
        isPresented ->
            if (phase == PlayPhase.Running && !isCovered && appState == AppState.Active) {
                GameHost.Presence.Interactive
            } else {
                GameHost.Presence.Covered
            }
        // A page that still starts is not put to sleep half way.
        isInRoom || phase != PlayPhase.Running -> GameHost.Presence.Hidden
        else -> GameHost.Presence.Paused
    }

    /** Like in the browser player, a game hears of each change once. */
    private fun sendFocus() {
        val engine = engine ?: return
        val focus = isInteractive
        if (phase != PlayPhase.Running || focus == sentFocus) return
        sentFocus = focus
        engine.session.setFocus(focus)
    }

    private fun sendSound() {
        val engine = engine ?: return
        val sound = settings.sound && isPresented && appState != AppState.Background
        if (phase != PlayPhase.Running || sound == sentSound) return
        sentSound = sound
        engine.session.setSound(sound)
    }

    private fun sendViewport() {
        viewport?.let { engine?.session?.setViewport(it) }
    }

    private fun sendSettings() {
        sendSound()
        val session = engine?.session ?: return
        if (phase != PlayPhase.Running) return
        val state = current.value
        if (state.hasLook) {
            session.setLook(x = if (settings.lookX < 0) -1.0 else 1.0, y = if (settings.lookY < 0) -1.0 else 1.0)
        }
        if (state.graphics.isEmpty()) return
        val values: Map<String, GraphicsValue> = state.graphics.associate { it.wire to it.value(settings) }
        session.setGraphics(values)
    }

    private inline fun change(new: State.() -> State) {
        current.value = current.value.new()
    }

    private companion object {
        /** Seconds in front of the player that a page may take to start. */
        const val START_LIMIT = 30
    }
}

package me.onvo.feature.rooms.preview

import androidx.lifecycle.viewModelScope
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.onvo.core.error.isNotFound
import me.onvo.core.error.isOffline
import me.onvo.core.result.AppResult
import me.onvo.domain.account.AccountRepository
import me.onvo.domain.games.Game
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.play.PlayEntry
import me.onvo.domain.play.RoomJoinOptions
import me.onvo.domain.play.RoomNickname
import me.onvo.domain.rooms.Room
import me.onvo.domain.rooms.RoomAction
import me.onvo.domain.rooms.RoomCheck
import me.onvo.domain.rooms.RoomDetails
import me.onvo.domain.rooms.RoomItem
import me.onvo.domain.rooms.RoomProblem
import me.onvo.domain.rooms.RoomsRepository
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.feature.rooms.entrance.RoomEntrance
import me.onvo.feature.rooms.preview.PreviewContract.Effect
import me.onvo.feature.rooms.preview.PreviewContract.Intent
import me.onvo.feature.rooms.preview.PreviewContract.State
import me.onvo.mvi.MviViewModel
import me.onvo.platform.network.NetworkStatus

class PreviewViewModel(
    private val gameId: String,
    private val roomId: String,
    private val games: GamesRepository,
    private val rooms: RoomsRepository,
    private val account: AccountRepository,
    private val entrance: RoomEntrance,
    private val play: PlayCenter,
    private val session: SessionStore,
    network: NetworkStatus,
    private val clock: Clock = Clock.System,
) : MviViewModel<State, Intent, Effect>(
        State(
            roomId,
            games.peek(gameId),
            rooms.peek(gameId)?.find { it.id == roomId },
            isMember = session.state.value is SessionState.Member,
        ),
    ) {
    private val goal = RoomEntrance.Goal(gameId, roomId)
    private val watcher = RoomEntrance.Watcher()

    /** The room answered itself, so these facts are complete. */
    private var details: RoomDetails? = null
    private var isInside = false
    private var reading: Job? = null
    private var unblocking: Job? = null

    init {
        entrance.watch(watcher, goal)
        viewModelScope.launch {
            combine(session.state, network.isOnline, play.nowPlaying) { login, isOnline, playing ->
                Triple(login is SessionState.Member, isOnline, playing?.roomId == roomId)
            }.collect { (isMember, isOnline, inside) ->
                isInside = inside
                change { copy(isMember = isMember, isOnline = isOnline) }
            }
        }
        viewModelScope.launch {
            network.isOnline
                .drop(1)
                .distinctUntilChanged()
                .filter { it }
                .collect { refresh() }
        }
        viewModelScope.launch {
            // Another login may see more, or less.
            session.state
                .map { (it as? SessionState.Member)?.id }
                .distinctUntilChanged()
                .drop(1)
                .collect { refresh() }
        }
        viewModelScope.launch { games.observe(gameId).filterNotNull().collect { change { copy(game = it) } } }
        viewModelScope.launch {
            entrance.state.collect { state ->
                change { copy(entry = state.statusFor(goal)) }
                val outcome = state.outcomeFor(goal) ?: return@collect
                entrance.consume(outcome)
                when (outcome) {
                    is RoomEntrance.Outcome.Arrived -> goInside()
                    is RoomEntrance.Outcome.Refused -> refused(outcome)
                }
            }
        }
        refresh()
    }

    override fun onCleared() = entrance.unwatch(watcher)

    override fun onIntent(intent: Intent) {
        when (intent) {
            Intent.Poll -> if (reading?.isActive != true) refresh()
            Intent.Refresh -> refresh()
            is Intent.Code ->
                change {
                    if (hasWrongCode) copy(code = intent.text, hasWrongCode = false, refusal = null) else copy(code = intent.text)
                }
            is Intent.Anonymous -> change { copy(isAnonymous = intent.isOn) }
            is Intent.Nickname -> change { copy(nickname = intent.text, hasBadNickname = false) }
            is Intent.WatchOnly -> change { copy(watchesOnly = intent.isOn) }
            Intent.Press -> press()
            is Intent.Leave -> {
                change { copy(asksToLeave = false) }
                if (intent.isAgreed) enter()
            }
            Intent.CancelEntry -> entrance.cancel()
        }
    }

    /** Every change can change what the button does. */
    private fun change(next: State.() -> State) = update { next().let { it.copy(action = decide(it)) } }

    private fun decide(state: State): RoomAction? {
        val game = state.game
        val room = state.room
        return when {
            isInside -> RoomAction.Back
            state.isGone -> RoomAction.Gone
            state.needsAccount && !state.isMember -> RoomAction.SignIn
            room == null || game == null -> null
            else -> RoomAction.of(details ?: RoomDetails(room), game.allowsGuests, state.isMember, isInside = false, clock.now())
        }
    }

    // Reading

    private fun refresh() {
        reading?.cancel()
        reading =
            viewModelScope.launch {
                val known = state.value.game
                val game =
                    known ?: when (val answer = games.load(gameId)) {
                        is AppResult.Success -> answer.value
                        is AppResult.Failure -> {
                            val error = answer.error
                            return@launch failed(
                                when {
                                    error.isNotFound -> RoomProblem.Gone
                                    error.isOffline -> RoomProblem.Offline
                                    else -> RoomProblem.Unreachable
                                },
                            )
                        }
                    }
                if (known == null) {
                    change { copy(game = game) }
                }
                // Ready before the button is pressed. Asking twice costs nothing.
                play.prefetch(game.id)
                if (!state.value.isMember && !game.allowsGuests) return@launch readPublicList(game)
                when (val check = rooms.check(game, roomId)) {
                    is RoomCheck.Found -> {
                        remember(check.details)
                        show(check.details.room)
                    }
                    is RoomCheck.Failed -> failed(check.problem)
                }
            }
    }

    private fun remember(next: RoomDetails) {
        details = next
        change {
            // The name this seat was opened with, for its owner to keep or change.
            val reserved = next.guestName?.takeIf { next.claimsAnonymously && !reservesHiddenSeat && nickname.isEmpty() }
            copy(reservesHiddenSeat = next.claimsAnonymously, nickname = reserved ?: nickname)
        }
    }

    private fun show(next: Room) = change {
        // "The room is full" is over once a seat is free.
        val isFreeAgain = room != null && !room.hasOpenSeat && next.hasOpenSeat
        copy(room = next, refusal = refusal.takeUnless { isFreeAgain }, isGone = false, needsAccount = false, problem = null)
    }

    private suspend fun failed(problem: RoomProblem) {
        when (problem) {
            RoomProblem.Gone -> {
                details = null
                change { copy(isGone = true, problem = null) }
                loadOthers()
            }
            // The next round is soon enough.
            RoomProblem.TooOften -> Unit
            RoomProblem.NeedsAccount -> change { copy(needsAccount = true, problem = null) }
            RoomProblem.Offline, RoomProblem.Unreachable -> change { copy(problem = problem) }
        }
    }

    /** Guests get no answer from the room itself in a game for members. The public list has to do. */
    private suspend fun readPublicList(game: Game) {
        val list =
            when (val answer = rooms.refresh(game.id)) {
                is AppResult.Success -> answer.value
                is AppResult.Failure -> return failed(if (answer.error.isOffline) RoomProblem.Offline else RoomProblem.Unreachable)
            }
        val found = list.find { it.id == roomId }
        when {
            found != null -> {
                details = null
                show(found)
            }
            state.value.room == null -> failed(RoomProblem.NeedsAccount)
            // It was public a moment ago.
            else -> failed(RoomProblem.Gone)
        }
    }

    private suspend fun loadOthers() {
        val game = state.value.game ?: return
        val list = (rooms.refresh(game.id) as? AppResult.Success)?.value ?: return
        val isMember = state.value.isMember
        val open = list.filter { it.id != roomId && it.hasOpenSeat && (isMember || (game.allowsGuests && it.allowGuests)) }
        change { copy(others = RoomItem.arranged(open.map { RoomItem(game, it) }).take(OTHERS).toImmutableList()) }
    }

    // Entering

    private fun press() {
        val now = state.value
        if (!now.canPress) return
        // A name the service would refuse is found before anything else happens.
        if (now.asksForNickname && now.nickname.isNotBlank() && RoomNickname.cleaned(now.nickname) == null) {
            change { copy(hasBadNickname = true) }
            return send(Effect.Refused)
        }
        when (now.action) {
            RoomAction.Back -> goInside()
            RoomAction.SignIn -> send(Effect.SignIn)
            RoomAction.ReturnToSeat, RoomAction.StartHosting, RoomAction.Request, is RoomAction.Join ->
                if (entrance.leavesAnotherRoom(goal)) change { copy(asksToLeave = true) } else enter()
            else -> Unit
        }
    }

    private fun enter() {
        val now = state.value
        val action = now.action ?: return
        val isNewSeat = !action.isOwnSeat
        change { copy(refusal = null, hasWrongCode = false, missesCountry = false) }
        val options =
            RoomJoinOptions(
                code = now.code.trim().takeIf { now.needsCode },
                spectator = isNewSeat && now.watchesOnly,
                anonymous = isNewSeat && now.isMember && now.isAnonymous,
                guestName = if (now.asksForNickname) RoomNickname.cleaned(now.nickname) else null,
            )
        entrance.join(PlayEntry.Join(roomId, options), gameId)
    }

    private fun goInside() {
        send(Effect.Close)
        play.expand()
    }

    private fun refused(refusal: RoomEntrance.Outcome.Refused) {
        change { copy(refusal = refusal.textKey) }
        when (refusal.code) {
            "bad_code" -> {
                change { copy(hasWrongCode = true) }
                send(Effect.FocusCode)
            }
            "invalid_guest_name" -> change { copy(hasBadNickname = true, refusal = null) }
            "try_later" -> pause()
            "country_restricted" -> viewModelScope.launch { checkCountry() }
        }
        refresh()
    }

    /** The button says it, with the time. */
    private fun pause() {
        change { copy(refusal = null, blockedUntil = clock.now() + PAUSE) }
        unblocking?.cancel()
        unblocking =
            viewModelScope.launch {
                delay(PAUSE)
                change { copy(blockedUntil = null) }
            }
    }

    /** Only an empty country can be filled in. Nobody is asked to change theirs. */
    private suspend fun checkCountry() {
        if (session.state.value !is SessionState.Member) return
        val account = (account.load() as? AppResult.Success)?.value ?: return
        if (account.country.isNullOrEmpty()) change { copy(missesCountry = true) }
    }

    private companion object {
        const val OTHERS = 3
        val PAUSE = 30.seconds
    }
}

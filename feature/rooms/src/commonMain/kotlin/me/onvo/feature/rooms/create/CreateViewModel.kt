package me.onvo.feature.rooms.create

import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.core.state.LoadState
import me.onvo.domain.account.AccountDetails
import me.onvo.domain.account.AccountRepository
import me.onvo.domain.account.ProfileUpdate
import me.onvo.domain.games.Game
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.games.LibraryRepository
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.rooms.NewRoomForm
import me.onvo.domain.rooms.OpenedRoom
import me.onvo.domain.rooms.RoomsRepository
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.feature.rooms.create.CreateContract.Effect
import me.onvo.feature.rooms.create.CreateContract.Hosted
import me.onvo.feature.rooms.create.CreateContract.Intent
import me.onvo.feature.rooms.create.CreateContract.Phase
import me.onvo.feature.rooms.create.CreateContract.State
import me.onvo.feature.rooms.entrance.RoomEntrance
import me.onvo.feature.rooms.parts.GameSearch
import me.onvo.feature.rooms.parts.LinkReader
import me.onvo.feature.rooms.parts.RoomChoices
import me.onvo.mvi.MviViewModel
import me.onvo.platform.network.NetworkStatus
import me.onvo.shared.cards.invite.RoomErrands

class CreateViewModel(
    private val gameId: String?,
    private val games: GamesRepository,
    private val library: LibraryRepository,
    private val rooms: RoomsRepository,
    private val account: AccountRepository,
    private val entrance: RoomEntrance,
    private val play: PlayCenter,
    private val errands: RoomErrands,
    private val choices: RoomChoices,
    private val session: SessionStore,
    network: NetworkStatus,
) : MviViewModel<State, Intent, Effect>(State(phase = if (gameId == null) Phase.Choosing else Phase.Loading)) {
    private val watcher = RoomEntrance.Watcher()
    private val search = GameSearch(viewModelScope, games)
    private val link = LinkReader(viewModelScope, games) { game, room -> send(Effect.OpenRoom(game, room)) }
    private var hasChooser = false
    private var loadingPlan: Job? = null

    private val goal: RoomEntrance.Goal? get() = state.value.game?.let { RoomEntrance.Goal(it.id, room = null) }

    init {
        // An errand for another game was left behind by a sheet that has just closed.
        val errand = errands.current.value?.takeIf { it.game == gameId }
        update { copy(hasErrand = errand != null, needsPublicRoom = errand?.needsPublicRoom == true) }
        viewModelScope.launch {
            combine(session.state, network.isOnline) { login, isOnline -> (login is SessionState.Member) to isOnline }
                .collect { (isMember, isOnline) -> update { copy(isMember = isMember, isOnline = isOnline) } }
        }
        viewModelScope.launch {
            combine(search.text, search.found, link.state, ::Triple).collect { (text, found, link) ->
                update { copy(chooser = chooser.copy(text = text, found = found, link = link)) }
            }
        }
        viewModelScope.launch { entrance.state.collect(::follow) }
        viewModelScope.launch {
            account.account.map { (it as? LoadState.Loaded)?.content }.distinctUntilChanged().collect { details ->
                update { copy(country = details?.country, showsOnProfile = showsOnProfile?.let { details?.showRoom ?: it }) }
            }
        }
        if (gameId == null) openChooser() else loadGame(gameId)
    }

    override fun onCleared() = entrance.unwatch(watcher)

    override fun onIntent(intent: Intent) {
        when (intent) {
            Intent.Retry -> gameId?.let(::loadGame)
            is Intent.Search -> search.search(intent.text)
            Intent.RetrySearch -> search.retry()
            Intent.MoreGames -> search.loadMore()
            is Intent.TypeLink -> link.type(intent.text)
            Intent.RetryLink -> link.retry()
            is Intent.Choose -> choose(intent.game)
            Intent.ChangeGame -> openChooser()
            is Intent.Edit -> edit(intent.form)
            is Intent.ShowMore -> update { copy(showsMore = intent.isOpen) }
            is Intent.ChooseCountries -> update { copy(isChoosingCountries = intent.isOpen) }
            is Intent.ToggleCountry -> state.value.form?.let { edit(it.toggleCountry(intent.code)) }
            is Intent.ShowOnProfile -> showOnProfile(intent.isOn)
            Intent.CopyCode ->
                state.value.form
                    ?.takeIf { it.hasCode }
                    ?.let { send(Effect.CopyCode(it.code.trim())) }
            Intent.RefreshPlan -> loadPlan()
            Intent.Create -> press()
            is Intent.Leave -> {
                update { copy(asksToLeave = false) }
                if (intent.isAgreed) create()
            }
            Intent.CancelEntry -> entrance.cancel()
            is Intent.ReturnTo -> {
                // An invitation or a chat waits for a new room, not for this one.
                errands.drop()
                send(Effect.OpenRoom(intent.room.game, intent.room.id))
            }
            is Intent.AskToEnd -> changeHosted { copy(asksToEnd = intent.room) }
            is Intent.End -> end(intent.room)
        }
    }

    // Game

    private fun loadGame(id: String) {
        games.peek(id)?.takeIf { it.isMultiplayer }?.let { return choose(it) }
        update { copy(phase = Phase.Loading) }
        viewModelScope.launch {
            when (val answer = games.load(id)) {
                is AppResult.Success -> choose(answer.value)
                is AppResult.Failure -> update { copy(phase = Phase.Failed(answer.error)) }
            }
        }
    }

    private fun openChooser() {
        update { copy(phase = Phase.Choosing) }
        entrance.watch(watcher, null)
        if (hasChooser) return
        hasChooser = true
        search.load()
        if (session.state.value !is SessionState.Member) return
        viewModelScope.launch {
            val recent = async { shelf(library.played()) }
            val saved = async { shelf(library.saved()) }
            val played = recent.await()
            val ids = played.mapTo(HashSet()) { it.id }
            val kept = saved.await().filterNot { it.id in ids }.toImmutableList()
            update { copy(chooser = chooser.copy(recent = played, saved = kept)) }
        }
    }

    /** A shelf that does not load is simply not there. The search below finds everything. */
    private suspend fun shelf(source: PageSource<Game>): ImmutableList<Game> {
        val page = (source.load(null) as? AppResult.Success)?.value ?: return persistentListOf()
        return page.items
            .filter { it.isMultiplayer }
            .take(SHELF)
            .toImmutableList()
    }

    /** Nobody can share a room in a game for one. */
    private fun choose(game: Game) {
        if (!game.isMultiplayer) {
            openChooser()
            return update { copy(chooser = chooser.copy(isSolo = true)) }
        }
        val needsPublicRoom = state.value.needsPublicRoom
        update {
            copy(
                phase = Phase.Ready(game),
                chooser = chooser.copy(isSolo = false),
                form = form?.movedTo(game) ?: NewRoomForm.of(game, needsPublicRoom),
                refusal = null,
                hosted = null,
            )
        }
        entrance.watch(watcher, goal)
        // Ready before the button is pressed.
        play.prefetch(game.id)
        loadPlan()
        offerPresence()
    }

    private fun loadPlan() {
        val game = state.value.game ?: return
        if (session.state.value !is SessionState.Member) return
        loadingPlan?.cancel()
        loadingPlan =
            viewModelScope.launch {
                launch { account.load() }
                val answer = rooms.benefits(game.id)
                if (answer is AppResult.Success) update { copy(benefits = answer.value) }
            }
    }

    // Form

    private fun edit(form: NewRoomForm) {
        update { copy(form = form, hasBadNickname = hasBadNickname && form.nickname == this.form?.nickname) }
        offerPresence()
    }

    /** With the first public room and never again. Later the profile settings have the switch. */
    private fun offerPresence() {
        if (state.value.form?.visibility != NewRoomForm.Visibility.Listed || state.value.game?.isLink == true) return
        if (choices.wasPresenceOffered) return
        viewModelScope.launch {
            // Without the account nobody knows whether it is on already. The next room asks again.
            val details: AccountDetails = (account.load() as? AppResult.Success)?.value ?: return@launch
            if (choices.wasPresenceOffered) return@launch
            choices.wasPresenceOffered = true
            if (!details.showRoom) update { copy(showsOnProfile = false) }
        }
    }

    private fun showOnProfile(isOn: Boolean) {
        val before = state.value.showsOnProfile
        update { copy(showsOnProfile = isOn) }
        viewModelScope.launch {
            val answer = account.updateProfile(ProfileUpdate(showRoom = isOn))
            if (answer is AppResult.Failure) {
                update { copy(showsOnProfile = before) }
                send(Effect.Failed(answer.error))
            }
        }
    }

    // Opening

    private fun press() {
        if (!state.value.canCreate) return
        val goal = goal ?: return
        if (entrance.leavesAnotherRoom(goal)) update { copy(asksToLeave = true) } else create()
    }

    private fun create() {
        val now = state.value
        val game = now.game ?: return
        val form = now.form ?: return
        update { copy(refusal = null, hosted = null) }
        entrance.create(form.options(now.benefits?.voiceIncluded), game.id)
    }

    /** The field is behind "More options", so it has to come into sight. */
    private fun refuseNickname() = update { copy(hasBadNickname = true, showsMore = true, refusal = null) }

    private fun refused(outcome: RoomEntrance.Outcome.Refused) {
        when (outcome.code) {
            ROOM_LIMIT -> {
                update { copy(refusal = null) }
                loadHosted()
            }
            "invalid_guest_name" -> refuseNickname()
            else -> update { copy(refusal = outcome.textKey) }
        }
    }

    private fun follow(entry: RoomEntrance.State) {
        val goal = goal
        update { copy(entry = entry.statusFor(goal)) }
        val outcome = entry.outcomeFor(goal) ?: return
        entrance.consume(outcome)
        when (outcome) {
            is RoomEntrance.Outcome.Arrived -> arrived(outcome.room)
            is RoomEntrance.Outcome.Refused -> refused(outcome)
        }
    }

    private fun arrived(room: String) {
        val form = state.value.form
        if (form?.visibility == NewRoomForm.Visibility.Code) rooms.keepCode(room, form.code.trim())
        // An errand gives the room to somebody already. Everybody else wants to invite now.
        val hasErrand = errands.current.value != null
        send(Effect.Close)
        if (hasErrand) play.expand() else play.showInvite()
    }

    // The limit of the plan

    private fun changeHosted(change: Hosted.() -> Hosted) = update { copy(hosted = hosted?.change()) }

    private fun loadHosted() {
        update { copy(hosted = Hosted()) }
        viewModelScope.launch {
            val open = rooms.checkOpened()
            changeHosted { copy(rooms = open, isLoading = false) }
        }
    }

    private fun end(room: OpenedRoom) {
        val hosted = state.value.hosted ?: return
        if (room.id in hosted.ending) return
        changeHosted { copy(ending = (ending + room.id).toImmutableSet(), hasFailed = false, asksToEnd = null) }
        viewModelScope.launch {
            val isOver = entrance.end(room, rooms)
            changeHosted {
                copy(
                    rooms = if (isOver) rooms.filterNot { it.id == room.id }.toImmutableList() else rooms,
                    ending = (ending - room.id).toImmutableSet(),
                    hasFailed = !isOver,
                )
            }
            // There is a free place now, so the new room opens by itself.
            if (isOver) press()
        }
    }

    private companion object {
        const val ROOM_LIMIT = "room_limit"
        const val SHELF = 10
    }
}

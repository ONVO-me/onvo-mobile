package me.onvo.composeApp.shell

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.savedstate.SavedState
import androidx.savedstate.read
import androidx.savedstate.savedState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import me.onvo.domain.live.LiveUpdates
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.play.PlayStage
import me.onvo.domain.play.openLink
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.isMember
import me.onvo.domain.session.member
import me.onvo.navigation.AppLink
import me.onvo.navigation.ComposeDraft
import me.onvo.navigation.PushTarget
import me.onvo.platform.network.NetworkStatus

/** What fills the window. */
enum class Stage { Launching, Welcome, Open, RegionBlocked }

/**
 * The app as a whole: who is here, what came from outside, and what happens when the app comes
 * to the front. It lives as long as the window, across rotations.
 */
class ShellViewModel(
    saved: SavedStateHandle,
    private val session: SessionStore,
    private val live: LiveUpdates,
    private val play: PlayCenter,
    private val network: NetworkStatus,
    links: (String) -> AppLink?,
    /** Tapped notifications, as the data of their push. */
    pushes: Flow<Map<String, String>> = emptyFlow(),
) : ViewModel() {
    val router =
        OnvoRouter(
            saved = saved.get<SavedState>(SAVED)?.read { getStringOrNull(PLACE) }?.let(ShellPlace::decoded),
            links = links,
        )

    private val current = MutableStateFlow(Stage.Launching)
    val stage: StateFlow<Stage> = current.asStateFlow()

    // Dismissal belongs to this sign-in. Session refreshes and rotations keep it.
    private var dismissedProfile: String? = null
    private val prompt = MutableStateFlow<String?>(null)
    val profilePrompt: StateFlow<String?> = prompt.asStateFlow()

    fun dismissProfilePrompt(account: String) {
        if (prompt.value != account) return
        dismissedProfile = account
        prompt.value = null
    }

    /** A tapped push that waits until it is known who is signed in. */
    private var waitingPush: PushTarget? = null
    private var isInFront = false

    init {
        saved.setSavedStateProvider(SAVED) { savedState { putString(PLACE, router.place.value.encoded()) } }
        // Also for a game that is minimized already, because its room sheet can be open.
        router.makeRoom = { if (play.stage.value != PlayStage.None) play.minimize() }
        router.isOwnProfile = { handle ->
            val me = session.state.value.member
            me != null && (
                handle.equals(me.id, ignoreCase = true) ||
                    me.author.username?.equals(handle, ignoreCase = true) == true
            )
        }
        router.personalLink = { spot -> play.openLink(spot) }
        router.expandRoomIfActive = { roomId ->
            if (play.nowPlaying.value?.roomId == roomId) {
                play.expand()
                true
            } else {
                false
            }
        }
        viewModelScope.launch {
            combine(session.state, session.isRegionBlocked, ::Pair).collect { (state, isBlocked) -> show(state, isBlocked) }
        }
        viewModelScope.launch { pushes.collect { receive(PushTarget.of(it)) } }
        viewModelScope.launch {
            network.isOnline
                .drop(1)
                .filter { it }
                .collect { networkReturned() }
        }
    }

    private fun show(
        state: SessionState,
        isBlocked: Boolean,
    ) {
        // First of all, so that no screen ever sees the pages of somebody else.
        if (state != SessionState.Launching) router.setAccount(state.member?.id)
        val member = state.member
        if (member?.id != dismissedProfile) dismissedProfile = null
        prompt.value = member?.takeIf { it.permissions.profileSetupRequired && it.id != dismissedProfile }?.id
        if (state is SessionState.Member) {
            waitingPush?.let(::follow)
            if (isInFront) live.start()
        }
        if (state != SessionState.Launching) waitingPush = null
        // A tapped link has to lead somewhere, also on a phone without an account.
        if (state == SessionState.SignedOut && router.hasWaiting) return session.lookAroundOnce()
        current.value =
            when {
                isBlocked -> Stage.RegionBlocked
                state == SessionState.Launching -> Stage.Launching
                state == SessionState.SignedOut -> Stage.Welcome
                else -> Stage.Open
            }
    }

    // What comes from outside

    fun receive(link: AppLink) {
        router.receive(link)
        enter()
    }

    /** Text and pictures that another app shares become a post. */
    fun receive(draft: ComposeDraft) {
        router.receive(draft)
        enter()
    }

    /** The shortcut of the launcher. The sheet starts with choosing a game. */
    fun receiveNewRoom() {
        router.receiveNewRoom()
        enter()
    }

    /** A game file from the file manager or a share sheet. */
    fun receiveFile(address: String) {
        router.importFile.put(address)
        receive(AppLink.Build)
    }

    private fun enter() {
        if (session.state.value == SessionState.SignedOut) session.lookAroundOnce()
    }

    /** A push was sent to one account. Another account on this device must not open it. */
    fun receive(push: PushTarget) {
        when (session.state.value) {
            SessionState.Launching -> waitingPush = push
            is SessionState.Member -> follow(push)
            else -> Unit
        }
    }

    private fun follow(push: PushTarget) {
        val me =
            session.state.value.member
                ?.id ?: return
        if (push.recipient != null && push.recipient != me) return
        router.pushedMessage.put(push.place)
        router.receive(push.link)
    }

    // Coming and going

    fun cameToFront() {
        isInFront = true
        viewModelScope.launch {
            if (session.isRegionBlocked.value) session.checkRegion()
            if (!session.isMember) {
                session.checkGuestNotice()
                return@launch
            }
            live.start()
            session.refresh()
        }
    }

    /** Pushes tell about news now, and a running room keeps its own connection. */
    fun left() {
        isInFront = false
        live.stop()
    }

    private suspend fun networkReturned() {
        if (!isInFront || !session.isMember || session.isRegionBlocked.value) return
        live.retryNow()
        session.refresh()
    }

    private companion object {
        const val SAVED = "shell"
        const val PLACE = "place"
    }
}

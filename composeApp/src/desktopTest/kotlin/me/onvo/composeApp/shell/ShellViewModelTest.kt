package me.onvo.composeApp.shell

import androidx.lifecycle.SavedStateHandle
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import me.onvo.domain.play.NowPlaying
import me.onvo.domain.play.PlayStage
import me.onvo.domain.session.SessionState
import me.onvo.navigation.AppLink
import me.onvo.navigation.AppTab
import me.onvo.navigation.ComposeDraft
import me.onvo.navigation.PushTarget
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet

@OptIn(ExperimentalCoroutinesApi::class)
class ShellViewModelTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val live = FakeLive()
    private val play = FakePlay()
    private val network = FakeNetwork()

    private fun starting(session: FakeSession) = ShellViewModel(SavedStateHandle(), session, live, play, network, links = { null })

    private fun shell(session: FakeSession) = starting(session).apply { router.ready() }

    private fun ShellViewModel.routes() = router.place.value.stack
        .map { it.route }

    private fun ShellViewModel.sheets() = router.place.value.sheets
        .map { it.sheet }

    @Test
    fun theSessionDecidesWhatFillsTheWindow() {
        val session = FakeSession(SessionState.Launching)
        val shell = shell(session)
        assertEquals(Stage.Launching, shell.stage.value)
        session.state.value = SessionState.SignedOut
        assertEquals(Stage.Welcome, shell.stage.value)
        session.lookAround()
        assertEquals(Stage.Open, shell.stage.value)
        session.isRegionBlocked.value = true
        assertEquals(Stage.RegionBlocked, shell.stage.value)
        shell.cameToFront()
        assertEquals(Stage.Open, shell.stage.value)
    }

    @Test
    fun aProfilePromptLeavesLinksOpenAndStaysDismissedUntilSignOut() {
        val incomplete = mia.copy(permissions = mia.permissions.copy(profileSetupRequired = true))
        val session = FakeSession(incomplete)
        val shell = shell(session)
        assertEquals(Stage.Open, shell.stage.value)
        assertEquals(mia.id, shell.profilePrompt.value)
        shell.receive(AppLink.Game("mosslight"))
        shell.dismissProfilePrompt(mia.id)
        session.state.value = incomplete.copy(permissions = incomplete.permissions.copy(isPlus = true))
        assertNull(shell.profilePrompt.value)
        assertEquals(listOf<Route>(Route.Game("mosslight")), shell.routes())
        assertTrue((session.state.value as SessionState.Member).permissions.profileSetupRequired)
        session.state.value = SessionState.SignedOut
        assertNull(shell.profilePrompt.value)
        session.state.value = incomplete
        assertEquals(mia.id, shell.profilePrompt.value)
        session.state.value = mia
        assertNull(shell.profilePrompt.value)
    }

    @Test
    fun aLinkLeadsSomewhereWithoutAnAccount() {
        val session = FakeSession(SessionState.Launching)
        val shell = starting(session)
        shell.receive(AppLink.Game("mosslight"))
        session.state.value = SessionState.SignedOut
        assertEquals(SessionState.Guest, session.state.value)
        assertEquals(Stage.Open, shell.stage.value)
        shell.router.ready()
        assertEquals(listOf<Route>(Route.Game("mosslight")), shell.routes())
    }

    @Test
    fun whatAGuestSharesWaitsForTheSignIn() {
        val session = FakeSession(SessionState.SignedOut)
        val shell = shell(session)
        shell.receive(ComposeDraft(text = "Look"))
        assertTrue(shell.sheets().single() is Sheet.SignIn)
        session.state.value = mia
        assertEquals("Look", (shell.sheets().single() as Sheet.Compose).draft.text)
    }

    @Test
    fun aPushOnlyOpensForItsAccount() {
        val session = FakeSession(SessionState.Launching)
        val shell = shell(session)
        shell.receive(PushTarget("2", AppLink.Thread("9")))
        session.state.value = mia
        assertEquals(emptyList(), shell.routes())
        shell.receive(PushTarget("1", AppLink.Direct("sam"), PushTarget.Place.Direct("7", "33")))
        assertEquals(
            "33",
            shell.router.pushedMessage
                .take()
                ?.message,
        )
        assertEquals(1, shell.routes().size)
    }

    @Test
    fun aPushThatWaitedDoesNotReachALaterLogin() {
        val session = FakeSession(SessionState.Launching)
        val shell = shell(session)
        shell.receive(PushTarget(null, AppLink.Thread("9")))
        session.state.value = SessionState.SignedOut
        session.state.value = mia
        assertEquals(emptyList(), shell.routes())
    }

    @Test
    fun aGameFileGoesToBuild() {
        val shell = shell(FakeSession())
        shell.receiveFile("content://files/1")
        assertEquals(AppTab.Games, shell.router.tab.value)
        assertEquals(listOf<Route>(Route.Create), shell.routes())
        assertEquals("content://files/1", shell.router.importFile.take())
        assertNull(shell.router.importFile.take())
    }

    @Test
    fun aLinkMakesRoomOnTopOfTheGame() {
        val shell = shell(FakeSession())
        play.expand()
        shell.receive(AppLink.Notifications)
        assertEquals(PlayStage.Minimized, play.stage.value)
    }

    @Test
    fun theConnectionRunsWhileTheAppIsInFront() {
        val session = FakeSession()
        val shell = shell(session)
        assertFalse(live.isConnected.value)
        shell.cameToFront()
        assertTrue(live.isConnected.value)
        assertEquals(1, session.refreshes)
        network.isOnline.value = false
        network.isOnline.value = true
        assertEquals(1, live.retries)
        assertEquals(2, session.refreshes)
        shell.left()
        assertFalse(live.isConnected.value)
    }

    @Test
    fun selfProfileGuardAndInteractiveAndRoomExpand() {
        val shell = shell(FakeSession())
        shell.router.select(AppTab.You)
        // Own profile on You root is not pushed on top of itself.
        shell.router.open(Route.Profile("MIA"))
        assertEquals(emptyList(), shell.routes())
        // Another profile pushes, and pushing it again (any case) is ignored.
        shell.router.open(Route.Profile("sam"))
        shell.router.open(Route.Profile("SAM"))
        assertEquals(listOf<Route>(Route.Profile("sam")), shell.routes())
        // Interactive store link opens Route.InteractiveGames.
        shell.router.open(AppLink.Store(category = "interactive"))
        assertEquals(AppTab.Games, shell.router.tab.value)
        assertEquals(listOf<Route>(Route.InteractiveGames), shell.routes())
        // Opening a room we are already seated in expands the player instead of presenting RoomPreview.
        play.nowPlaying.value = NowPlaying("chess", "Chess", null, roomId = "room-1")
        play.minimize()
        shell.router.open(AppLink.Room("chess", "room-1"))
        assertEquals(PlayStage.FullScreen, play.stage.value)
        assertEquals(emptyList(), shell.sheets())
    }
}

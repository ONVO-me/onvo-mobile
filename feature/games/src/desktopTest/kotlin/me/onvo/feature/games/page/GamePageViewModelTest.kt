package me.onvo.feature.games.page

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.result.AppResult
import me.onvo.core.state.LoadState
import me.onvo.domain.games.GameViewer
import me.onvo.domain.games.MoreGames
import me.onvo.domain.people.Author
import me.onvo.domain.play.NowPlaying
import me.onvo.domain.play.PlayStage
import me.onvo.domain.rooms.Room
import me.onvo.domain.rooms.RoomAction
import me.onvo.domain.session.SessionState
import me.onvo.navigation.GameFocus
import me.onvo.navigation.SignInReason

@OptIn(ExperimentalCoroutinesApi::class)
class GamePageViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val effects = mutableListOf<GamePageEffect>()

    @BeforeTest
    fun start() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun stop() = Dispatchers.resetMain()

    private fun TestScope.open(
        world: PageWorld,
        id: String = "mosslight",
        watches: Boolean = true,
    ): GamePageViewModel {
        val page = GamePageViewModel(id, world.sources)
        backgroundScope.launch { page.effects.collect { effects += it } }
        if (watches) page.onIntent(GamePageIntent.Watch(true))
        runCurrent()
        return page
    }

    private fun world(member: Author? = Author(id = "1", username = "me")) = PageWorld(member).apply { games.serve(mosslight()) }

    @Test
    fun `a known card is there before anything is asked`() = runTest(dispatcher) {
        val world = world()
        world.games.known.value = mapOf("mosslight" to mosslight())
        val page = open(world, watches = false)
        assertEquals(
            "Mosslight",
            page.state.value.game
                ?.title,
        )
        assertEquals(GamePagePhase.Ready, page.state.value.phase)
        assertTrue(world.games.loads.isEmpty())
    }

    @Test
    fun `the page loads when somebody looks at it and downloads the game ahead`() = runTest(dispatcher) {
        val world = world()
        val page = open(world)
        assertEquals(GamePagePhase.Ready, page.state.value.phase)
        assertEquals(listOf("mosslight"), world.play.prefetched)
        assertEquals(listOf("mosslight"), world.rooms.watched)
    }

    @Test
    fun `a new release is said once and an old card is no news`() = runTest(dispatcher) {
        val world = world()
        world.games.known.value = mapOf("mosslight" to mosslight(version = 1))
        world.games.serve(mosslight(version = 2))
        val page = open(world)
        assertTrue(effects.isEmpty())
        world.games.serve(mosslight(version = 3))
        page.onIntent(GamePageIntent.Refresh)
        runCurrent()
        page.onIntent(GamePageIntent.Refresh)
        runCurrent()
        assertEquals(listOf<GamePageEffect>(GamePageEffect.Updated), effects)
        assertEquals(
            3,
            page.state.value.game
                ?.version,
        )
    }

    @Test
    fun `a game that is gone keeps its art`() = runTest(dispatcher) {
        val world = world()
        val page = open(world)
        world.games.server["mosslight"] = AppResult.failure(notFound)
        page.onIntent(GamePageIntent.Refresh)
        runCurrent()
        assertTrue(page.state.value.isGone)
        assertNotNull(page.state.value.game)
        page.onIntent(GamePageIntent.Play)
        assertTrue(world.play.requests.isEmpty())
    }

    @Test
    fun `a wrong address has nothing to show`() = runTest(dispatcher) {
        val page = open(PageWorld())
        assertTrue(page.state.value.isGone)
        assertNull(page.state.value.game)
    }

    @Test
    fun `a lost connection keeps the page`() = runTest(dispatcher) {
        val world = world()
        val page = open(world)
        world.games.server["mosslight"] = AppResult.failure(offline)
        page.onIntent(GamePageIntent.Refresh)
        runCurrent()
        assertEquals(GamePagePhase.Ready, page.state.value.phase)
        assertFalse(page.state.value.isRefreshing)
    }

    @Test
    fun `without a connection the card of the last visit fills the page and is no news later`() = runTest(dispatcher) {
        val world = world()
        world.network.isOnline.value = false
        world.games.saved["mosslight"] = mosslight()
        world.games.server["mosslight"] = AppResult.failure(offline)
        val page = open(world)
        assertEquals(GamePagePhase.Ready, page.state.value.phase)
        assertFalse(page.state.value.isOnline)
        world.games.serve(mosslight(version = 2))
        world.network.isOnline.value = true
        runCurrent()
        assertEquals(
            2,
            page.state.value.game
                ?.version,
        )
        assertTrue(effects.isEmpty())
    }

    @Test
    fun `without a connection and a card there is a reason and a retry`() = runTest(dispatcher) {
        val world = world()
        world.games.server["mosslight"] = AppResult.failure(offline)
        val page = open(world)
        assertIs<GamePagePhase.Failed>(page.state.value.phase)
        world.games.serve(mosslight())
        page.onIntent(GamePageIntent.Retry)
        runCurrent()
        assertEquals(GamePagePhase.Ready, page.state.value.phase)
    }

    @Test
    fun `a private link is not trusted before the server answers`() = runTest(dispatcher) {
        val link = "link_" + "a".repeat(40)
        val world = PageWorld(member = null)
        world.games.known.value = mapOf(link to mosslight(link))
        val waiting = open(world, link, watches = false)
        assertNull(waiting.state.value.game)
        assertEquals(GamePagePhase.Loading, waiting.state.value.phase)

        world.games.serve(mosslight(link, guests = true))
        val page = open(world, link)
        assertTrue(page.state.value.isLink)
        assertFalse(page.state.value.canRate)
        assertFalse(page.state.value.canRemix)
        assertEquals(PlayAction.Play, page.state.value.playAction)
    }

    @Test
    fun `a guest signs in to play a game of the Store and it starts after that`() = runTest(dispatcher) {
        val world = world(member = null)
        val page = open(world)
        assertEquals(PlayAction.SignIn, page.state.value.playAction)
        page.onIntent(GamePageIntent.Play)
        runCurrent()
        val question = assertIs<GamePageEffect.SignIn>(effects.single())
        assertTrue(world.play.requests.isEmpty())
        world.session.state.value = SessionState.Member(Author(id = "1", username = "me"))
        page.onIntent(question.then)
        assertEquals(
            "mosslight",
            world.play.requests
                .single()
                .gameId,
        )
    }

    @Test
    fun `a running game comes back instead of starting again`() = runTest(dispatcher) {
        val world = world()
        val page = open(world)
        world.play.nowPlaying.value = NowPlaying("mosslight", "Mosslight", null, roomId = "r1")
        world.play.stage.value = PlayStage.Minimized
        runCurrent()
        assertEquals(PlayAction.Back, page.state.value.playAction)
        assertEquals(RoomAction.Back, page.state.value.action(room("r1")))
        page.onIntent(GamePageIntent.Play)
        assertEquals(PlayStage.FullScreen, world.play.stage.value)
        assertTrue(world.play.requests.isEmpty())
    }

    @Test
    fun `nothing is asked for behind a running game`() = runTest(dispatcher) {
        val world = world()
        open(world)
        val before = world.games.loads.size
        world.play.stage.value = PlayStage.FullScreen
        runCurrent()
        assertEquals(before, world.games.loads.size)
        world.play.stage.value = PlayStage.None
        runCurrent()
        assertTrue(world.games.loads.size > before)
    }

    @Test
    fun `a vote counts and a failure says so once`() = runTest(dispatcher) {
        val world = world()
        val page = open(world)
        page.onIntent(GamePageIntent.Rate(5))
        runCurrent()
        assertEquals(5, page.state.value.vote)
        assertEquals(
            5,
            page.state.value.game
                ?.ratingCount,
        )
        // The same star again changes nothing.
        page.onIntent(GamePageIntent.Rate(5))
        runCurrent()
        assertEquals(listOf<Int?>(5), world.ratings.sent)

        world.ratings.answer = AppResult.failure(offline)
        page.onIntent(GamePageIntent.Rate(2))
        page.onIntent(GamePageIntent.Rate(1))
        runCurrent()
        assertEquals(1, effects.count { it is GamePageEffect.RateFailed })
        assertEquals(5, page.state.value.vote)
    }

    @Test
    fun `nobody rates before the server said who is looking and creators never do`() = runTest(dispatcher) {
        val world = world()
        world.ratings.viewer.value = null
        val page = open(world)
        assertFalse(page.state.value.canRate)
        page.onIntent(GamePageIntent.Rate(5))
        runCurrent()
        world.ratings.viewer.value = GameViewer(isCreator = true)
        runCurrent()
        page.onIntent(GamePageIntent.Rate(5))
        runCurrent()
        assertTrue(world.ratings.sent.isEmpty())
        assertTrue(page.state.value.canManage)
        assertFalse(page.state.value.canReport)
    }

    @Test
    fun `saving asks a guest to sign in and tells a member`() = runTest(dispatcher) {
        val world = world(member = null)
        val page = open(world)
        page.onIntent(GamePageIntent.ToggleSaved)
        runCurrent()
        assertEquals(SignInReason.Save, assertIs<GamePageEffect.SignIn>(effects.single()).reason)
        world.session.state.value = SessionState.Member(Author(id = "1", username = "me"))
        runCurrent()
        page.onIntent(GamePageIntent.ToggleSaved)
        runCurrent()
        assertEquals(
            true,
            page.state.value.game
                ?.isSaved,
        )
        assertTrue(GamePageEffect.Saved(true) in effects)
    }

    @Test
    fun `only the creator pins`() = runTest(dispatcher) {
        val world = world()
        val stranger = open(world)
        stranger.onIntent(GamePageIntent.TogglePinned)
        runCurrent()
        assertTrue(effects.isEmpty())

        val own = PageWorld(Author(id = "7", username = "lina")).apply { games.serve(mosslight()) }
        val page = open(own)
        page.onIntent(GamePageIntent.TogglePinned)
        runCurrent()
        assertEquals(listOf<GamePageEffect>(GamePageEffect.Pinned(true)), effects)
        own.games.pinAnswer = AppResult.failure(offline)
        page.onIntent(GamePageIntent.TogglePinned)
        runCurrent()
        assertIs<GamePageEffect.PinFailed>(effects.last())
    }

    @Test
    fun `rooms that could not be refreshed stay`() = runTest(dispatcher) {
        val world = world()
        world.rooms.live.value = LoadState.Loaded(persistentListOf(room("r1")))
        val page = open(world)
        world.rooms.live.value = LoadState.Failed(offline)
        runCurrent()
        assertEquals("r1", assertIs<LoadState.Loaded<List<Room>>>(page.state.value.rooms).content.single().id)
    }

    @Test
    fun `more games leave out the ones of blocked people`() = runTest(dispatcher) {
        val world = world()
        world.games.others = MoreGames(persistentListOf(mosslight("a", creatorId = "8"), mosslight("b", creatorId = "9")))
        val page = open(world)
        assertEquals(
            listOf("a", "b"),
            page.state.value.more.games
                .map { it.id },
        )
        val refreshes = world.comments.refreshes
        world.follows.setBlocked("9", true)
        runCurrent()
        assertEquals(
            listOf("a"),
            page.state.value.more.games
                .map { it.id },
        )
        assertTrue(world.comments.refreshes > refreshes)
    }

    @Test
    fun `the page goes where the link pointed but not after a long wait`() = runTest(dispatcher) {
        val world = world()
        world.comments.pages = listOf(listOf(comment(1)))
        val page = open(world)
        page.onIntent(GamePageIntent.Arrive(GameFocus.Replies))
        runCurrent()
        assertEquals(GameFocus.Replies, page.state.value.destination)
        page.onIntent(GamePageIntent.Arrived)
        assertNull(page.state.value.destination)

        val late = open(world().apply { games.server["mosslight"] = AppResult.failure(offline) })
        late.onIntent(GamePageIntent.Arrive(GameFocus.Play))
        advanceTimeBy(16_000)
        runCurrent()
        assertNull(late.state.value.destination)
    }

    @Test
    fun `a link that says play starts the game once`() = runTest(dispatcher) {
        val world = world()
        val page = open(world)
        page.onIntent(GamePageIntent.Arrive(GameFocus.Play))
        runCurrent()
        assertEquals(1, world.play.requests.size)
    }

    private fun room(id: String) = Room(id = id, name = id, capacity = 4, occupied = 1, playing = 1)
}

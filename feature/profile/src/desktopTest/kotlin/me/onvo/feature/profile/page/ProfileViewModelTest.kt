package me.onvo.feature.profile.page

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.people.Author
import me.onvo.domain.people.Profile
import me.onvo.domain.rooms.ProfileRoom
import me.onvo.domain.rooms.Room
import me.onvo.domain.session.SessionState
import me.onvo.feature.profile.page.ProfileContract.Effect
import me.onvo.feature.profile.page.ProfileContract.Intent
import me.onvo.feature.profile.page.ProfileContract.Problem
import me.onvo.feature.profile.support.FakeEngagement
import me.onvo.feature.profile.support.FakeFollows
import me.onvo.feature.profile.support.FakeGames
import me.onvo.feature.profile.support.FakeLive
import me.onvo.feature.profile.support.FakePeople
import me.onvo.feature.profile.support.FakePlay
import me.onvo.feature.profile.support.FakePosts
import me.onvo.feature.profile.support.FakeRooms
import me.onvo.feature.profile.support.FakeSession
import me.onvo.feature.profile.support.FakeStories
import me.onvo.feature.profile.support.offline
import me.onvo.feature.profile.support.sampleGame

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModelTest {
    private val people = FakePeople()
    private val follows = FakeFollows()
    private val games = FakeGames()
    private val posts = FakePosts()
    private val rooms = FakeRooms()
    private val session = FakeSession(SessionState.Member(Author("1", "you")))
    private val sana = Profile(Author("4", "sana", "Sana"))

    @BeforeTest
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun open(
        handle: String = "sana",
        tab: ProfileTab = ProfileTab.Posts,
        story: String? = null,
    ) = ProfileViewModel(
        ProfileTarget(handle, tab, story = story),
        people,
        follows,
        games,
        posts,
        FakeEngagement(),
        FakeStories(),
        session,
        rooms,
        FakeLive(),
        FakePlay(),
    )

    private fun TestScope.appear(model: ProfileViewModel) {
        model.onIntent(Intent.Appeared)
        advanceUntilIdle()
    }

    private fun answer(profile: Profile) {
        people.answer = AppResult.Success(profile)
    }

    @Test
    fun whatIsKnownShowsBeforeTheAnswer() = runTest {
        people.put(sana)
        assertEquals(
            "Sana",
            open()
                .state.value.profile
                ?.name,
        )
    }

    @Test
    fun aMissingAccountReplacesThePageButABadConnectionDoesNot() = runTest {
        people.put(sana)
        val model = open()
        appear(model)
        assertNotNull(model.state.value.profile)
        assertTrue(model.state.value.isStale)

        people.answer = AppResult.Failure(AppError.Network.ClientError(404))
        appear(model)
        assertNull(model.state.value.profile)
        assertEquals(Problem.NotFound, model.state.value.problem)
    }

    @Test
    fun offlineWithoutAnythingKnownIsAProblem() = runTest {
        val model = open()
        appear(model)
        assertIs<Problem.Failed>(model.state.value.problem)
        answer(sana)
        appear(model)
        assertNull(model.state.value.problem)
    }

    @Test
    fun aSuspendedAccountSaysSo() = runTest {
        answer(sana.copy(status = Profile.Status.Suspended))
        val model = open()
        appear(model)
        assertEquals(Problem.Closed("sana", Profile.Status.Suspended), model.state.value.problem)
    }

    @Test
    fun gamesAreFoundByNameAlsoWhenThePageOpensWithAnId() = runTest {
        games.byCreator["sana"] = listOf(sampleGame("a", "sana"), sampleGame("b", "maya"))
        answer(sana)
        val model = open(handle = "4")
        appear(model)
        assertEquals(
            listOf("a"),
            model.state.value.games.shown
                .map { it.id },
        )
        assertFalse("4" in games.asked)
        assertTrue(ProfileTab.Games in model.state.value.tabs)
    }

    @Test
    fun aTabThatDoesNotExistHereFallsBackToPosts() = runTest {
        answer(sana)
        val model = open(tab = ProfileTab.Saved)
        appear(model)
        assertEquals(ProfileTab.Posts, model.state.value.tab)
    }

    @Test
    fun aListLoadsWhenItsTabOpensAndOnlyOnce() = runTest {
        answer(sana)
        val model = open()
        appear(model)
        assertEquals(emptyList(), posts.opened)
        val first = model.feed(ProfileTab.Answers)
        advanceUntilIdle()
        assertEquals(first, model.feed(ProfileTab.Answers))
        assertEquals(listOf("answers/4"), posts.opened)
    }

    @Test
    fun nothingOfABlockedAccountStays() = runTest {
        answer(sana)
        people.similar = listOf(Author("7", "lena"))
        val model = open()
        appear(model)
        val before = model.feed(ProfileTab.Posts)
        assertNotNull(model.state.value.suggested)

        people.put(sana.copy(isBlocked = true))
        advanceUntilIdle()
        assertNull(model.feed(ProfileTab.Posts))
        assertNull(model.state.value.suggested)
        assertFalse(model.state.value.isOpen)

        people.put(sana)
        advanceUntilIdle()
        assertNotNull(model.feed(ProfileTab.Posts))
        assertTrue(before !== model.feed(ProfileTab.Posts))
    }

    @Test
    fun aProfileThatOpensWithATapLoadsOnceTheServerKnows() = runTest {
        val closed = sana.copy(isPrivate = true)
        answer(closed)
        val model = open()
        appear(model)
        val loads = people.loads.size

        follows.setBusy("4")
        answer(sana)
        people.put(sana)
        advanceUntilIdle()
        assertEquals(loads, people.loads.size, "the server would still answer with nothing")
        follows.setBusy()
        advanceUntilIdle()
        assertTrue(people.loads.size > loads)
    }

    @Test
    fun peopleLikeThisOneComeAfterAFollowAndOnlyOnce() = runTest {
        answer(sana)
        people.similar = listOf(Author("7", "lena"), Author("1", "you"))
        val model = open()
        appear(model)
        val suggested = assertNotNull(model.state.value.suggested)
        assertTrue(suggested.isSimilar)
        assertEquals(listOf("7"), suggested.people.map { it.id })
        assertFalse(model.state.value.showsSuggested)
        model.onIntent(Intent.Followed)
        assertTrue(model.state.value.showsSuggested)
    }

    @Test
    fun guestsAndTheOwnProfileGetNoSuggestions() = runTest {
        people.similar = listOf(Author("7", "lena"))
        answer(Profile(Author("1", "you")))
        val own = open("you")
        appear(own)
        assertTrue(own.state.value.isSelf)
        assertNull(own.state.value.suggested)

        session.state.value = SessionState.Guest
        answer(sana)
        val asGuest = open()
        appear(asGuest)
        assertNull(asGuest.state.value.suggested)
    }

    @Test
    fun onePinReplacesTheOther() = runTest {
        games.byCreator["you"] = listOf(sampleGame("a", "you", pinned = true), sampleGame("b", "you"))
        answer(Profile(Author("1", "you")))
        val model = open("you")
        appear(model)
        model.onIntent(Intent.Pin("b", true))
        advanceUntilIdle()
        assertEquals("b", model.state.value.games.pinned)
        assertEquals(
            listOf("b", "a"),
            model.state.value.games.shown
                .map { it.id },
        )
        assertEquals(Effect.Say("profile.games.pinnedToast"), model.effects.first())
    }

    @Test
    fun aPinThatFailedIsTakenBack() = runTest {
        games.byCreator["you"] = listOf(sampleGame("a", "you", pinned = true), sampleGame("b", "you"))
        games.pinAnswer = offline
        answer(Profile(Author("1", "you")))
        val model = open("you")
        appear(model)
        model.onIntent(Intent.Pin("b", true))
        advanceUntilIdle()
        assertEquals("a", model.state.value.games.pinned)
        assertEquals(true, assertIs<Effect.Say>(model.effects.first()).isError)
    }

    @Test
    fun theStoryOfALinkStartsOnce() = runTest {
        answer(sana)
        val model = open(story = "9")
        appear(model)
        assertEquals(Effect.ShowStory("9", null, "sana"), model.effects.first())
        appear(model)
        val later = mutableListOf<Effect>()
        val job =
            kotlinx.coroutines.CoroutineScope(Dispatchers.Main).let { scope ->
                kotlinx.coroutines.flow
                    .flow<Unit> { model.effects.collect { later += it } }
                    .launchIn(scope)
            }
        advanceUntilIdle()
        job.cancel()
        assertEquals(emptyList(), later)
    }

    @Test
    fun theRoomShowsWithItsGameAndNeverForPrivateAccounts() = runTest {
        games.byCreator["sana"] = listOf(sampleGame("a", "sana"))
        rooms.room.value = ProfileRoom("a", hosting = true, Room("r", "Night run", capacity = 8, occupied = 3, playing = 3))
        answer(sana)
        val model = open()
        val watching = model.presence.launchIn(backgroundScope)
        appear(model)
        assertEquals(
            "a",
            model.presence.value
                ?.game
                ?.id,
        )
        people.put(sana.copy(isPrivate = true))
        advanceUntilIdle()
        assertNull(model.presence.value)
        watching.cancel()
    }

    @Test
    fun whoWaitsForAnAnswerShowsOnTheOwnProfileOnly() = runTest {
        follows.waiting = listOf(Author("8", "omar"))
        answer(Profile(Author("1", "you")))
        val own = open("you")
        appear(own)
        assertEquals(
            listOf("8"),
            own.state.value.requests
                .map { it.id },
        )
        answer(sana)
        val other = open()
        appear(other)
        assertEquals(0, other.state.value.requests.size)
    }
}

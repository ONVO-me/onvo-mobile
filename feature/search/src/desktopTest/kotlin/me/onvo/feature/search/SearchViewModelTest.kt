package me.onvo.feature.search

import androidx.lifecycle.SavedStateHandle
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.games.Game
import me.onvo.domain.people.Author
import me.onvo.domain.people.Profile
import me.onvo.domain.search.SearchRepository
import me.onvo.navigation.PublicAddress
import me.onvo.testkit.people.FakeFollows
import me.onvo.testkit.people.FakePeople
import me.onvo.testkit.people.FakeSession

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {
    private class FakeSearch(
        private val people: FakePeople,
    ) : SearchRepository {
        override val recentPeople = MutableStateFlow<ImmutableList<Author>>(persistentListOf())

        override suspend fun people(query: String) = people.search(query, 50)

        override fun opened(person: Author) =
            recentPeople.update { (listOf(person) + it.filter { other -> other.id != person.id }).toImmutableList() }

        override fun forget(personId: String) = recentPeople.update { it.filter { p -> p.id != personId }.toImmutableList() }

        override fun clearRecent() {
            recentPeople.value = persistentListOf()
        }
    }

    private val me = Author("me", "ray", "Ray")
    private val rally = Author("1", "x1", "The Rally")
    private val ramen = Author("2", "ramen", "Kaito")
    private val follows = FakeFollows()
    private val people = FakePeople(listOf(me, rally, ramen).map { Profile(it) })
    private val search = FakeSearch(people)
    private val gameTexts = mutableListOf<String>()
    private var games: AppResult<ImmutableList<Game>, AppError> = AppResult.success(persistentListOf())
    private val saved = SavedStateHandle()
    private val isOnline = MutableStateFlow(true)

    private fun model(session: FakeSession = FakeSession(me)) = SearchViewModel(
        saved,
        search,
        people,
        follows,
        findGames = {
            gameTexts += it
            games
        },
        session,
        PublicAddress("https://site.test"),
        isOnline,
    )

    private fun test(body: suspend TestScope.() -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        body()
    }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun oneTextFindsPeopleGamesAndTopics() = test {
        people.onSearch = { AppResult.success(listOf(me, rally, ramen)) }
        val model = model()
        model.onIntent(SearchIntent.Type("ra"))
        runCurrent()
        assertTrue(model.state.value.isSearching)
        advanceTimeBy(300)
        assertEquals(persistentListOf(ramen, rally), model.state.value.people.items, "the best match first, never the viewer")
        assertEquals(listOf("ra"), gameTexts)
        assertTrue(model.state.value.games.isEmpty)
        model.onIntent(SearchIntent.Type("gam"))
        assertEquals(
            "gaming",
            model.state.value.topics
                .first()
                .slug,
        )
        assertEquals("gaming", SearchViewModel.topicsFor("ألعاب").firstOrNull()?.slug, "topics have their names in both languages")
    }

    @Test
    fun anAddressIsOpenedAndNotSearched() = test {
        val model = model()
        runCurrent()
        model.onIntent(SearchIntent.Type("https://site.test/ramen"))
        advanceTimeBy(300)
        assertNotNull(model.state.value.link)
        assertEquals(emptyList(), people.searches)
        model.onIntent(SearchIntent.Type("ramen"))
        assertNull(model.state.value.link)
    }

    @Test
    fun somebodyOpenedIsRemembered() = test {
        val model = model()
        model.onIntent(SearchIntent.OpenPerson(ramen))
        runCurrent()
        assertEquals(SearchEffect.Profile("ramen"), model.effects.first())
        assertEquals(listOf(ramen), model.state.value.recent)
        model.onIntent(SearchIntent.Forget(ramen))
        runCurrent()
        assertEquals(emptyList(), model.state.value.recent)
    }

    @Test
    fun onlyWhatFailedIsAskedAgain() = test {
        games = AppResult.failure(AppError.Network.NoConnection())
        val model = model()
        model.onIntent(SearchIntent.Type("ramen"))
        advanceTimeBy(300)
        assertNotNull(model.state.value.games.error)
        assertNull(model.state.value.error, "people were found, so it is no failure of the page")
        games = AppResult.success(persistentListOf())
        model.onIntent(SearchIntent.Retry)
        advanceTimeBy(300)
        assertNull(model.state.value.games.error)
        assertEquals(listOf("ramen"), people.searches)
        assertEquals(2, gameTexts.size)
    }

    @Test
    fun theSearchGoesOnWhenTheNetworkIsBack() = test {
        isOnline.value = false
        games = AppResult.failure(AppError.Network.NoConnection())
        people.onSuggested = { AppResult.failure(AppError.Network.NoConnection()) }
        val model = model()
        model.onIntent(SearchIntent.Type("ramen"))
        advanceTimeBy(300)
        assertTrue(model.state.value.isOffline)
        games = AppResult.success(persistentListOf())
        people.onSuggested = { AppResult.success(listOf(rally)) }
        isOnline.value = true
        advanceTimeBy(300)
        assertEquals(false, model.state.value.isOffline)
        assertTrue(model.state.value.games.isEmpty)
        assertEquals(listOf(rally), model.state.value.suggested)
    }

    @Test
    fun suggestionsStayWhenFollowedAndLeaveWhenBlocked() = test {
        val model = model()
        runCurrent()
        assertEquals(listOf(rally, ramen), model.state.value.suggested)
        follows.setFollowing(rally, true)
        runCurrent()
        assertEquals(listOf(rally, ramen), model.state.value.suggested)
        follows.setBlocked(rally.id, true)
        runCurrent()
        assertEquals(listOf(ramen), model.state.value.suggested)
    }

    @Test
    fun theTextSurvivesTheEndOfTheProcess() = test {
        model().onIntent(SearchIntent.Type("ramen"))
        val again = model(FakeSession())
        advanceTimeBy(300)
        assertEquals("ramen", again.state.value.text)
        assertEquals(persistentListOf(ramen), again.state.value.people.items)
        assertEquals(emptyList(), again.state.value.suggested, "a guest gets no suggestions")
    }

    @Test
    fun aLongTextIsCutForTheGames() = test {
        val model = model()
        model.onIntent(SearchIntent.Type("a".repeat(200)))
        advanceTimeBy(300)
        assertTrue(gameTexts.single().length <= SearchViewModel.MAX_GAME_TEXT)
    }
}

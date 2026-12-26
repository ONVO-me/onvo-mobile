package me.onvo.feature.projects

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.domain.build.ProjectBoard
import me.onvo.domain.build.ProjectBoardState
import me.onvo.feature.projects.list.ProjectsEffect
import me.onvo.feature.projects.list.ProjectsIntent
import me.onvo.feature.projects.list.ProjectsViewModel
import me.onvo.navigation.AppLink.ProjectFilter

@OptIn(ExperimentalCoroutinesApi::class)
class ProjectsViewModelTest {
    private val server = ProjectServer()
    private val main = StandardTestDispatcher()
    private val isOnline = MutableStateFlow(true)
    private val asked = mutableListOf<List<String>>()

    @BeforeTest
    fun start() = Dispatchers.setMain(main)

    @AfterTest
    fun end() = Dispatchers.resetMain()

    private fun TestScope.open(): ProjectsViewModel {
        val board = ProjectBoard(server, MemoryEdits(), backgroundScope, { "7" })
        val model =
            ProjectsViewModel(
                board,
                {
                    asked += it
                    emptyList()
                },
                isOnline,
            )
        model.onIntent(ProjectsIntent.Load)
        runCurrent()
        return model
    }

    @Test
    fun theFiltersKnowWhereAGameStands() = runTest(main) {
        server.link = 1
        val state = open().state.value
        assertEquals(
            listOf(1, 0, 1, 0),
            listOf(ProjectFilter.All, ProjectFilter.Drafts, ProjectFilter.Live, ProjectFilter.Published).map(state::count),
        )
        assertEquals(1, state.copy(filter = ProjectFilter.Live).found.size)
        assertTrue(state.copy(filter = ProjectFilter.Published).found.isEmpty())
        assertEquals(1, state.copy(filter = ProjectFilter.Published).suggested.size)
    }

    @Test
    fun anImportShowsInTheListAtOnce() = runTest(main) {
        val model = open()
        val before =
            model.state.value.board.projects
                .single()
                .latest
        server.add()
        server.arrivals.tryEmit(GAME)
        runCurrent()
        assertEquals(
            before + 1,
            model.state.value.board.projects
                .single()
                .latest,
        )
    }

    @Test
    fun searchLooksInTheNames() = runTest(main) {
        val model = open()
        model.onIntent(ProjectsIntent.Search("night"))
        assertEquals(1, model.state.value.found.size)
        model.onIntent(ProjectsIntent.Search("racing"))
        assertTrue(
            model.state.value.found
                .isEmpty(),
        )
    }

    @Test
    fun numbersAreOnlyReadForGamesInTheStore() = runTest(main) {
        val model = open()
        assertTrue(asked.isEmpty())
        server.live = 1
        model.onIntent(ProjectsIntent.Refresh)
        runCurrent()
        assertEquals(listOf(GAME), asked.first())
    }

    @Test
    fun aFirstLoadThatFailsOffersAnotherTryAndTheNextConnectionTakesIt() = runTest(main) {
        server.isOnline = false
        val model = open()
        assertIs<ProjectBoardState.Phase.Failed>(model.state.value.board.phase)
        isOnline.value = false
        runCurrent()
        server.isOnline = true
        isOnline.value = true
        runCurrent()
        assertEquals(1, model.state.value.found.size)
    }

    @Test
    fun aFailedRefreshKeepsTheListAndSaysSo() = runTest(main) {
        val model = open()
        val effects = mutableListOf<ProjectsEffect>()
        backgroundScope.launch { model.effects.collect(effects::add) }
        server.next("projects", 500)
        model.onIntent(ProjectsIntent.Refresh)
        runCurrent()
        assertEquals(1, model.state.value.found.size)
        assertEquals(listOf<ProjectsEffect>(ProjectsEffect.RefreshFailed), effects)
    }
}

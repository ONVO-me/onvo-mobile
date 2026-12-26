package me.onvo.shared.people

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.state.LoadState
import me.onvo.domain.people.Author
import me.onvo.domain.people.Profile
import me.onvo.shared.people.picker.PeoplePickerModel
import me.onvo.testkit.people.FakeFollows
import me.onvo.testkit.people.FakePeople

@OptIn(ExperimentalCoroutinesApi::class)
class PeoplePickerModelTest {
    private val me = Author("me", "me", "Me")
    private val maya = Author("1", "maya", "Maya")
    private val leo = Author("2", "leo", "Leonard")
    private val mark = Author("3", "x9", "Mark")
    private val people = FakePeople(listOf(me, maya, leo, mark).map { Profile(it) })
    private val follows = FakeFollows()

    private fun TestScope.model(
        recent: List<Author> = emptyList(),
        hidden: Set<String> = emptySet(),
        limit: Int = Int.MAX_VALUE,
        scope: CoroutineScope = backgroundScope,
    ) = PeoplePickerModel(scope, people, follows.relationships, me.id, MutableStateFlow(recent), hidden, limit)

    @Test
    fun recentAndSuggestedPeopleAreOfferedOnce() = runTest {
        val model = model(recent = listOf(maya), hidden = setOf(mark.id))
        model.start()
        runCurrent()
        assertEquals(listOf(maya), model.state.value.recent)
        assertEquals(
            LoadState.Loaded(persistentListOf(leo)),
            model.state.value.suggested,
            "not the viewer, not a member already, nobody twice",
        )
        follows.setBlocked(maya.id, true)
        runCurrent()
        assertEquals(emptyList(), model.state.value.recent)
    }

    @Test
    fun peopleOnTheDeviceAreFoundBeforeTheServerAnswers() = runTest {
        val model = model(recent = listOf(maya))
        model.search("ma")
        runCurrent()
        assertEquals(persistentListOf(maya), model.state.value.found)
        assertTrue(model.state.value.isSearching)
        advanceTimeBy(300)
        assertEquals(persistentListOf(maya, mark), model.state.value.found)
        assertFalse(model.state.value.isSearching)
        model.search("")
        runCurrent()
        assertNull(model.state.value.found)
    }

    @Test
    fun aFailureCanBeTriedAgain() = runTest {
        people.onSuggested = { AppResult.failure(AppError.Network.NoConnection()) }
        val model = model()
        model.start()
        runCurrent()
        assertIs<LoadState.Failed>(model.state.value.suggested)
        people.onSuggested = { AppResult.success(listOf(leo)) }
        model.retry()
        runCurrent()
        assertEquals(LoadState.Loaded(persistentListOf(leo)), model.state.value.suggested)
    }

    @Test
    fun aFullListTakesNobodyElse() = runTest {
        val model = model(limit = 2)
        listOf(maya, leo, mark).forEach(model::toggle)
        assertEquals(listOf(maya, leo), model.state.value.picked)
        assertFalse(model.state.value.canToggle(mark))
        model.toggle(maya)
        model.toggle(mark)
        assertEquals(listOf(leo, mark), model.state.value.picked)
        model.lock(setOf(leo.id))
        model.toggle(leo)
        model.clear()
        assertEquals(listOf(leo), model.state.value.picked, "an invitation that went out stays")
    }
}

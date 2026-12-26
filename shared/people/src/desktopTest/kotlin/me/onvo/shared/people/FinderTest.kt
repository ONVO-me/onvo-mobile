package me.onvo.shared.people

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.shared.people.search.Finder

@OptIn(ExperimentalCoroutinesApi::class)
class FinderTest {
    private val asked = mutableListOf<String>()
    private val answers = mutableMapOf<String, CompletableDeferred<AppResult<ImmutableList<String>, AppError>>>()

    private suspend fun answer(query: String): AppResult<ImmutableList<String>, AppError> {
        asked += query
        return answers.getOrPut(query) { CompletableDeferred() }.await()
    }

    private fun found(vararg names: String) = AppResult.success(persistentListOf(*names))

    @Test
    fun onlyThePauseAsks() = runTest {
        val finder = Finder(backgroundScope, none = persistentListOf<String>(), search = ::answer)
        for (text in listOf("m", "ma", "@may", " @may ")) {
            finder.typed(text)
            advanceTimeBy(100)
        }
        assertTrue(finder.state.value.isSearching)
        advanceTimeBy(300)
        assertEquals(listOf("may"), asked)
    }

    @Test
    fun anOldAnswerNeverReplacesANewerText() = runTest {
        val finder = Finder(backgroundScope, none = persistentListOf<String>(), search = ::answer)
        finder.typed("a")
        advanceTimeBy(300)
        answers.getValue("a").complete(found("a"))
        runCurrent()
        finder.typed("ab")
        assertEquals(persistentListOf("a"), finder.state.value.results, "the last results stay meanwhile")
        advanceTimeBy(300)
        finder.typed("abc")
        answers.getValue("ab").complete(found("ab"))
        advanceTimeBy(300)
        assertEquals(persistentListOf("a"), finder.state.value.results)
        answers.getValue("abc").complete(found("abc"))
        runCurrent()
        assertEquals(persistentListOf("abc"), finder.state.value.results)
        finder.typed("")
        assertNull(finder.state.value.results)
    }

    @Test
    fun aFailureIsShownAndAskedAgain() = runTest {
        val finder = Finder(backgroundScope, none = persistentListOf<String>(), search = ::answer)
        finder.typed("a")
        advanceTimeBy(300)
        val error = AppError.Network.NoConnection()
        answers.getValue("a").complete(AppResult.failure(error))
        runCurrent()
        assertEquals(error, finder.state.value.error)
        answers.clear()
        finder.retry()
        assertNull(finder.state.value.error)
        advanceTimeBy(300)
        answers.getValue("a").complete(found("a"))
        runCurrent()
        assertEquals(persistentListOf("a"), finder.state.value.results)
    }

    @Test
    fun aTextTooShortFindsNobody() = runTest {
        val finder = Finder(backgroundScope, shortest = 2, none = persistentListOf<String>(), search = ::answer)
        finder.typed("a")
        advanceTimeBy(300)
        assertEquals(persistentListOf(), finder.state.value.results)
        assertEquals(emptyList(), asked)
    }
}

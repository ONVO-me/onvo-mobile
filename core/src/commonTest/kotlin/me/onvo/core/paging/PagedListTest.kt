package me.onvo.core.paging

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult

private data class Row(
    val id: Int,
    val text: String = "",
)

/** A list against a server that answers when the test says so, in any order. */
@OptIn(ExperimentalCoroutinesApi::class)
class PagedListTest {
    private val broken = AppError.Network.ServerError(500)
    private val offline = AppError.Network.NoConnection()

    private class Pages(
        private val scope: TestScope,
    ) {
        val asked = mutableListOf<String?>()
        private val answers = mutableListOf<CompletableDeferred<AppResult<Page<Row>, AppError>>>()
        var cached: List<Int>? = null

        /** The next answers come from the offline cache. */
        var failure: AppError? = null

        val source =
            PageSource.of(
                cached = { cached?.let { ids -> Page(ids.map { Row(it) }) } },
                load = { cursor ->
                    asked += cursor
                    CompletableDeferred<AppResult<Page<Row>, AppError>>().also(answers::add).await()
                },
            )

        fun answer(
            number: Int,
            vararg ids: Int,
            next: String? = null,
        ) = finish(number, AppResult.success(Page(ids.map { Row(it) }, next, failure)))

        fun fail(
            number: Int,
            error: AppError,
        ) = finish(number, AppResult.failure(error))

        private fun finish(
            number: Int,
            answer: AppResult<Page<Row>, AppError>,
        ) {
            scope.runCurrent()
            answers[number].complete(answer)
            scope.runCurrent()
        }
    }

    private fun check(test: suspend TestScope.(Pages) -> Unit) = runTest { test(Pages(this)) }

    private fun TestScope.list(
        pages: Pages,
        distance: Int = 2,
    ) = PagedList(this, pages.source, distance) { it.id }

    private fun TestScope.loaded(
        pages: Pages,
        vararg ids: Int,
        next: String? = null,
    ): PagedList<Row> {
        val list = list(pages)
        list.load()
        pages.answer(0, *ids, next = next)
        return list
    }

    private val PagedList<Row>.ids get() = items.map { it.id }
    private val PagedList<Row>.now get() = state.value

    @Test
    fun pagesWithoutDoubles() = check { pages ->
        val list = loaded(pages, 1, 2, 2, 3, next = Offsets.cursor(4))
        assertEquals(listOf(1, 2, 3), list.ids)
        list.loadMore(after = Row(1))
        runCurrent()
        assertEquals(1, pages.asked.size, "too early")
        list.loadMore(after = Row(2))
        list.loadMore(after = Row(3))
        runCurrent()
        assertTrue(list.now.isLoadingMore)
        pages.answer(1, 3, 4)
        assertEquals(listOf(null, "offset:4"), pages.asked)
        assertEquals(listOf(1, 2, 3, 4), list.ids)
        assertFalse(list.now.hasMore)
        assertFalse(list.now.isLoadingMore)
    }

    @Test
    fun aLoadedListIsNotLoadedAgain() = check { pages ->
        val list = loaded(pages, 1)
        assertTrue(list.load().isCompleted)
        runCurrent()
        assertEquals(1, pages.asked.size)
    }

    @Test
    fun oneHeadRequestAtATime() = check { pages ->
        val list = list(pages)
        list.load()
        list.load()
        runCurrent()
        assertEquals(1, pages.asked.size)
        // What asked for the refresh may be newer than the answer on its way, so it asks once more.
        list.refresh()
        list.refresh()
        runCurrent()
        assertEquals(1, pages.asked.size)
        pages.answer(0, 1)
        assertEquals(2, pages.asked.size)
        pages.answer(1, 2)
        assertEquals(listOf(2), list.ids)
        assertEquals(2, pages.asked.size)
    }

    @Test
    fun theLastVisitComesFirst() = check { pages ->
        pages.cached = listOf(9, 8)
        val list = list(pages)
        assertTrue(list.now.isFirstLoad)
        list.load()
        runCurrent()
        assertEquals(listOf(9, 8), list.ids)
        assertTrue(list.now.isRefreshing)
        pages.answer(0, 7)
        assertEquals(listOf(7), list.ids, "a fresh page replaces the last visit")
        assertFalse(list.now.isRefreshing)
    }

    @Test
    fun theLastVisitStaysWhenOffline() = check { pages ->
        pages.cached = listOf(9)
        val list = list(pages)
        list.load()
        pages.fail(0, offline)
        assertEquals(listOf(9), list.ids)
        assertEquals(offline, list.now.refreshError)
    }

    @Test
    fun aSavedAnswerIsNotFresh() = check { pages ->
        pages.failure = offline
        val list = list(pages)
        list.load()
        pages.answer(0, 9, next = "a")
        assertEquals(listOf(9), list.ids)
        assertEquals(offline, list.now.refreshError)
        list.loadMore(after = Row(9))
        pages.fail(1, offline)
        assertNotNull(list.now.moreError, "the end of the list has something to say")

        pages.failure = null
        list.load()
        pages.answer(2, 7)
        assertEquals(listOf(7), list.ids, "the next visit asks again")
        assertNull(list.now.refreshError)

        pages.failure = offline
        list.refresh()
        pages.answer(3, 9)
        assertEquals(listOf(7), list.ids, "an old copy does not replace newer rows")
        assertNotNull(list.now.refreshError)
    }

    @Test
    fun theFirstPageFails() = check { pages ->
        val list = list(pages)
        list.load()
        pages.fail(0, broken)
        assertEquals(broken, assertIs<PagedPhase.Failed>(list.now.phase).error)
        assertFalse(list.now.isRefreshing)
        list.load()
        pages.answer(1)
        assertTrue(list.now.isEmpty)
    }

    @Test
    fun aFailedRefreshKeepsTheRows() = check { pages ->
        val list = loaded(pages, 1, 2)
        list.refresh()
        runCurrent()
        assertTrue(list.now.isRefreshing)
        pages.fail(1, broken)
        assertEquals(listOf(1, 2), list.ids)
        assertEquals(broken, list.now.refreshError)
        assertFalse(list.now.isRefreshing)
    }

    @Test
    fun theNextPageFailsOnce() = check { pages ->
        val list = loaded(pages, 1, next = "a")
        list.loadMore(after = Row(1))
        pages.fail(1, broken)
        assertNotNull(list.now.moreError)
        assertEquals(listOf(1), list.ids)
        list.loadMore(after = Row(1))
        runCurrent()
        assertEquals(2, pages.asked.size, "scrolling does not try again")
        list.loadMore()
        pages.answer(2, 2)
        assertNull(list.now.moreError)
        assertEquals(listOf(1, 2), list.ids)
    }

    @Test
    fun aRefreshKeepsThePlaceOfTheReader() = check { pages ->
        val list = loaded(pages, 1, 2, next = "a")
        list.loadMore(after = Row(2))
        pages.answer(1, 3, 4, next = "b")
        list.refresh()
        pages.answer(2, 0, 1, next = "c")
        assertEquals(listOf(0, 1, 2, 3, 4), list.ids)
        list.loadMore(after = Row(4))
        pages.answer(3, 5)
        assertEquals("b", pages.asked.last())
        list.refresh()
        pages.answer(4, 20, 21, next = "z")
        assertEquals(listOf(20, 21), list.ids, "too much is new in between")
    }

    @Test
    fun anOldSearchDoesNotWin() = check { pages ->
        val list = loaded(pages, 1)
        val other = Pages(this)
        list.refresh()
        runCurrent()
        list.change(other.source)
        runCurrent()
        assertEquals(1, other.asked.size)
        assertEquals(listOf(1), list.ids, "no flicker")
        other.answer(0, 5)
        pages.answer(1, 1, 2)
        assertEquals(listOf(5), list.ids)
    }

    /** Rows of the last visit are on screen, so they do not appear again when the fresh page brings them. */
    @Test
    fun theReaderReachesTheEndBeforeTheFreshPage() = check { pages ->
        pages.cached = listOf(1, 2)
        val list = list(pages)
        list.load()
        runCurrent()
        list.loadMore(after = Row(2))
        pages.answer(0, 1, 2, next = Offsets.cursor(2))
        pages.answer(1, 3)
        assertEquals(listOf(1, 2, 3), list.ids)
    }

    @Test
    fun aRefreshAlsoRepairsTheEnd() = check { pages ->
        val list = loaded(pages, 1, next = "a")
        list.loadMore(after = Row(1))
        pages.fail(1, broken)
        list.refresh()
        pages.answer(2, 1, next = "a")
        assertNull(list.now.moreError)
        pages.answer(3, 2)
        assertEquals(listOf(1, 2), list.ids)
    }

    @Test
    fun oldRowsDoNotPageTheNextSearch() = check { pages ->
        val list = loaded(pages, 1, 2, next = Offsets.cursor(2))
        val other = Pages(this)
        list.change(other.source)
        runCurrent()
        list.loadMore(after = Row(2))
        list.loadMore()
        runCurrent()
        assertEquals(listOf<String?>(null), other.asked, "an old position means nothing to the new list")
        other.answer(0, 5, next = Offsets.cursor(1))
        list.loadMore()
        other.answer(1, 6)
        assertEquals(listOf(5, 6), list.ids)
    }

    @Test
    fun aFailedSearchDoesNotKeepOldRows() = check { pages ->
        val list = loaded(pages, 1)
        val other = Pages(this)
        list.change(other.source)
        other.fail(0, broken)
        assertEquals(emptyList(), list.ids)
        assertIs<PagedPhase.Failed>(list.now.phase)
    }

    @Test
    fun aRefusedRemovalStaysOutOfTheNextSearch() = check { pages ->
        val list = loaded(pages, 1, 2)
        val other = Pages(this)
        list.remove(1) {
            list.change(other.source)
            other.answer(0, 5)
            AppResult.failure(broken)
        }
        assertEquals(listOf(5), list.ids)
    }

    @Test
    fun aRemovedRowDoesNotComeBack() = check { pages ->
        val list = loaded(pages, 1, 2, 3, next = Offsets.cursor(3))
        list.refresh()
        runCurrent()
        list.remove(2)
        pages.answer(1, 1, 2, 3, next = Offsets.cursor(3))
        assertEquals(listOf(1, 3), list.ids)
        list.refresh()
        pages.answer(2, 1, 2, 3)
        assertEquals(listOf(1, 2, 3), list.ids, "a request made later knows better")
    }

    @Test
    fun aRemovedRowMovesTheNextPageUp() = check { pages ->
        val list = loaded(pages, 1, 2, 3, next = Offsets.cursor(3))
        list.remove(2)
        list.loadMore()
        runCurrent()
        assertEquals("offset:2", pages.asked.last())
        pages.answer(1, 4)
        assertEquals(listOf(1, 3, 4), list.ids)
    }

    @Test
    fun refusedChangesAreTakenBack() = check { pages ->
        val list = loaded(pages, 1, 2, 3)
        val answer =
            list.remove(2) {
                assertEquals(listOf(1, 3), list.ids)
                AppResult.failure(broken)
            }
        assertIs<AppResult.Failure<AppError>>(answer)
        assertEquals(listOf(1, 2, 3), list.ids)
        list.replace(Row(1, "new")) {
            assertEquals("new", list.items[0].text)
            AppResult.failure(broken)
        }
        assertEquals("", list.items[0].text)
        list.insert(Row(9)) { AppResult.failure(broken) }
        assertEquals(listOf(1, 2, 3), list.ids)
    }

    /** Somebody closes the screen while the request runs: nobody knows whether the server took it. */
    @Test
    fun aCancelledChangeIsTakenBack() = check { pages ->
        val list = loaded(pages, 1, 2)
        val job = launch { list.remove(2) { CompletableDeferred<AppResult<Unit, AppError>>().await() } }
        runCurrent()
        assertEquals(listOf(1), list.ids)
        job.cancel()
        runCurrent()
        assertEquals(listOf(1, 2), list.ids)
    }

    @Test
    fun aNewerChangeSurvivesTheEndOfAnOlderOne() = check { pages ->
        val list = loaded(pages, 1)
        val first = CompletableDeferred<AppResult<Unit, AppError>>()
        launch { list.replace(Row(1, "a")) { first.await() } }
        runCurrent()
        list.replace(Row(1, "b"))
        first.complete(AppResult.failure(broken))
        runCurrent()
        assertEquals("b", list.items[0].text)
    }

    @Test
    fun anInsertedRowTakesItsStoredForm() = check { pages ->
        val list = loaded(pages, 1)
        list.insert(Row(-1)) { AppResult.success(Row(7, "stored")) }
        assertEquals(listOf(Row(7, "stored"), Row(1)), list.items)
    }

    @Test
    fun repeatedPagesDoNotStopTheList() = check { pages ->
        val list = loaded(pages, 1, next = Offsets.cursor(1))
        list.loadMore()
        pages.answer(1, 1, next = Offsets.cursor(2))
        pages.answer(2, 2)
        assertEquals(listOf(1, 2), list.ids)
    }

    @Test
    fun aServerThatRepeatsItselfIsNotAskedForever() = check { pages ->
        val list = loaded(pages, 1, next = "0")
        list.loadMore()
        repeat(5) { pages.answer(it + 1, 1, next = "${it + 1}") }
        assertEquals(6, pages.asked.size)
        assertFalse(list.now.hasMore)
        assertFalse(list.now.isLoadingMore)
    }

    @Test
    fun requestsEndWithTheScope() = check { pages ->
        val owner = CoroutineScope(coroutineContext + Job())
        val list = PagedList(owner, pages.source) { it.id }
        list.load()
        runCurrent()
        owner.cancel()
        pages.answer(0, 1)
        assertEquals(emptyList(), list.ids)
    }
}

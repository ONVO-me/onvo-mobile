package me.onvo.data.posts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import me.onvo.core.error.AppError
import me.onvo.core.paging.Page
import me.onvo.core.result.AppResult
import me.onvo.core.result.getOrNull
import me.onvo.domain.posts.Post

class HomeFeedSourceTest {
    private val asked = mutableListOf<Pair<String?, Boolean>>()

    private fun page(
        vararg ids: Int,
        next: String? = null,
    ): AppResult<Page<Post>, AppError> = AppResult.success(Page(ids.map { Post(id = "$it", postId = "p$it") }, next))

    private fun source(vararg answers: AppResult<Page<Post>, AppError>): HomeFeedSource {
        val left = ArrayDeque(answers.toList())
        return HomeFeedSource { cursor, refresh ->
            asked += cursor to refresh
            left.removeFirst()
        }
    }

    private fun AppResult<Page<Post>, AppError>.ids() = getOrNull()?.items?.map { it.id }

    @Test
    fun ranksAnewOnlyAfterTheFirstLoad() = runTest {
        val feed = source(page(1), page(2))
        feed.load(null)
        feed.load(null)
        assertEquals(listOf(null to false, null to true), asked.toList())
    }

    @Test
    fun anEmptyPageWithACursorIsNotTheEnd() = runTest {
        val feed = source(page(next = "a"), page(next = "b"), page(1, next = "c"))
        val first = feed.load(null)
        assertEquals(listOf("1"), first.ids())
        assertEquals("c", first.getOrNull()?.next)
    }

    @Test
    fun anExpiredCursorContinuesWithWhatWasNotShown() = runTest {
        val feed = source(page(1, 2, next = "a"), page(), page(2, 1, next = "b"), page(1, 3, next = "c"))
        feed.load(null)
        val second = feed.load("a")
        assertEquals(listOf("3"), second.ids())
        assertEquals("c", second.getOrNull()?.next)
        assertEquals(listOf<Pair<String?, Boolean>>(null to false, "a" to false, null to false, "b" to false), asked.toList())
    }

    @Test
    fun endsWhenANewRankingHasNothingNew() = runTest {
        val feed = source(page(1, 2, next = "a"), page(), page(2, 1))
        feed.load(null)
        val end = feed.load("a")
        assertEquals(emptyList(), end.ids())
        assertNull(end.getOrNull()?.next)
    }

    @Test
    fun aRepostAndItsOriginalAreOnePost() = runTest {
        val feed = source(page(1, 1, 2, next = "a"), page(2, 3))
        assertEquals(listOf("1", "2"), feed.load(null).ids())
        assertEquals(listOf("3"), feed.load("a").ids())
    }

    @Test
    fun aFailedPageCanBeAskedForAgain() = runTest {
        val offline = AppResult.failure(AppError.Network.NoConnection())
        val feed = source(page(1, next = "a"), offline, page(2, next = "b"))
        feed.load(null)
        assertIs<AppResult.Failure<AppError>>(feed.load("a"))
        assertEquals(listOf("2"), feed.load("a").ids())
    }

    @Test
    fun waitsForABusyServerBeforeAnybodyHearsOfIt() = runTest {
        val busy = AppResult.failure(AppError.Network.ServerError(503))
        val feed = source(page(1, next = "a"), AppResult.failure(AppError.Network.RateLimited()), busy, busy, page(2))
        feed.load(null)
        assertEquals(listOf("2"), feed.load("a").ids())
        assertTrue(currentTime == 14_000L, "$currentTime")
    }
}

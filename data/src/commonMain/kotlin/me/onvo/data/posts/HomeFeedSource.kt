package me.onvo.data.posts

import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import me.onvo.core.error.AppError
import me.onvo.core.error.retryAfter
import me.onvo.core.error.status
import me.onvo.core.paging.Page
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.data.session.ensureSameAccount
import me.onvo.domain.posts.Post
import me.onvo.domain.session.SessionGeneration

/**
 * The pages of one ranking of "For you". The server has two answers that a plain pager misreads:
 * an empty page that still has a next cursor, and an expired cursor, which looks exactly like the
 * end of the feed.
 *
 * @param fetch asks for a page. `refresh` puts new posts first and works on the first page only.
 */
internal class HomeFeedSource(
    private val saved: suspend () -> Page<Post>? = { null },
    private val fetch: suspend (cursor: String?, refresh: Boolean) -> AppResult<Page<Post>, AppError>,
) : PageSource<Post> {
    private var delivered: Set<String> = emptySet()
    private var hasStarted = false

    override suspend fun cached(): Page<Post>? = saved()

    override suspend fun load(cursor: String?): AppResult<Page<Post>, AppError> = if (cursor == null) first() else next(cursor)

    private suspend fun first(): AppResult<Page<Post>, AppError> {
        val page =
            when (val answer = filled(fetch(null, hasStarted))) {
                is AppResult.Success -> answer.value
                is AppResult.Failure -> return answer
            }
        hasStarted = true
        delivered = emptySet()
        return AppResult.success(deliver(page))
    }

    private suspend fun next(cursor: String): AppResult<Page<Post>, AppError> {
        var page =
            when (val answer = filled(patient { fetch(cursor, false) })) {
                is AppResult.Success -> answer.value
                is AppResult.Failure -> return answer
            }
        if (page.items.isNotEmpty() || page.next != null) return AppResult.success(deliver(page))

        // Ended or expired. A new ranking continues with what was not shown yet. Every page that is
        // returned brings something new, so this can not go in circles.
        var place: String? = null
        for (attempt in 0..EXTRA_PAGES) {
            page =
                when (val answer = filled(patient { fetch(place, false) })) {
                    is AppResult.Success -> answer.value
                    is AppResult.Failure -> return answer
                }
            // Without a connection the saved first page comes back, which is no new ranking.
            if (page.savedBecause != null) return AppResult.failure(page.savedBecause ?: AppError.Network.NoConnection())
            if (page.items.any { it.key !in delivered }) return AppResult.success(deliver(page))
            place = page.next ?: break
        }
        return AppResult.success(Page(emptyList()))
    }

    /** The server may have filtered a whole page. Its cursor still moves forward. */
    private suspend fun filled(answer: AppResult<Page<Post>, AppError>): AppResult<Page<Post>, AppError> {
        var result = answer
        repeat(EMPTY_PAGES) {
            val page = (result as? AppResult.Success)?.value ?: return result
            val cursor = page.next
            if (page.items.isNotEmpty() || cursor == null) return result
            result = fetch(cursor, false)
        }
        return result
    }

    private fun deliver(page: Page<Post>): Page<Post> {
        val known = delivered.toHashSet()
        // A repost and its original are the same post. The first one stays.
        val items = page.items.filter { known.add(it.key) }
        delivered = known
        return page.copy(items = items)
    }

    private val Post.key: String get() = postId ?: id

    private companion object {
        const val EMPTY_PAGES = 5
        const val EXTRA_PAGES = 3
    }
}

/**
 * Tries a following page again before the reader hears of it: once after a pause when the server is
 * counting requests, and twice shortly after it was too busy.
 */
internal suspend fun <T> patient(ask: suspend () -> AppResult<T, AppError>): AppResult<T, AppError> {
    val login = SessionGeneration.current
    var wasRefused = false
    var wasBusy = 0
    while (true) {
        val answer = ask()
        val error = (answer as? AppResult.Failure)?.error ?: return answer
        when {
            login != SessionGeneration.current -> return answer

            error.status == 429 && !wasRefused -> {
                wasRefused = true
                delay((error.retryAfter ?: 10.seconds).coerceIn(1.seconds, 15.seconds))
            }

            error.status == 503 && wasBusy < 2 -> delay(if (wasBusy++ == 0) 1.seconds else 3.seconds)

            else -> return answer
        }
        ensureSameAccount(login)
    }
}

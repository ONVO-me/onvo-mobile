package me.onvo.core.paging

import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult

/** One page of a list. */
data class Page<out T>(
    val items: List<T>,
    /** Where the following page starts. Null at the end of the list. */
    val next: String? = null,
    /** Why the server could not be asked. The rows are those of the last visit then. */
    val savedBecause: AppError? = null,
)

/** Where the rows of a [PagedList] come from. The first page has no cursor. */
fun interface PageSource<T> {
    suspend fun load(cursor: String?): AppResult<Page<T>, AppError>

    /** The first page as it was the last time, shown until the server answers. */
    suspend fun cached(): Page<T>? = null

    companion object {
        /** A source that can show what it knew before the server answers. */
        fun <T> of(
            cached: suspend () -> Page<T>?,
            load: suspend (cursor: String?) -> AppResult<Page<T>, AppError>,
        ): PageSource<T> = object : PageSource<T> {
            override suspend fun load(cursor: String?) = load(cursor)

            override suspend fun cached() = cached()
        }

        /** A list that is complete from the start. */
        fun <T> fixed(items: List<T>): PageSource<T> = PageSource { AppResult.success(Page(items)) }
    }
}

/** The same rows in another form, for a repository that maps what the server sent. */
fun <T, R> PageSource<T>.map(transform: (T) -> R): PageSource<R> {
    fun Page<T>.mapped() = Page(items.map(transform), next, savedBecause)
    return PageSource.of(
        cached = { cached()?.mapped() },
        load = { cursor ->
            when (val answer = load(cursor)) {
                is AppResult.Success -> AppResult.success(answer.value.mapped())
                is AppResult.Failure -> answer
            }
        },
    )
}

/**
 * A cursor for routes that count rows instead of naming a place.
 *
 * [PagedList] knows this form: a row that is removed on the device moves the next page up by one.
 */
object Offsets {
    private const val MARK = "offset:"

    fun cursor(offset: Int): String = MARK + offset

    /** The offset to ask for. The first page starts at 0. */
    fun read(cursor: String?): Int = readOrNull(cursor) ?: 0

    internal fun readOrNull(cursor: String?): Int? = cursor?.takeIf { it.startsWith(MARK) }?.removePrefix(MARK)?.toIntOrNull()
}

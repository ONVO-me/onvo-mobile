package me.onvo.data.media

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.jsonObject
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.data.api.ApiJson
import me.onvo.data.api.JsonRow
import me.onvo.data.http.toAppError
import me.onvo.data.http.toAppErrorOrNull
import me.onvo.domain.media.Gif
import me.onvo.domain.media.GifRepository

/**
 * The library of GIPHY.
 *
 * @param http a client of its own. The one for our API tells the server about the phone, which is
 * nobody else's business.
 */
class GifRepositoryImpl(
    private val http: HttpClient,
    private val key: String,
) : GifRepository {
    override val isAvailable: Boolean = key.isNotBlank()

    override suspend fun search(
        query: String,
        offset: Int,
    ): AppResult<List<Gif>, AppError> {
        val term = query.trim().take(LONGEST)
        return ask({
            http.get("https://api.giphy.com/v1/gifs/" + if (term.isEmpty()) "trending" else "search") {
                parameter("api_key", key)
                parameter("rating", "pg-13")
                parameter("limit", PAGE)
                parameter("offset", offset)
                if (term.isNotEmpty()) parameter("q", term)
            }
        }) { JsonRow(ApiJson.parseToJsonElement(it.bodyAsText()).jsonObject).list("data") { row -> row.gif() } }
    }

    override suspend fun download(gif: Gif): AppResult<ByteArray, AppError> = ask({ http.get(gif.webpUrl) }) { it.bodyAsBytes() }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun <T> ask(
        request: suspend () -> HttpResponse,
        read: suspend (HttpResponse) -> T,
    ): AppResult<T, AppError> = try {
        val answer = request()
        answer.toAppErrorOrNull()?.let { AppResult.failure(it) } ?: AppResult.success(read(answer))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (problem: Throwable) {
        AppResult.failure(problem.toAppError())
    }

    private companion object {
        const val PAGE = 30
        const val LONGEST = 50
    }
}

/** Uploads take 3 MB, and a feed has to load the picture for everybody. */
private const val LARGEST_BYTES = 2_000_000L

private fun JsonRow.gif(): Gif? {
    val images = row("images") ?: return null
    val small = images.row("fixed_width") ?: return null
    val original = images.row("original")?.takeIf { (it.long("webp_size") ?: Long.MAX_VALUE) <= LARGEST_BYTES && it.isSafe("webp") }
    val best = original ?: small
    if (!small.isSafe("webp") || !best.isSafe("webp")) return null
    return Gif(
        id = id("id") ?: missing("id"),
        title = text("alt_text") ?: text("title").orEmpty(),
        previewUrl = small.text("webp") ?: missing("webp"),
        webpUrl = best.text("webp") ?: missing("webp"),
        width = best.int("width")?.takeIf { it > 0 } ?: missing("width"),
        height = best.int("height")?.takeIf { it > 0 } ?: missing("height"),
    )
}

private fun JsonRow.isSafe(key: String) = string(key)?.startsWith("https://") == true

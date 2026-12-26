package me.onvo.data.media

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import me.onvo.core.result.AppResult
import me.onvo.data.api.ApiJson
import me.onvo.data.api.JsonRow
import me.onvo.domain.media.CatalogKind
import me.onvo.domain.media.Gif
import me.onvo.domain.media.track

class CatalogTest {
    private fun row(json: String) = JsonRow(ApiJson.parseToJsonElement(json).jsonObject)

    @Test
    fun `a song with a preview can be played`() {
        val song =
            row(
                """{"id":"s1","title":"Song","artist":"A, B","album":null,"image_url":"https://i.example/1",
                "preview_url":"https://p.example/1","duration_ms":201000,"url":"https://open.example/s1"}""",
            ).song()
        assertEquals("A, B", song.subtitle)
        assertEquals("https://p.example/1", song.track?.previewUrl)
        assertEquals(201_000, song.track?.fullDurationMs)
        assertEquals("song", song.pick.reference.type)
    }

    @Test
    fun `a song without a safe preview can not`() {
        assertNull(row("""{"id":"s1","title":"Song","preview_url":null,"url":"javascript:alert(1)"}""").song().run { track ?: url })
        assertNull(row("""{"id":"s1","title":"Song","preview_url":"http://p.example/1"}""").song().track)
    }

    @Test
    fun `a series keeps its kind for the publish request`() {
        val show = row("""{"id":"7","title":"Show","year":2019,"poster_url":null,"overview":null,"kind":"tv"}""").film(CatalogKind.Movie)
        assertEquals("tv", show.pick.reference.kind)
        assertEquals("2019", show.subtitle)
    }

    private val answer =
        """{"data":[
        {"id":"g1","title":"Cat GIF","alt_text":"A cat jumps","images":{
          "fixed_width":{"webp":"https://m.example/s.webp","width":"200","height":"150"},
          "original":{"webp":"https://m.example/o.webp","webp_size":"900000","width":"480","height":"360"}}},
        {"id":"g2","title":"Big","images":{
          "fixed_width":{"webp":"https://m.example/s2.webp","width":"200","height":"100"},
          "original":{"webp":"https://m.example/o2.webp","webp_size":"9000000","width":"900","height":"450"}}},
        {"id":"g3","title":"No picture","images":{}},
        {"id":"g4","title":"Unsafe","images":{"fixed_width":{"webp":"http://m.example/s.webp","width":"1","height":"1"}}}]}"""

    @Test
    fun `gifs come in a size that fits an upload`() = runTest {
        var asked = ""
        val http =
            HttpClient(
                MockEngine { request ->
                    asked = request.url.toString()
                    respond(answer)
                },
            )
        val found = assertIs<AppResult.Success<List<Gif>>>(GifRepositoryImpl(http, "key").search(" cats & dogs ", 30)).value
        assertEquals(listOf("https://m.example/o.webp" to 480, "https://m.example/s2.webp" to 200), found.map { it.webpUrl to it.width })
        assertEquals("A cat jumps", found.first().title)
        assertTrue(asked.startsWith("https://api.giphy.com/v1/gifs/search?") && "offset=30" in asked && "%26" in asked, asked)
    }

    @Test
    fun `a build without a key has no gifs and a refusal is an error`() = runTest {
        val http = HttpClient(MockEngine { respond("", HttpStatusCode.TooManyRequests) })
        assertFalse(GifRepositoryImpl(http, "").isAvailable)
        assertIs<AppResult.Failure<*>>(GifRepositoryImpl(http, "key").search("", 0))
    }
}

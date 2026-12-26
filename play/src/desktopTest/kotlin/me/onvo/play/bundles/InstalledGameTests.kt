package me.onvo.play.bundles

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InstalledGameTests {
    private val folder = Files.createTempDirectory("onvo-installed").toFile()

    @AfterTest
    fun removeFolder() {
        folder.deleteRecursively()
    }

    private fun game(vararg files: Pair<String, String>): InstalledGame {
        val content = folder.with("content", files.joinToString("") { it.second }.encodeToByteArray())
        return InstalledGame(
            files.map {
                GameArchive.File(
                    it.first,
                    it.second
                        .encodeToByteArray()
                        .size
                        .toLong(),
                )
            },
            content,
        )
    }

    private fun InstalledGame.text(
        path: String,
        range: String? = null,
    ) = assertNotNull(answer(InstalledGame.folder + path, range), path).open().use { it.readBytes().decodeToString() }

    @Test
    fun onlyListedFilesExist() {
        game("index.html" to "<p>", "a b/é.png" to "picture", "e\u0301.txt" to "two", "é.txt" to "one", "none" to "").use { game ->
            assertEquals("picture", game.text("a%20b/%C3%A9.png?v=2#x"))
            assertEquals("one", game.text("%C3%A9.txt"))
            assertEquals("two", game.text("e%CC%81.txt"))
            assertEquals(0, game.answer(InstalledGame.folder + "none")?.count)
            val others =
                listOf(
                    "https://game.invalid/",
                    "https://game.invalid/INDEX.html",
                    "https://game.invalid/../content",
                    "https://game.invalid/%2E%2E/content",
                    "https://game.invalid//index.html",
                    "https://game.invalid/index.html/",
                    "https://other.invalid/index.html",
                    "https://game.invalid:1/index.html",
                    "https://game.invalid.example/index.html",
                    "http://game.invalid/index.html",
                    "file:///index.html",
                    "https://game.invalid/%FF",
                    "https://game.invalid/%2",
                    "https://game.invalid",
                    "",
                )
            for (url in others) assertNull(game.answer(url), url)
        }
    }

    @Test
    fun theListMustCoverTheContent() {
        val content = folder.with("content", "abc".encodeToByteArray())
        for (bytes in listOf(
            2L,
            4L,
        )) {
            assertPlayError("wrong_release") { InstalledGame(listOf(GameArchive.File("index.html", bytes)), content) }
        }
        assertPlayError("wrong_release") {
            InstalledGame(listOf(GameArchive.File("index.html", 5), GameArchive.File("a", -2)), content)
        }
    }

    private class RangeCase(
        val range: String?,
        val status: Int,
        val body: String,
        val place: String?,
    )

    private val rangeCases =
        listOf(
            RangeCase(null, 200, "0123456789", null),
            RangeCase("bytes=0-1", 206, "01", "bytes 0-1/10"),
            RangeCase("bytes=4-", 206, "456789", "bytes 4-9/10"),
            RangeCase("bytes=8-99", 206, "89", "bytes 8-9/10"),
            RangeCase("bytes=-3", 206, "789", "bytes 7-9/10"),
            RangeCase("bytes=-99", 206, "0123456789", "bytes 0-9/10"),
            RangeCase("Bytes=9-9", 206, "9", "bytes 9-9/10"),
            RangeCase("bytes=10-", 416, "", "bytes */10"),
            RangeCase("bytes=-0", 416, "", "bytes */10"),
            RangeCase("bytes=0-1,3-4", 200, "0123456789", null),
            RangeCase("bytes=3-1", 200, "0123456789", null),
            RangeCase("bytes=-", 200, "0123456789", null),
            RangeCase("bytes=a-b", 200, "0123456789", null),
            RangeCase("bytes=99999999999999999999-", 200, "0123456789", null),
            RangeCase("lines=0-1", 200, "0123456789", null),
        )

    @Test
    fun ranges() {
        game("index.html" to "page", "song.mp3" to "0123456789", "after" to "secret").use { game ->
            for (case in rangeCases) {
                val answer = assertNotNull(game.answer(InstalledGame.folder + "song.mp3", case.range))
                assertEquals(case.status, answer.status, case.range)
                assertEquals(case.place, answer.headers["Content-Range"], case.range)
                assertEquals(case.body.length.toString(), answer.headers["Content-Length"], case.range)
                assertEquals("audio/mpeg", answer.headers["Content-Type"])
                assertEquals(case.body, answer.open().use { it.readBytes().decodeToString() }, case.range)
            }
        }
    }

    /** What Chromium does with the stream of an intercepted request, see `InputStreamReader::Seek`. */
    private fun GameFileAnswer.asAWebViewReadsIt(
        first: Long,
        last: Long?,
    ): Pair<Long, String> {
        openForWebView().use { stream ->
            val size = stream.available().toLong()
            val length = minOf(last ?: Long.MAX_VALUE, size - 1) - first + 1
            var left = first
            while (left > 0) left -= stream.skip(left).also { assertTrue(it > 0) }
            val body = ArrayList<Byte>()
            val piece = ByteArray(4)
            while (true) {
                val count = stream.read(piece)
                if (count < 0) break
                body += piece.take(count)
            }
            return length to body.toByteArray().decodeToString()
        }
    }

    @Test
    fun webViewsGetExactlyTheRangeTheyAskedFor() {
        game("index.html" to "page", "song.mp3" to "0123456789", "after" to "secret").use { game ->
            fun read(
                first: Long,
                last: Long?,
            ) = assertNotNull(game.answer(InstalledGame.folder + "song.mp3", "bytes=$first-${last ?: ""}")).asAWebViewReadsIt(first, last)
            assertEquals(2L to "01", read(0, 1))
            assertEquals(4L to "3456", read(3, 6))
            assertEquals(6L to "456789", read(4, null))
            assertEquals(2L to "89", read(8, 99))
            val whole = assertNotNull(game.answer(InstalledGame.folder + "song.mp3"))
            assertEquals(10L to "0123456789", whole.asAWebViewReadsIt(0, null))
        }
    }

    @Test
    fun aWebViewResponseHasNoHeaderTwice() {
        game("index.html" to "<p>").use { game ->
            val answer = assertNotNull(game.answer(InstalledGame.folder + "index.html"))
            assertEquals("text/html", answer.mimeType)
            assertEquals("utf-8", answer.encoding)
            assertTrue(answer.webViewHeaders.keys.none { it == "Content-Type" || it == "Content-Length" })
            assertEquals("null", answer.webViewHeaders["Access-Control-Allow-Origin"])
        }
    }

    @Test
    fun types() {
        val types =
            mapOf(
                "a.JS" to "text/javascript; charset=utf-8",
                "b/c.mjs" to "text/javascript; charset=utf-8",
                "x.wasm" to "application/wasm",
                "f.woff2" to "font/woff2",
                "a.b.png" to "image/png",
                "data" to "application/octet-stream",
                "a.png/data" to "application/octet-stream",
                "x.pck" to "application/octet-stream",
                "x." to "application/octet-stream",
            )
        for ((path, type) in types) assertEquals(type, MediaType.of(path), path)
    }

    /** The system may empty the cache, or the person the store, while the game runs. */
    @Test
    fun filesOutliveTheirDeletion() {
        val long = "x".repeat(1_300_000)
        val game = game("index.html" to long)
        folder.deleteRecursively()
        assertEquals(long, game.text("index.html"))
        game.close()
    }

    @Test
    fun aClosedGameGivesNothingMore() {
        val game = game("index.html" to "x".repeat(200_000))
        val other = game.shared()
        val answer = assertNotNull(game.answer(InstalledGame.folder + "index.html"))
        val stream = answer.open()
        assertEquals('x'.code, stream.read())
        game.close()
        game.close()
        assertEquals(200_000, other.text("index.html").length, "Somebody else still has it open")
        other.close()
        assertFailsWith<IOException> { answer.open().read() }
        assertFailsWith<IOException> { stream.readBytes() }
    }

    @Test
    fun manyThreadsReadAtOnce() {
        val random = java.util.Random(1)
        val parts = List(20) { ByteArray(1 + random.nextInt(300_000)).also(random::nextBytes) }
        val content = File(folder, "content").apply { outputStream().use { out -> parts.forEach(out::write) } }
        val game = InstalledGame(parts.mapIndexed { index, part -> GameArchive.File("$index", part.size.toLong()) }, content)
        val pool = Executors.newFixedThreadPool(8)
        val results =
            List(200) { round ->
                pool.submit {
                    val index = round % parts.size
                    val first = round % parts[index].size
                    val answer = assertNotNull(game.answer(InstalledGame.folder + "$index", "bytes=$first-"))
                    assertContentEquals(parts[index].copyOfRange(first, parts[index].size), answer.open().use { it.readBytes() })
                }
            }
        for (result in results) result.get(20, TimeUnit.SECONDS)
        pool.shutdown()
        game.close()
    }
}

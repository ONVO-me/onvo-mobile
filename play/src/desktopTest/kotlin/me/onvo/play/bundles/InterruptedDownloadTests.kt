package me.onvo.play.bundles

import java.io.File
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.runBlocking
import me.onvo.play.contract.PlayGame
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import okio.Buffer

/** A phone in a train: the connection ends again and again while a game loads. */
class InterruptedDownloadTests {
    private val folder = Files.createTempDirectory("onvo-interrupted").toFile()
    private val server = MockWebServer()

    @AfterTest
    fun cleanUp() {
        server.close()
        folder.deleteRecursively()
    }

    /** Serves one game. `answer` decides how the archive arrives, given the place it is asked from. */
    private inner class Station(
        val payload: ByteArray,
        private val answer: (from: Int, zip: ByteArray) -> MockResponse,
    ) : Dispatcher() {
        private val zipFile = File(folder, "game.zip")
        private val source = PackedGame.Source("index.html", folder.with("source", payload))
        private val packed = PackedGame.pack(listOf(source), zipFile, "a".repeat(64), ByteArray(16))
        val zip = zipFile.readBytes()
        val starts = CopyOnWriteArrayList<Int>()
        private val archive = GameArchive(server.url("/cdn/game.zip").toString(), "f", packed.size, packed.sha256, packed.key, packed.files)
        val game = PlayGame(id = "moss", sha256 = archive.digest, pageURL = server.url("/edge/moss").toString(), title = "Moss")

        fun with(answer: (from: Int, zip: ByteArray) -> MockResponse) = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = this@Station.dispatch(request, answer)
        }

        override fun dispatch(request: RecordedRequest) = dispatch(request, answer)

        private fun dispatch(
            request: RecordedRequest,
            answer: (Int, ByteArray) -> MockResponse,
        ): MockResponse = when (request.url.encodedPath) {
            "/edge/moss/game.json" -> MockResponse.Builder().body(archive.canonicalJSON).build()
            "/cdn/game.zip" -> {
                val from =
                    request.headers["Range"]
                        ?.removePrefix("bytes=")
                        ?.removeSuffix("-")
                        ?.toInt() ?: 0
                starts += from
                answer(from, zip)
            }
            else -> MockResponse.Builder().code(404).build()
        }
    }

    private fun rest(
        from: Int,
        zip: ByteArray,
    ) = MockResponse
        .Builder()
        .code(if (from == 0) 200 else 206)
        .apply { if (from > 0) addHeader("Content-Range", "bytes $from-${zip.size - 1}/${zip.size}") }
        .body(Buffer().write(zip, from, zip.size - from))

    private fun store() = BundleStore(
        web = server.url("/").toString(),
        shelf = GameShelf(File(folder, "Games"), 1L shl 30, System::currentTimeMillis) { null },
        limits = GameDownload.Limits(rules = BundleDownload.Rules(pauses = List(4) { 10.milliseconds })),
    )

    @Test
    fun aGameArrivesWholeThroughManyCuts() = runBlocking {
        server.start()
        val payload = Random(7).nextBytes(6 shl 20)
        // Every connection ends halfway, until what is left is small.
        val station =
            Station(payload) { from, zip ->
                val response = rest(from, zip)
                if (zip.size - from > 1 shl 20) response.onResponseBody(SocketEffect.CloseSocket())
                response.build()
            }
        server.dispatcher = station
        val fractions = CopyOnWriteArrayList<Double>()
        store().content(station.game) { fractions += it }.use { content ->
            val answer = assertNotNull(assertIs<GameContent.Files>(content).files.answer(InstalledGame.folder + "index.html"))
            assertContentEquals(payload, answer.open().use { it.readBytes() })
        }
        assertTrue(station.starts.size >= 3, "${station.starts}")
        assertEquals(station.starts.sorted().distinct(), station.starts, "Nothing is asked for twice")
        assertEquals(fractions.sorted(), fractions)
    }

    @Test
    fun aServerThatChangesTheFileMeanwhileIsNotBelieved() = runBlocking {
        server.start()
        val station =
            Station(Random(8).nextBytes(3 shl 20)) { from, zip ->
                val other = if (from == 0) zip else zip.copyOf().also { it.fill(1, from, zip.size) }
                val response = rest(from, other)
                if (from == 0) response.onResponseBody(SocketEffect.CloseSocket())
                response.build()
            }
        server.dispatcher = station
        assertPlayError("wrong_release") { store().content(station.game) }
        assertEquals(2, station.starts.size)
        assertEquals(emptyList(), File(folder, "Games").list()?.toList())
    }

    /** The person gives up, or the system ends the app. The next start goes on from there. */
    @Test
    fun aLargeDownloadGoesOnAfterItWasGivenUp() = runBlocking {
        server.start()
        var isDown = false
        val station =
            Station(Random(9).nextBytes(20 shl 20)) { from, zip ->
                if (isDown) {
                    MockResponse.Builder().onResponseStart(SocketEffect.CloseSocket()).build()
                } else {
                    rest(from, zip).onResponseBody(SocketEffect.CloseSocket()).build().also { isDown = true }
                }
            }
        server.dispatcher = station
        val games = File(folder, "Games")
        assertPlayError("offline") { store().content(station.game) }
        assertEquals(listOf("${station.game.sha256}.part"), games.list()?.toList())
        val arrived =
            games
                .listFiles()
                .orEmpty()
                .single()
                .length()
                .toInt()

        // This one is only offline. It says so at once, and nothing is lost.
        assertPlayError("offline") { store().content(station.game) }
        assertEquals(
            arrived.toLong(),
            games
                .listFiles()
                .orEmpty()
                .single()
                .length(),
        )

        server.dispatcher = station.with { from, zip -> rest(from, zip).build() }
        val fractions = CopyOnWriteArrayList<Double>()
        store().content(station.game) { fractions += it }.close()
        assertEquals(arrived, station.starts.last())
        assertTrue(fractions.first() > 0.4)
        assertEquals(listOf("${station.game.sha256}.game"), games.list()?.toList())
    }

    /** What an ended app left lies in its draft. It may be damaged, or the server may know no ranges. */
    @Test
    fun aPartThatIsOfNoUseCostsOnlyTime() = runBlocking {
        server.start()
        val games = File(folder, "Games")
        val station = Station(Random(10).nextBytes(12 shl 20)) { from, zip -> rest(from, zip).build() }
        val whole = station.with { _, zip -> rest(0, zip).build() }
        val outside = station.with { from, zip -> if (from > 0) MockResponse.Builder().code(416).build() else rest(0, zip).build() }
        val good = station.zip.copyOf(5 shl 20)
        val cases =
            listOf(
                Triple(station, good, listOf(good.size)),
                Triple(station, ByteArray(good.size), listOf(good.size, 0)),
                Triple(station, station.zip + 1.toByte(), listOf(0)),
                Triple(whole, good, listOf(good.size, 0)),
                Triple(outside, good, listOf(good.size, 0)),
            )
        for ((server, left, starts) in cases) {
            this@InterruptedDownloadTests.server.dispatcher = server
            station.starts.clear()
            File(games, ".x.draft").apply { mkdirs() }.with("${station.game.sha256}.part", left)
            val store = store()
            store.content(station.game).close()
            assertEquals(starts, station.starts.toList())
            assertEquals(listOf("${station.game.sha256}.game"), games.list()?.toList())
            store.clear()
        }
    }

    @Test
    fun oldPartsDoNotStay() = runBlocking {
        val games = File(folder, "Games").apply { mkdirs() }
        val bytes = ByteArray(5 shl 20)
        val old = games.with("a.part", bytes).apply { setLastModified(System.currentTimeMillis() - 2L * 24 * 60 * 60 * 1000) }
        val new = games.with("b.part", bytes)
        val shelf = GameShelf(games, 1L shl 30, System::currentTimeMillis) { 50L shl 20 }
        shelf.removeDrafts()
        assertEquals(listOf(false, true), listOf(old, new).map { it.exists() })
        assertEquals(bytes.size.toLong(), shelf.usage())
        assertPlayError("storage_full") { shelf.makeRoom(1, kept = null) }
        assertTrue(new.exists(), "Not for a game that nobody asked for")
        shelf.makeRoom(1, kept = emptySet())
        assertFalse(new.exists())
    }
}

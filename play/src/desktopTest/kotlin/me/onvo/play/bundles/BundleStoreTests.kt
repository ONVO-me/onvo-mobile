package me.onvo.play.bundles

import java.io.File
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.PlayGame
import me.onvo.play.crypto.SHA256Digest

/** Games of the older kind, one text each. */
class BundleStoreTests {
    private val server = HTTPFixture()
    private val root = Files.createTempDirectory("onvo-store").toFile()
    private val directory = File(root, "Games")
    private val bundle = "var OnvoGame = {}; // é".encodeToByteArray()
    private val edge = "/edge/moss/game.txt"
    private val site = "/game/moss/game.js"

    @AfterTest
    fun cleanUp() {
        server.close()
        root.deleteRecursively()
    }

    private fun store(
        capacity: Long = 1 shl 20,
        patience: Duration = 10.seconds,
        folder: File = directory,
        web: String = server.url,
        now: () -> Long = System::currentTimeMillis,
    ) = BundleStore(
        web,
        GameShelf(folder, capacity, now, freeBytes = { null }),
        GameDownload.Limits(bundle = SIZE_LIMIT, rules = BundleDownload.Rules(patience, pauses = listOf(10.milliseconds))),
    )

    private fun game(
        data: ByteArray,
        id: String = "moss",
    ) = PlayGame(id = id, version = 3, sha256 = SHA256Digest.hex(data), pageURL = "${server.url}/edge/moss", title = "Moss")

    private suspend fun BundleStore.bundle(
        game: PlayGame,
        progress: (Double) -> Unit = {},
    ) = assertIs<GameContent.Bundle>(content(game, progress)).data

    /** Requests for bundles. Each place is asked for a description first. */
    private val bundleRequests get() = server.requests.map { it.target }.filter { "/game.json" !in it }

    // Sources

    @Test
    fun addresses() {
        val digest = SHA256Digest.hex(bundle)

        fun edge(page: String) = BundleSource.edge(page, digest)?.bundle
        assertEquals("https://a.example/g/moss/game.txt?digest=$digest", edge("https://a.example/g/moss/"))
        assertEquals("https://a.example/game.txt?digest=$digest", edge("https://a.example"))
        val refused =
            listOf(
                "http://a.example/g",
                "https://u:p@a.example/g",
                "https://a.example/g?x=1",
                "https://a.example/g#x",
                "file:///g",
                "",
                "http://127.0.0.1/g",
                "https://a.example\\@b.example/g",
                "https://a example/g",
                "https:///g",
                "https://a.example:99999/g",
            )
        for (page in refused) assertNull(edge(page), page)
        assertNull(BundleSource.edge("https://a.example/g", "../x"))
        assertEquals("https://a.example/g/moss/game.json?digest=$digest", BundleSource.edge("https://a.example/g/moss/", digest)?.archive)
        val site = BundleSource.site(PlayGame(id = "a/../b?", title = ""), "https://onvo.example")
        assertEquals("https://onvo.example/game/a%2F..%2Fb%3F/game.json", site?.archive)
        assertEquals("https://onvo.example/game/a%2F..%2Fb%3F/game.js", site?.bundle)
    }

    /** A published address must not make a release build talk to the device itself without encryption. */
    @Test
    fun localServersAreOnlyForLocalStacks() {
        val game = game(bundle)
        assertEquals(1, BundleSource.all(game, "https://onvo.example").size)
        assertEquals(2, BundleSource.all(game, server.url).size)
        assertEquals(0, BundleSource.all(game, "http://onvo.example").size)
    }

    /** It passes every check of ours, but not those of the network library. */
    @Test
    fun anAddressWithoutMeaningIsOnlyMissing() = runBlocking {
        val game = game(bundle).copy(pageURL = "https://a..b/edge/moss")
        server.on(site) { _, client -> client.ok(bundle) }
        assertContentEquals(bundle, store().bundle(game))
    }

    @Test
    fun edgeComesFirstAndIsAskedOnce() = runBlocking {
        val game = game(bundle)
        server.on(edge) { _, client -> client.ok(bundle) }
        val store = store()
        assertFalse(store.contains(game))
        assertContentEquals(bundle, store.bundle(game))
        assertContentEquals(bundle, store.bundle(game))
        assertEquals(listOf("/edge/moss/game.json", edge).map { "$it?digest=${game.sha256}" }, server.requests.map { it.target })
        for (header in listOf("cookie:", "authorization:", "referer:")) assertFalse(header in server.requests[0].headers)
        assertTrue(store.contains(game))
        assertEquals(bundle.size.toLong(), store.usage())
    }

    @Test
    fun anOlderGameCanBeMeasuredAndRemoved() = runBlocking {
        val game = game(bundle)
        server.on(edge) { _, client -> client.ok(bundle) }
        val store = store()
        store.bundle(game)
        assertEquals(bundle.size.toLong(), store.size(game))
        assertTrue(store.remove(game))
        assertNull(store.size(game))
        // Without a digest nothing is ever on the disk, and a digest that is none names no file.
        for (digest in listOf(null, "../../x")) {
            assertNull(store.size(game.copy(sha256 = digest)))
            assertTrue(store.remove(game.copy(sha256 = digest)))
        }
    }

    @Test
    fun siteAnswersWhenTheEdgeCannot() = runBlocking {
        val broken =
            listOf<Pair<String, (HTTPFixture.Request, HTTPFixture.Client) -> Unit>>(
                "wrong bytes" to { _, client -> client.ok("other".encodeToByteArray()) },
                "redirect" to
                    { _, client -> client.head("302 Found", mapOf("Location" to "${server.url}/elsewhere", "Content-Length" to "0")) },
                "truncated" to { _, client ->
                    client.head("200 OK", mapOf("Content-Length" to "${bundle.size}"))
                    client.write(bundle.copyOf(5))
                },
                "down" to { _, client -> client.fail("503 Service Unavailable") },
            )
        server.on("/elsewhere") { _, client -> client.ok(bundle) }
        server.on(site) { _, client -> client.ok(bundle) }
        for ((name, answer) in broken) {
            server.on(edge, answer)
            val store = store()
            assertContentEquals(bundle, store.bundle(game(bundle)), name)
            store.clear()
        }
        assertFalse("/elsewhere" in server.targets)
        assertEquals(broken.size, server.targets.count { it == site })
    }

    @Test
    fun refusals() = runBlocking {
        val game = game(bundle)
        assertPlayError("missing") { store().bundle(game) }
        server.on(site) { _, client -> client.ok("other".encodeToByteArray()) }
        assertPlayError("wrong_release") { store().bundle(game) }
        server.on(site) { _, client -> client.fail("500 Oops") }
        assertPlayError("unavailable") { store().bundle(game) }
        server.on(site) { _, client -> client.head("200 OK", mapOf("Content-Length" to "${SIZE_LIMIT + 1}")) }
        assertPlayError("too_large") { store().bundle(game) }
        // Without a length the limit holds while the bytes arrive.
        val chunk = ByteArray(1 shl 18) { 0x20 }
        server.on(site) { _, client ->
            client.head("200 OK", emptyMap())
            repeat(5) { client.write(chunk) }
        }
        assertPlayError("too_large") { store().bundle(game) }
        assertEquals(0, store().usage())
    }

    /** A few bytes on the wire can become gigabytes. */
    @Test
    fun aCompressedBombStopsAtTheLimit() = runBlocking {
        val packed = java.io.ByteArrayOutputStream()
        java.util.zip
            .GZIPOutputStream(packed)
            .use { gzip -> repeat(64) { gzip.write(ByteArray(1 shl 20)) } }
        server.on(site) { _, client ->
            client.head("200 OK", mapOf("Content-Length" to "${packed.size()}", "Content-Encoding" to "gzip"))
            client.write(packed.toByteArray())
        }
        assertPlayError("too_large") { store().bundle(PlayGame(id = "moss", title = "")) }
        Unit
    }

    @Test
    fun compressedGamesArriveWhole() = runBlocking {
        val large = ByteArray(700_000) { (it % 97).toByte() }
        val packed = java.io.ByteArrayOutputStream()
        java.util.zip
            .GZIPOutputStream(packed)
            .use { it.write(large) }
        server.on(edge) { request, client ->
            assertTrue("accept-encoding: gzip" in request.headers)
            client.head("200 OK", mapOf("Content-Length" to "${packed.size()}", "Content-Encoding" to "gzip"))
            client.write(packed.toByteArray())
        }
        val fractions = CopyOnWriteArrayList<Double>()
        assertContentEquals(large, store().bundle(game(large)) { fractions += it })
        assertEquals(1.0, fractions.last())
    }

    @Test
    fun silenceEndsADownloadButASlowOneMayFinish() = runBlocking {
        val game = game(bundle)
        server.on(site) { _, client ->
            client.head("200 OK", mapOf("Content-Length" to "${bundle.size}"))
            for (byte in bundle) {
                Thread.sleep(60)
                client.write(byteArrayOf(byte))
            }
        }
        assertContentEquals(bundle, store(patience = 1.seconds).bundle(game))
        store().clear()

        val release = Semaphore(0)
        server.on(site) { _, client ->
            client.head("200 OK", mapOf("Content-Length" to "${bundle.size}"))
            client.write(bundle.copyOf(3))
            release.tryAcquire(8, TimeUnit.SECONDS)
        }
        assertPlayError("timeout") { store(patience = 1.seconds).bundle(game) }
        release.release()
    }

    @Test
    fun noServerIsOffline() = runBlocking {
        val gone = HTTPFixture().also { it.close() }
        assertPlayError("offline") { store(web = gone.url).bundle(PlayGame(id = "moss", title = "")) }
        Unit
    }

    // Sharing one download

    @Test
    fun callersShareADownloadAndOneMayGiveUp() = runBlocking {
        val game = game(bundle)
        val store = store()
        val started = Semaphore(0)
        val release = Semaphore(0)
        server.on(edge) { _, client ->
            client.head("200 OK", mapOf("Content-Length" to "${bundle.size}"))
            client.write(bundle.copyOf(8))
            started.release()
            release.tryAcquire(8, TimeUnit.SECONDS)
            client.write(bundle.copyOfRange(8, bundle.size))
        }
        val first = async { store.bundle(game) }
        eventually { started.tryAcquire() }
        val fractions = CopyOnWriteArrayList<Double>()
        val second = async { store.bundle(game) { fractions += it } }
        eventually { fractions.isNotEmpty() }
        first.cancel()
        assertFailsWith<CancellationException> { first.await() }
        release.release()
        assertContentEquals(bundle, second.await())
        assertEquals(1, bundleRequests.size)
        assertEquals(fractions.sorted(), fractions)
        assertEquals(8.0 / bundle.size, fractions.first(), 0.001)
    }

    @Test
    fun theLastCallerStopsTheDownload() = runBlocking {
        val store = store()
        val game = game(bundle)
        val started = Semaphore(0)
        val ended = Semaphore(0)
        server.on(edge) { _, client ->
            client.head("200 OK", emptyMap())
            started.release()
            while (client.write(byteArrayOf(0x20))) Thread.sleep(10)
            ended.release()
        }
        val only = async { store.bundle(game) }
        eventually { started.tryAcquire() }
        only.cancel()
        assertFailsWith<CancellationException> { only.await() }
        eventually("the end of the connection") { ended.tryAcquire() }
        // The site is not tried for somebody who left.
        assertEquals(1, bundleRequests.size)

        server.on(edge) { _, client -> client.ok(bundle) }
        assertContentEquals(bundle, store.bundle(game))
    }

    // Disk

    @Test
    fun damagedFileIsFetchedAgain() = runBlocking {
        val game = game(bundle)
        server.on(edge) { _, client -> client.ok(bundle) }
        store().bundle(game)
        requireNotNull(directory.listFiles()).single().writeText("damaged")
        assertContentEquals(bundle, store().bundle(game))
        assertEquals(2, bundleRequests.size)
    }

    @Test
    fun leastRecentlyPlayedGoesFirst() = runBlocking {
        val clock = AtomicLong()
        val store = store(capacity = 250) { clock.addAndGet(10_000) }
        val bundles = List(3) { number -> ByteArray(100) { number.toByte() } }
        val games = bundles.map { game(it) }
        store.store(bundles[0], games[0])
        store.store(bundles[1], games[1])
        store.bundle(games[0])
        store.store(bundles[2], games[2])
        assertEquals(listOf(true, false, true), games.map { store.contains(it) })

        // A bundle larger than the whole store still stays for the run that asked for it.
        val large = ByteArray(400) { 9 }
        store.store(large, game(large))
        assertEquals(400, store.usage())
        store.clear()
        assertEquals(0, store.usage())
    }

    @Test
    fun aWrongDigestNeverNamesAFile() = runBlocking {
        val outside = root.with("outside.bundle", bundle)
        val store = store()
        for (digest in listOf("../outside", "", "A".repeat(64), "a".repeat(63))) {
            val game = PlayGame(id = "moss", sha256 = digest, title = "Moss")
            assertPlayError("wrong_release", digest) { store.bundle(game) }
            assertFalse(store.contains(game))
            store.prefetch(game)
        }
        assertTrue(server.requests.isEmpty())
        assertTrue(outside.exists())
    }

    @Test
    fun aHalfWrittenFileIsClearedAway() = runBlocking {
        directory.mkdirs()
        directory.with(".${UUID.randomUUID()}.draft", ByteArray(100))
        store().store(bundle, game(bundle))
        assertEquals(listOf(SHA256Digest.hex(bundle) + ".bundle"), directory.list()?.toList())
    }

    @Test
    fun storedBundleMustMatchItsDigest() = runBlocking {
        assertPlayError("wrong_release") { store().store("other".encodeToByteArray(), game(bundle)) }
        assertPlayError("too_large") { store().store(ByteArray(SIZE_LIMIT.toInt() + 1), PlayGame(id = "moss", title = "")) }
        Unit
    }

    @Test
    fun gameWithoutDigestStaysOffTheDisk() = runBlocking {
        val store = store()
        val link = PlayGame(id = "link_1", title = "Draft", isPreview = true)
        store.store(bundle, link)
        assertContentEquals(bundle, store.bundle(link))
        assertTrue(server.requests.isEmpty())

        server.on(site) { _, client -> client.ok(bundle) }
        repeat(2) { store.bundle(PlayGame(id = "moss", title = "Moss")) }
        assertEquals(listOf(site, site), server.requests.map { it.target }, "Without a digest a description proves nothing")
        assertEquals(0, store.usage())
    }

    @Test
    fun prefetchFillsTheStoreAndHidesFailures() = runBlocking {
        val store = store()
        val game = game(bundle)
        store.prefetch(game)
        assertFalse(store.contains(game))
        server.on(site) { _, client -> client.ok(bundle) }
        store.prefetch(game)
        assertTrue(store.contains(game))
    }

    /** Whatever goes wrong comes as one of the codes that screens know. */
    @Test
    fun everyFailureIsAPlayError() = runBlocking {
        root.with("file")
        val blocked = store(folder = File(root, "file/Games"))
        server.on(edge) { _, client -> client.ok(bundle) }
        // The disk refuses, and the game runs anyway.
        assertContentEquals(bundle, blocked.bundle(game(bundle)))
        assertFailsWith<PlayError> { blocked.store(bundle, game(bundle)) }
        Unit
    }

    private companion object {
        const val SIZE_LIMIT = 1L shl 20
    }
}

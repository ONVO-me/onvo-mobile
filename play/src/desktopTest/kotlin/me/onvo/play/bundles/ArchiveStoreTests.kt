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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import me.onvo.play.contract.PlayGame
import me.onvo.play.crypto.SHA256Digest

/** Games that come as a description and an archive on the CDN. */
class ArchiveStoreTests {
    private val server = HTTPFixture()
    private val folder = Files.createTempDirectory("onvo-archives").toFile()
    private val directory = File(folder, "Games")
    private val clock = AtomicLong()

    @AfterTest
    fun cleanUp() {
        server.close()
        folder.deleteRecursively()
    }

    private fun limits(ahead: Long = 20L shl 20) =
        GameDownload.Limits(ahead = ahead, rules = BundleDownload.Rules(pauses = listOf(10.milliseconds, 10.milliseconds)))

    private fun store(
        capacity: Long = 1L shl 30,
        limits: GameDownload.Limits = limits(),
        free: Long? = null,
        mayPrefetch: () -> Boolean = { true },
    ) = BundleStore(
        server.url,
        GameShelf(directory, capacity, now = { clock.addAndGet(10_000) }, freeBytes = { free }),
        limits,
        mayPrefetch,
    )

    /** A game and everything a server has about it. */
    private class Sample(
        val game: PlayGame,
        val archive: GameArchive,
        val zip: ByteArray,
        val files: List<Pair<String, ByteArray>>,
    ) {
        val cdn get() = "/cdn/${game.id}.zip"
        val folderName get() = "${game.sha256}.game"
    }

    private fun sample(
        id: String = "moss",
        text: String = "one",
        size: Int = 100,
    ): Sample {
        val files = listOf("index.html" to "<p>$text</p>".encodeToByteArray(), "a/b.bin" to ByteArray(size) { it.toByte() })
        val sources = files.mapIndexed { index, (path, data) -> PackedGame.Source(path, folder.with("source$index", data)) }
        val zip = File(folder, "game.zip")
        val packed = PackedGame.pack(sources, zip, SHA256Digest.hex(id.encodeToByteArray()), ByteArray(16) { it.toByte() })
        val archive = GameArchive("${server.url}/cdn/$id.zip", "f", packed.size, packed.sha256, packed.key, packed.files)
        val game = PlayGame(id = id, version = 3, sha256 = archive.digest, pageURL = "${server.url}/edge/$id", title = id)
        return Sample(game, archive, zip.readBytes(), files)
    }

    private fun publish(
        sample: Sample,
        place: String = "/edge/${sample.game.id}/game.json",
    ) {
        server.on(place) { _, client -> client.ok(sample.archive.canonicalJSON.encodeToByteArray()) }
        server.on(sample.cdn) { _, client -> client.ok(sample.zip) }
    }

    private fun assertHas(
        content: GameContent?,
        sample: Sample,
    ) {
        val files = assertIs<GameContent.Files>(content).files
        for ((path, data) in sample.files) {
            val answer = assertNotNull(files.answer(InstalledGame.folder + path), path)
            assertContentEquals(data, answer.open().use { it.readBytes() }, path)
        }
    }

    private fun names() = directory.list()?.sorted().orEmpty()

    private fun serveHalf(
        client: HTTPFixture.Client,
        zip: ByteArray,
    ) {
        client.head("200 OK", mapOf("Content-Length" to "${zip.size}"))
        client.write(zip.copyOf(zip.size / 2))
    }

    // Finding it

    @Test
    fun aGameFromTheEdge() = runBlocking {
        val sample = sample()
        val store = store()
        publish(sample)
        store.content(sample.game).use { assertHas(it, sample) }
        assertEquals(listOf("/edge/moss/game.json", sample.cdn), server.targets)
        assertEquals("/edge/moss/game.json?digest=${sample.game.sha256}", server.requests.first().target)
        for (header in listOf("cookie:", "authorization:", "referer:")) assertFalse(header in server.requests[1].headers)

        // Another start of the app finds it on the disk.
        store().content(sample.game).use { assertHas(it, sample) }
        assertEquals(2, server.requests.size)
        assertTrue(store.contains(sample.game))
        assertEquals(listOf(sample.folderName), names())
        assertFalse(sample.archive.key in File(directory, "${sample.folderName}/list").readText())
    }

    @Test
    fun theSiteAnswersWhenTheEdgeCannot() = runBlocking {
        val sample = sample()
        publish(sample, "/game/moss/game.json")
        for (status in listOf("404 Not Found", "503 Service Unavailable")) {
            server.on("/edge/moss/game.json") { _, client -> client.fail(status) }
            val store = store()
            store.content(sample.game).use { assertHas(it, sample) }
            store.clear()
            assertEquals(emptyList(), names())
        }
        // A place that is down is not asked a second question.
        assertEquals(1, server.targets.count { it == "/edge/moss/game.txt" })
    }

    /** The release decides, not the server: an old page beside a new site, and the other way round. */
    @Test
    fun bothKindsOfGamesFromMixedServers() = runBlocking {
        val sample = sample()
        val bundle = "var OnvoGame = {}".encodeToByteArray()
        publish(sample, "/game/moss/game.json")
        server.on("/edge/moss/game.txt") { _, client -> client.ok("var OnvoGame = { old: 1 }".encodeToByteArray()) }
        store().content(sample.game).use { assertHas(it, sample) }

        server.on("/edge/moss/game.json") { _, client -> client.ok(sample.archive.canonicalJSON.encodeToByteArray()) }
        server.on("/game/moss/game.js") { _, client -> client.ok(bundle) }
        val old = store().content(sample.game.copy(sha256 = SHA256Digest.hex(bundle)))
        assertContentEquals(bundle, assertIs<GameContent.Bundle>(old).data)
    }

    @Test
    fun aDescriptionFromTheAPI() = runBlocking {
        val sample = sample()
        val store = store()
        publish(sample, "/nowhere")
        val private = sample.game.copy(isPreview = true)
        store.content(sample.archive, private).use { assertHas(it, sample) }
        assertNotNull(store.stored(private)).use { assertHas(it, sample) }
        assertEquals(listOf(sample.cdn), server.targets)
        assertPlayError("wrong_release") { store.content(sample.archive, private.copy(sha256 = SHA256Digest.hex(ByteArray(0)))) }
        Unit
    }

    // One game

    @Test
    fun oneGameCanBeMeasuredAndRemoved() = runBlocking {
        val moss = sample()
        val fern = sample("fern", text = "two", size = 5000)
        val store = store()
        publish(moss)
        publish(fern)
        assertNull(store.size(moss.game))
        store.content(fern.game).close()
        val running = store.content(moss.game)
        val size = assertNotNull(store.size(moss.game))
        assertTrue(size > moss.files.sumOf { it.second.size })
        assertEquals(store.usage(), size + (store.size(fern.game) ?: 0))

        assertFalse(store.remove(moss.game), "Its files are in use")
        assertHas(running, moss)
        running.close()
        assertTrue(store.remove(moss.game))
        assertTrue(store.remove(moss.game), "There is nothing left to remove")
        assertNull(store.size(moss.game))
        assertEquals(store.size(fern.game), store.usage())

        // It comes back like any other game.
        store.content(moss.game).use { assertHas(it, moss) }
    }

    @Test
    fun aGameOnItsWayIsNotRemoved() = runBlocking {
        val sample = sample()
        val asked = Semaphore(0)
        val answer = Semaphore(0)
        publish(sample)
        server.on(sample.cdn) { _, client ->
            asked.release()
            answer.tryAcquire(8, TimeUnit.SECONDS)
            client.ok(sample.zip)
        }
        val store = store()
        val play = async { store.content(sample.game) }
        eventually { asked.tryAcquire() }
        assertFalse(store.remove(sample.game))
        answer.release()
        play.await().use { assertHas(it, sample) }
    }

    // Refusing it

    @Test
    fun onlyTheCDNHoldsArchives() {
        val live = "https://onvo.me"
        val local = "http://127.0.0.1:41805"
        for (url in listOf(
            "https://cdn.onvo.me/a",
            "https://cdn.oblien.com/a?b",
            "https://eu.cdn.oblien.com/a",
            "https://CDN.oblien.com/a",
        )) {
            assertTrue(BundleSource.isArchiveHost(url, live), url)
            assertTrue(BundleSource.isArchiveHost(url, local), url)
        }
        val refused =
            listOf(
                "http://cdn.onvo.me/a",
                "https://cdn.onvo.me:8443/a",
                "https://u@cdn.onvo.me/a",
                "https://cdn.onvo.me.evil.example/a",
                "https://evilcdn.oblien.com/a",
                "https://onvo.me/a",
                "file:///etc/passwd",
                "http://127.0.0.1:41805/a",
                "https://evil.example\\@cdn.onvo.me/a",
                "https://evil.example#@cdn.onvo.me/a",
                "https://evil.example/@cdn.onvo.me",
            )
        for (url in refused) assertFalse(BundleSource.isArchiveHost(url, live), url)
        assertTrue(BundleSource.isArchiveHost("http://127.0.0.1:41805/a", local))
        assertFalse(BundleSource.isArchiveHost("http://127.0.0.1:80/a", local))
    }

    @Test
    fun brokenArchivesLeaveNothing() = runBlocking {
        val sample = sample(size = 300_000)
        val store = store()
        publish(sample)
        val answers =
            listOf<Triple<String, String, (HTTPFixture.Request, HTTPFixture.Client) -> Unit>>(
                Triple("other bytes", "wrong_release") { _, client -> client.ok(ByteArray(sample.zip.size)) },
                Triple("too short", "wrong_release") { _, client -> client.ok(sample.zip.copyOf(sample.zip.size - 1)) },
                Triple("too long", "too_large") { _, client ->
                    client.head("200 OK", emptyMap())
                    client.write(sample.zip + ByteArray(100))
                },
                Triple("gone", "missing") { _, client -> client.fail("404 Not Found") },
                Triple(
                    "elsewhere",
                    "missing",
                ) { _, client -> client.head("302 Found", mapOf("Location" to "/x", "Content-Length" to "0")) },
            )
        for ((name, code, answer) in answers) {
            server.on(sample.cdn, answer)
            assertPlayError(code, name) { store.content(sample.game) }
            assertEquals(emptyList(), names(), name)
        }
        // The release was found, so the site has nothing to add.
        assertFalse(server.targets.any { it.startsWith("/game/") })
    }

    /** Every part matches its digest, and still the content was made up. */
    @Test
    fun aDescriptionThatDoesNotFitItsArchive() = runBlocking {
        val good = sample()
        val archive = good.archive
        val files = listOf(GameArchive.File("index.html", archive.plainBytes - 1), GameArchive.File("../a", 1))
        val bad =
            listOf(
                archive.copy(key = "1".repeat(64)),
                archive.copy(files = files),
                archive.copy(url = "https://example.com/game.zip"),
                archive.copy(size = Long.MAX_VALUE),
            )
        server.on(good.cdn) { _, client -> client.ok(good.zip) }
        for (description in bad) {
            server.on("/edge/moss/game.json") { _, client -> client.ok(description.canonicalJSON.encodeToByteArray()) }
            assertPlayError("wrong_release", "$description") { store().content(good.game.copy(sha256 = description.digest)) }
        }
        for (text in listOf("{}", "[]", "", "{\"url\":1}", archive.canonicalJSON.replace("\"size\":", "\"size\":1e99,\"x\":"))) {
            server.on("/edge/moss/game.json") { _, client -> client.ok(text.encodeToByteArray()) }
            val digest = SHA256Digest.hex(text.encodeToByteArray())
            assertPlayError("missing", text) { store().content(good.game.copy(sha256 = digest)) }
        }
        assertEquals(emptyList(), names())
    }

    // Disk

    @Test
    fun damagedGamesAreFetchedAgain() = runBlocking {
        val sample = sample()
        publish(sample)
        val damages = listOf("content" to "x", "list" to "[]", "list" to "{", "seal" to "", "content" to null, "seal" to null)
        for ((part, damage) in damages) {
            store().content(sample.game).close()
            val file = File(directory, "${sample.folderName}/$part")
            if (damage != null) file.writeText(damage) else file.delete()
            val before = server.requests.size
            store().content(sample.game).use { assertHas(it, sample) }
            assertEquals(before + 2, server.requests.size, part)
        }
    }

    @Test
    fun aRunningGameIsNeverRemoved() = runBlocking {
        val store = store(capacity = 1500)
        val samples = listOf("a", "b", "c").map { sample(it, text = it, size = 600) }
        samples.forEach(::publish)

        val running = store.content(samples[0].game)
        store.content(samples[1].game).close()
        store.content(samples[2].game).close()
        assertEquals(listOf(true, false, true), samples.map { store.contains(it.game) }, "b was played after a, but a runs")
        store.clear()
        assertHas(running, samples[0])
        assertEquals(listOf(samples[0].folderName), names())

        running.close()
        store.clear()
        assertEquals(emptyList(), names())
    }

    @Test
    fun aFullPhoneIsSaidBeforeTheDownload() = runBlocking {
        val sample = sample()
        publish(sample)
        assertPlayError("storage_full") { store(free = 50L shl 20).content(sample.game) }
        assertFalse(sample.cdn in server.targets)
        // Zero means that the system does not know.
        store(free = 0).content(sample.game).use { assertHas(it, sample) }
    }

    @Test
    fun oldGamesMakeRoomForANewOne() = runBlocking {
        val old = sample("old")
        val new = sample("new")
        publish(old)
        publish(new)
        store().content(old.game).close()
        val needed = new.archive.size + new.archive.plainBytes + (50L shl 20)
        // Even without the old game there would not be enough, so it does not have to go.
        assertPlayError("storage_full") { store(free = needed - 10_000).content(new.game) }
        store(free = needed - 1).prefetch(new.game)
        assertEquals(listOf(old.folderName), names(), "Nobody has asked for the new one yet")

        store(free = needed - 1).content(new.game).use { assertHas(it, new) }
        assertEquals(listOf(new.folderName), names())
    }

    @Test
    fun whatAnEndedAppLeftIsClearedAway() = runBlocking {
        val draft = File(directory, ".${UUID.randomUUID()}.draft").apply { mkdirs() }
        draft.with("archive", ByteArray(10))
        val sample = sample()
        publish(sample)
        store().content(sample.game).close()
        assertEquals(listOf(sample.folderName), names())
    }

    // Waiting for it

    @Test
    fun progressCoversDownloadAndUnpacking() = runBlocking {
        val sample = sample(size = 1 shl 20)
        publish(sample)
        val half = Semaphore(0)
        server.on(sample.cdn) { _, client ->
            serveHalf(client, sample.zip)
            half.tryAcquire(8, TimeUnit.SECONDS)
            client.write(sample.zip.copyOfRange(sample.zip.size / 2, sample.zip.size))
        }
        val fractions = CopyOnWriteArrayList<Double>()
        val play = async { store().content(sample.game) { fractions += it } }
        eventually { fractions.isNotEmpty() && fractions.last() > 0.45 }
        assertEquals(0.475, fractions.last(), 0.03)
        half.release()
        play.await().close()
        assertEquals(fractions.sorted(), fractions)
        assertTrue(fractions.all { it in 0.0..1.0 })
        assertEquals(1.0, fractions.last(), 0.02)
    }

    @Test
    fun givingUpStopsTheDownloadAndCleansUp() = runBlocking {
        val sample = sample(size = 1 shl 20)
        publish(sample)
        val started = Semaphore(0)
        val ended = Semaphore(0)
        server.on(sample.cdn) { _, client ->
            client.head("200 OK", mapOf("Content-Length" to "${sample.zip.size}"))
            started.release()
            for (byte in sample.zip) {
                if (!client.write(byteArrayOf(byte))) break
                Thread.sleep(1)
            }
            ended.release()
        }
        val play = async { store().content(sample.game) }
        eventually { started.tryAcquire() }
        play.cancel()
        assertFailsWith<CancellationException> { play.await() }
        eventually("the end of the connection") { ended.tryAcquire() }
        eventually("an empty folder") { names().isEmpty() }
    }

    /** The person looks at another app, and the system ends the connection. */
    @Test
    fun aCutDownloadGoesOnWhereItStopped() = runBlocking {
        val sample = sample(size = 1 shl 20)
        val zip = sample.zip
        val half = zip.size / 2
        publish(sample)
        server.on(sample.cdn) { request, client ->
            if ("range: bytes=$half-\r\n" in request.headers) {
                val place = "bytes $half-${zip.size - 1}/${zip.size}"
                client.head("206 Partial Content", mapOf("Content-Length" to "${zip.size - half}", "Content-Range" to place))
                client.write(zip.copyOfRange(half, zip.size))
            } else {
                serveHalf(client, zip)
            }
        }
        val fractions = CopyOnWriteArrayList<Double>()
        store().content(sample.game) { fractions += it }.use { assertHas(it, sample) }
        assertEquals(2, server.targets.count { it == sample.cdn })
        assertEquals(fractions.sorted(), fractions)
    }

    @Test
    fun aCutDownloadThatCannotGoOnFails() = runBlocking {
        val sample = sample(size = 1 shl 20)
        publish(sample)
        // This server knows no ranges and starts over.
        server.on(sample.cdn) { _, client -> serveHalf(client, sample.zip) }
        assertPlayError("unavailable") { store().content(sample.game) }
        assertEquals(2, server.targets.count { it == sample.cdn })
        // This one never sends anything more. It is asked again after each pause.
        server.on(sample.cdn) { request, client -> if ("range:" !in request.headers) serveHalf(client, sample.zip) }
        assertPlayError("offline") { store().content(sample.game) }
        assertEquals(2 + 1 + 3, server.targets.count { it == sample.cdn })
        assertEquals(emptyList(), names())
    }

    /** Both get the same open files. Otherwise the game would count as closed with the first of them. */
    @Test
    fun twoStartsOfOneStoredGameShareIt() = runBlocking {
        val sample = sample(size = 3 shl 20)
        publish(sample)
        store().content(sample.game).close()
        val store = store()
        val starts = List(2) { async { assertIs<GameContent.Files>(store.content(sample.game)).files } }.map { it.await() }
        assertTrue(starts[0].isSameAs(starts[1]))
        starts[0].close()
        store.clear()
        assertEquals(listOf(sample.folderName), names(), "The other one still runs")
        assertHas(GameContent.Files(starts[1]), sample)
        assertEquals(2, server.requests.size)
        starts[1].close()
        store.clear()
        assertEquals(emptyList(), names())
    }

    @Test
    fun twoStartsOfADamagedGameFetchItOnce() = runBlocking {
        val sample = sample(size = 3 shl 20)
        publish(sample)
        store().content(sample.game).close()
        File(directory, "${sample.folderName}/seal").writeText("x")
        val store = store()
        List(2) { async { store.content(sample.game) } }.forEach { start -> start.await().use { assertHas(it, sample) } }
        assertEquals(4, server.requests.size)
        assertEquals(listOf(sample.folderName), names())
    }

    /** Players come and go in any order, and nothing stays open or gets lost. */
    @Test
    fun manyStartsAndStops() = runBlocking {
        val sample = sample(size = 200_000)
        publish(sample)
        val store = store()
        val starts =
            List(60) { number ->
                async(kotlinx.coroutines.Dispatchers.Default) {
                    delay(number % 7L)
                    val content = store.content(sample.game)
                    delay(number % 3L)
                    content.use { assertHas(it, sample) }
                }
            }
        starts.forEachIndexed { index, start -> if (index % 4 == 0) start.cancel() }
        starts.forEachIndexed { index, start -> if (index % 4 != 0) start.await() else start.join() }
        eventually("a store without running games") {
            store.clear()
            names().isEmpty()
        }
    }

    // Ahead of time

    @Test
    fun onlySmallGamesAreLoadedAhead() = runBlocking {
        val sample = sample(size = 5000)
        publish(sample)
        store(limits = limits(ahead = 5000)).prefetch(sample.game)
        assertFalse(sample.cdn in server.targets)
        store(limits = limits(ahead = 10_000)).prefetch(sample.game)
        assertTrue(sample.cdn in server.targets)
        assertEquals(listOf(sample.folderName), names())
    }

    @Test
    fun nothingIsLoadedAheadWhereItCosts() = runBlocking {
        val sample = sample(size = 1 shl 20)
        publish(sample)
        store(mayPrefetch = { false }).prefetch(sample.game)
        assertTrue(server.requests.isEmpty())
        // The phone leaves the Wi-Fi halfway.
        store(mayPrefetch = { sample.cdn !in server.targets }).prefetch(sample.game)
        assertTrue(sample.cdn in server.targets)
        assertEquals(emptyList(), names())
    }

    /** The person taps Play while the app is still finding out how large the game is. */
    @Test
    fun aPlayerIsNotBoundByTheRulesForPrefetching() = runBlocking {
        val sample = sample(size = 5000)
        val store = store(limits = limits(ahead = 5000))
        publish(sample)
        val asked = Semaphore(0)
        val answer = Semaphore(0)
        server.on("/edge/moss/game.json") { _, client ->
            asked.release()
            answer.tryAcquire(8, TimeUnit.SECONDS)
            client.ok(sample.archive.canonicalJSON.encodeToByteArray())
        }
        val ahead = async { store.prefetch(sample.game) }
        eventually { asked.tryAcquire() }
        val play = async { store.content(sample.game) }
        // Whether it joins in time or comes late, it must get the game.
        delay(50)
        answer.release(2)
        play.await().use { assertHas(it, sample) }
        ahead.await()
    }

    @Test
    fun aDownloadAheadStandsBackForAPlayer() = runBlocking {
        val later = sample("later", size = 1 shl 20)
        val now = sample("now", size = 1000)
        publish(later)
        publish(now)
        val halfway = Semaphore(0)
        val goOn = Semaphore(0)
        server.on(later.cdn) { _, client ->
            serveHalf(client, later.zip)
            halfway.release()
            goOn.tryAcquire(8, TimeUnit.SECONDS)
            client.write(later.zip.copyOfRange(later.zip.size / 2, later.zip.size))
        }
        val finish = Semaphore(0)
        server.on(now.cdn) { _, client ->
            finish.tryAcquire(8, TimeUnit.SECONDS)
            client.ok(now.zip)
        }
        val store = store()
        val ahead = async { store.prefetch(later.game) }
        eventually { halfway.tryAcquire() }
        val play = async { store.content(now.game) }
        eventually { now.cdn in server.targets }
        goOn.release()
        delay(300)
        assertFalse(store.contains(later.game), "It waits while somebody wants to play")
        finish.release()
        play.await().use { assertHas(it, now) }
        ahead.await()
        assertTrue(store.contains(later.game))
    }
}

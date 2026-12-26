package me.onvo.play.storage

import java.io.File
import java.nio.file.Files
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import me.onvo.play.bundles.assertPlayError
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.PlayGame
import me.onvo.play.contract.StoredDocument
import me.onvo.play.json.RawJSON
import me.onvo.play.network.DocumentRules

class DeviceStoresTests {
    private val root = Files.createTempDirectory("onvo-saves").toFile()
    private val directory = File(root, "Saves")
    private val bucket = "guest:moss"

    @AfterTest
    fun removeFolder() {
        root.deleteRecursively()
    }

    private fun documents(name: String = bucket) = DeviceDocuments(directory, name, now = { 1_700_000_000_250 })

    private fun json(text: String) = RawJSON.trusted(text)

    private fun files() = directory.listFiles().orEmpty().toList()

    @Test
    fun revisionsProtectADocument() = runBlocking {
        val store = documents()
        assertNull(store.get("map"))
        val first = store.set("map", json("""{"b":1.50,"a":[null,"é"]}"""), revision = null)
        assertEquals("2023-11-14T22:13:20.250Z", first.updatedAt)
        DocumentRules.checkRevision(first.revision)
        assertPlayError("conflict") { store.set("map", json("1"), revision = null) }
        assertPlayError("conflict") { store.delete("map", UUID.randomUUID().toString()) }
        assertPlayError("conflict") { store.set("new", json("1"), first.revision) }

        // Another instance sees what the first one wrote, as after a restart.
        val restarted = documents()
        val read = restarted.get("map")
        assertEquals(StoredDocument(first, json("""{"b":1.5,"a":[null,"é"]}""")), read)
        assertEquals(first.bytes, read?.value?.byteCount)

        val second = restarted.set("map", RawJSON.Null, first.revision)
        assertEquals(RawJSON.Null, store.get("map")?.value)
        store.delete("map", second.revision)
        assertEquals(emptyList(), restarted.list())
        assertPlayError("conflict") { store.delete("map", second.revision) }
        Unit
    }

    @Test
    fun namesAndValuesAreChecked() = runBlocking {
        val store = documents()
        for (key in listOf("", "-a", ".a", "a/b", "a b", "é", "a\n", "a".repeat(65))) {
            assertPlayError("validation_failed", key) { store.get(key) }
        }
        for (revision in listOf("", "x", "ABCDEF01-0000-0000-0000-000000000000", "abcdef01-0000-0000-0000-00000000000")) {
            assertPlayError("validation_failed", revision) { store.set("a", RawJSON.Null, revision) }
        }

        fun nested(
            depth: Int,
            core: String,
        ) = json("[".repeat(depth) + core + "]".repeat(depth))

        fun long(count: Int) = json("\"" + "a".repeat(count) + "\"")
        store.set("deep", nested(32, "1"), revision = null)
        store.set("deeper", nested(33, ""), revision = null)
        val longest = DocumentRules.maxDocumentBytes - 2 // the quotes count
        store.set("long", long(longest), revision = null)
        for (bad in listOf(
            nested(33, "1"),
            nested(34, ""),
            nested(100_000, ""),
            long(longest + 1),
            json("1e999"),
            json("{"),
            json(""),
        )) {
            assertPlayError("validation_failed", bad.text.take(40)) { store.set("bad", bad, revision = null) }
        }
    }

    @Test
    fun quotas() = runBlocking {
        val many = documents("many")
        for (index in 0 until 64) many.set("k$index", RawJSON.Null, revision = null)
        assertPlayError("quota_exceeded") { many.set("one-more", RawJSON.Null, revision = null) }
        val keys = many.list().map { it.key }
        assertEquals(keys.sorted(), keys)

        val large = documents("large")
        val full = json("\"" + "a".repeat(32766) + "\"")
        val last = List(8) { large.set("k$it", full, revision = null) }.last()
        assertPlayError("quota_exceeded") { large.set("more", RawJSON.Null, revision = null) }
        // Replacing a document only counts the difference.
        large.set("k7", full, last.revision)
        Unit
    }

    @Test
    fun concurrentWritersNeverLoseADocument() = runBlocking {
        val stores = List(4) { documents() }
        val start = stores[0].set("shared", json("0"), revision = null)
        val wins =
            List(40) { index ->
                async(Dispatchers.Default) {
                    stores[index % 4].set("k$index", RawJSON.of(index), revision = null)
                    try {
                        stores[index % 4].set("shared", RawJSON.of(1), start.revision)
                        true
                    } catch (_: PlayError) {
                        false
                    }
                }
            }.awaitAll()
        assertEquals(1, wins.count { it })
        assertEquals(41, documents().list().size)
        assertEquals(1, files().size, "No drafts stay behind")
    }

    @Test
    fun damagedFileIsSetAside() = runBlocking {
        val store = documents()
        store.set("a", json("1"), revision = null)
        val file = files().single()
        file.writeBytes(file.readBytes().dropLast(3).toByteArray())
        assertEquals(emptyList(), store.list())
        store.set("a", json("2"), revision = null)
        assertEquals(listOf("damaged", "documents"), files().map { it.extension }.sorted())
    }

    @Test
    fun aDamagedValueNeverReachesTheGame() = runBlocking {
        val store = documents()
        store.set("good", json("1"), revision = null)
        val meta = store.set("bad", json("""{"a":2}"""), revision = null)
        val file = files().single()
        file.writeText(file.readText().replace("""\":2}""", """\":2]"""))
        assertPlayError("storage_unavailable") { store.get("bad") }
        assertEquals(json("1"), store.get("good")?.value)
        store.set("bad", json("3"), meta.revision)
        assertEquals(json("3"), store.get("bad")?.value)
    }

    @Test
    fun unreadableStorageIsNotMistakenForAnEmptyOne() = runBlocking {
        // A folder in place of the file cannot be read, like a file before the first unlock.
        DocumentFile(directory, bucket).file.mkdirs()
        assertPlayError("storage_unavailable") { documents().list() }
        assertPlayError("storage_unavailable") { documents().set("a", RawJSON.Null, revision = null) }
        Unit
    }

    @Test
    fun aDiskThatRefusesIsNamed() = runBlocking {
        File(root, "file").writeText("")
        val blocked = DeviceDocuments(File(root, "file/Saves"), bucket)
        assertPlayError("storage_unavailable") { blocked.set("a", RawJSON.Null, revision = null) }
        // A solo save that can not be written does not stop the game.
        DeviceSoloSave(File(root, "file/Saves"), bucket).store(json("1"))
    }

    @Test
    fun bucketsAreSeparateAndMayHaveAnyName() = runBlocking {
        for (name in listOf("a", "A", "../../a", "", "\uD83D\uDCBE/\u0000", "x".repeat(5000))) {
            assertEquals(emptyList(), documents(name).list(), name)
            documents(name).set("k", RawJSON.Null, revision = null)
        }
        assertEquals(6, files().size)
    }

    /** People who share a phone, guests and private builds never see each other's progress. */
    @Test
    fun everyPlayerAndEveryBuildHasItsOwnSaves() = runBlocking {
        val stores = DeviceStores(directory)
        val game = PlayGame(id = "moss", title = "Moss", version = 3)
        val players =
            listOf(
                game to "1",
                game to "2",
                game to null,
                game.copy(id = "fern") to "1",
                game.copy(isPreview = true) to "1",
                game.copy(isPreview = true, version = 4) to "1",
            )
        players.forEachIndexed { index, (game, account) ->
            assertNull(stores.soloSave(game, account).load())
            assertNull(stores.documents(game, account).get("a"))
            stores.soloSave(game, account).store(RawJSON.of(index))
            stores.documents(game, account).set("a", RawJSON.of(index), revision = null)
        }
        players.forEachIndexed { index, (game, account) ->
            assertEquals(RawJSON.of(index), stores.soloSave(game.copy(title = "Other"), account).load())
            assertEquals(RawJSON.of(index), stores.documents(game, account).get("a")?.value)
        }
    }

    @Test
    fun soloSave() = runBlocking {
        val save = DeviceSoloSave(directory, "moss")
        assertNull(save.load())
        save.store(json("""{"level":2}"""))
        assertEquals(json("""{"level":2}"""), DeviceSoloSave(directory, "moss").load())
        assertNull(DeviceSoloSave(directory, "moss:preview").load())
        val deep = json("[".repeat(500) + "]".repeat(500))
        save.store(deep)
        assertEquals(deep, assertNotNull(save.load()))
        files().single().writeText("""{"level":""")
        assertNull(save.load())
        save.clear()
        assertEquals(emptyList(), files())
    }
}

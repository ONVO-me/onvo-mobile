package me.onvo.play.bundles

import java.io.File
import java.nio.file.Files
import kotlin.experimental.xor
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import me.onvo.play.contract.PlayError
import me.onvo.play.crypto.AES256
import me.onvo.play.crypto.HMACSHA1
import me.onvo.play.crypto.PBKDF2
import me.onvo.play.crypto.SHA256Digest
import me.onvo.play.crypto.SHA256Hasher
import me.onvo.play.storage.ReadableFile
import me.onvo.play.storage.WritableFile

class ArchiveTests {
    private val folder = Files.createTempDirectory("onvo-archive").toFile()
    private val vector = ArchiveVector()

    @AfterTest
    fun removeFolder() {
        folder.deleteRecursively()
    }

    private fun unpack(
        zip: ByteArray,
        key: String = vector.archive.key,
        plainBytes: Long = vector.plain.size.toLong(),
    ): ByteArray {
        val output = File(folder, "content")
        val digest = SHA256Hasher()
        ReadableFile(folder.with("game.zip", zip)).use { archive ->
            WritableFile(output).use { ArchiveFile.unpack(archive, key, plainBytes, it, digest) }
        }
        return output.readBytes().also { assertEquals(SHA256Digest.hex(it), digest.finalize()) }
    }

    private fun locate(zip: ByteArray) = ArchiveFormat.locateData(
        { start, count -> zip.copyOfRange(start.toInt(), start.toInt() + count) },
        zip.size.toLong(),
        vector.plain.size.toLong(),
    )

    // Building blocks

    /** FIPS 197 appendix C.3, RFC 2202 test 2, and RFC 6070 tests 2 and 5. */
    @Test
    fun publishedVectors() {
        val block = ByteArray(16) { (it * 0x11).toByte() }
        val encrypted = ByteArray(32)
        AES256(ByteArray(32) { it.toByte() }).encrypt(block + block, encrypted)
        assertEquals("8ea2b7ca516745bfeafc49904b496089".repeat(2), SHA256Digest.hexEncoding(encrypted))

        val code = HMACSHA1("Jefe".encodeToByteArray())
        code.update("what do ya want ".encodeToByteArray())
        code.update("for nothing?".encodeToByteArray())
        assertEquals("effcdf6ae5eb2fa2d27416d5f184df9c259a7c79", SHA256Digest.hexEncoding(code.finalize()))

        val short = PBKDF2.key("password".encodeToByteArray(), "salt".encodeToByteArray(), 2, 20)
        assertEquals("ea6c014dc72d6f8ccd1ed92ace1d41f0d8de8957", SHA256Digest.hexEncoding(short))
        val long =
            PBKDF2.key("passwordPASSWORDpassword".encodeToByteArray(), "saltSALTsaltSALTsaltSALTsaltSALTsalt".encodeToByteArray(), 4096, 25)
        assertEquals("3d2eec4fe41c849b80c8d83662c0e44a8b291a964cf2f07038", SHA256Digest.hexEncoding(long))

        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", SHA256Digest.hex(ByteArray(0)))
        assertEquals("cdc76e5c9914fb9281a1c7e284d73e67f1809a48a497200e046d39ccc7112cd0", SHA256Digest.hex(ByteArray(1_000_000) { 0x61 }))
    }

    // Reading

    @Test
    fun readsWhatTheWebPacked() = assertContentEquals(vector.plain, unpack(vector.zip))

    @Test
    fun wrongKeyAndWrongSize() {
        assertPlayError("wrong_release") { unpack(vector.zip, key = "0".repeat(64)) }
        for (bytes in listOf(0L, vector.plain.size - 1L, vector.plain.size + 1L, 250L shl 20, Long.MAX_VALUE / 2)) {
            assertPlayError("wrong_release", "$bytes") { unpack(vector.zip, plainBytes = bytes) }
        }
    }

    @Test
    fun noChangedByteGoesUnnoticed() {
        val salt = 54
        val content = salt + 18
        val code = content + vector.plain.size
        for (place in listOf(salt, salt + 15, salt + 16, content, content + 12345, code - 1, code, code + 9)) {
            val zip = vector.zip.copyOf()
            zip[place] = zip[place] xor 1
            assertPlayError("wrong_release", "byte $place") { unpack(zip) }
        }
    }

    @Test
    fun cutAndExtendedFiles() {
        for (count in listOf(0, 1, 21, 22, 30, 92, 1000, vector.zip.size - 1)) {
            assertPlayError("wrong_release", "$count") { unpack(vector.zip.copyOf(count)) }
        }
        assertPlayError("wrong_release") { unpack(vector.zip + ByteArray(1)) }
        assertPlayError("wrong_release") { unpack(ByteArray(1) + vector.zip) }
        assertPlayError("wrong_release") { unpack(vector.zip + vector.zip) }
    }

    /** Offsets, lengths and counts at the end of the file, with the largest values there are. */
    @Test
    fun hostileNumbers() {
        val end = vector.zip.size - 22
        val directory = end - 70
        val fields =
            listOf(
                Triple("disk", end + 4, 2),
                Triple("directory disk", end + 6, 2),
                Triple("entries here", end + 8, 2),
                Triple("entries", end + 10, 2),
                Triple("directory size", end + 12, 4),
                Triple("directory offset", end + 16, 4),
                Triple("comment", end + 20, 2),
                Triple("method", directory + 10, 2),
                Triple("packed size", directory + 20, 4),
                Triple("size", directory + 24, 4),
                Triple("name length", directory + 28, 2),
                Triple("extra length", directory + 30, 2),
                Triple("entry comment", directory + 32, 2),
                Triple("local offset", directory + 42, 4),
                Triple("field length", directory + 52, 2),
                Triple("local name length", 26, 2),
                Triple("local extra length", 28, 2),
            )
        for ((name, place, count) in fields) {
            for (value in listOf(0xFF, 0x7F, 0x80)) {
                val zip = vector.zip.copyOf()
                zip.fill(value.toByte(), place, place + count)
                assertPlayError("wrong_release", "$name $value") { unpack(zip) }
            }
        }
    }

    /** Every single byte around the data, changed in ways that move numbers a little and a lot. */
    @Test
    fun aChangedByteNeverMovesTheData() {
        val start = locate(vector.zip)
        val end = start.toInt() + vector.plain.size + 28
        for (place in (0 until start.toInt()) + (end until vector.zip.size)) {
            for (change in listOf(1, 0x10, 0x80, 0xFF)) {
                val zip = vector.zip.copyOf()
                zip[place] = zip[place] xor change.toByte()
                try {
                    val found = locate(zip)
                    // Another place is only possible where the local header says so, and the code covers that.
                    assertTrue(found == start || place in 26 until 30, "byte $place")
                    assertTrue(found + vector.plain.size + 28 <= zip.size)
                } catch (error: PlayError) {
                    assertEquals("wrong_release", error.code, "byte $place")
                }
            }
        }
    }

    /** Whatever a stranger sends, the only outcome besides the right content is a refusal. */
    @Test
    fun randomDamageIsAlwaysRefused() {
        val random = Random(20261225)
        repeat(1500) { round ->
            val zip =
                when (round % 5) {
                    0 -> random.nextBytes(random.nextInt(3000))
                    1 -> vector.zip.copyOf(random.nextInt(vector.zip.size))
                    2 -> vector.zip.copyOfRange(random.nextInt(1, vector.zip.size), vector.zip.size)
                    3 ->
                        vector.zip.copyOf().also { zip ->
                            repeat(1 + random.nextInt(20)) {
                                zip[random.nextInt(zip.size)] =
                                    random.nextInt().toByte()
                            }
                        }
                    // Damage where the numbers are.
                    else ->
                        vector.zip.copyOf().also { zip ->
                            repeat(1 + random.nextInt(8)) { zip[zip.size - 1 - random.nextInt(92)] = random.nextInt().toByte() }
                        }
                }
            if (zip.contentEquals(vector.zip)) return@repeat
            // The scheme has no code over its headers, so a change of an unused field may pass. The content never differs.
            try {
                assertContentEquals(vector.plain, unpack(zip), "round $round")
            } catch (error: PlayError) {
                assertEquals("wrong_release", error.code, "round $round")
            }
        }
    }

    // Writing

    private fun sources(files: List<Pair<String, ByteArray>>) =
        files.mapIndexed { index, (path, data) -> PackedGame.Source(path, folder.with("source$index", data)) }

    /** Sizes around the pieces and blocks the packer works with. */
    @Test
    fun roundTrip() = runTest {
        val page = "<p>Hi</p>".encodeToByteArray()
        val piece = 1 shl 18
        for (bytes in listOf(0, 1, 7, 8, 16, piece - page.size, piece, piece + 5, 4 * piece - page.size)) {
            val noise = ByteArray(bytes) { (it * 31 + (it shr 8)).toByte() }
            val zip = File(folder, "packed.zip")
            val game = PackedGame.pack(sources(listOf("index.html" to page, "a/b.bin" to noise, "none" to ByteArray(0))), zip)
            val data = zip.readBytes()
            assertEquals(listOf(page.size, bytes, 0), game.files.map { it.bytes.toInt() })
            assertEquals(data.size.toLong(), game.size)
            assertEquals(SHA256Digest.hex(data), game.sha256)
            assertTrue(game.size <= page.size + bytes + ArchiveFormat.maximumOverhead)
            assertContentEquals(page + noise, unpack(data, game.key, page.size + bytes.toLong()), "$bytes")
        }
    }

    /** The web SDK's `extractArchive` has read exactly this file, so it must not change by accident. */
    @Test
    fun packingIsStable() {
        val files = sources(listOf("index.html" to "<p>Hi</p>".encodeToByteArray(), "a.txt" to "a".encodeToByteArray()))
        val game = PackedGame.pack(files, File(folder, "packed.zip"), "0123456789abcdef".repeat(4), ByteArray(16) { it.toByte() })
        assertEquals("a52f0be975d9ebe32bb7348e7164addcae814689ccf99250e88fb4d3d72ce27a", game.sha256)
        assertEquals("a8ae6e6ee929abea3afcfc5258c8ccd6f85273e0d4626d26c7279f3250f77c8e", game.keySHA256)
        assertFalse(game.key in game.toString())
    }

    @Test
    fun everyPackHasItsOwnKey() = runTest {
        val files = sources(listOf("game.js" to "var OnvoGame = {}".encodeToByteArray()))
        val first = PackedGame.pack(files, File(folder, "1.zip"))
        val second = PackedGame.pack(files, File(folder, "2.zip"))
        assertTrue(ArchiveFormat.isKey(first.key))
        assertNotEquals(first.key, second.key)
        assertNotEquals(first.sha256, second.sha256)
    }

    @Test
    fun refusedGamesLeaveNothingBehind() = runTest {
        val page = "<p>".encodeToByteArray()
        val zip = File(folder, "packed.zip")
        val games =
            listOf(
                emptyList(),
                listOf("index.html" to ByteArray(0)),
                listOf("a.html" to page),
                listOf("index.html" to page, "../a" to page),
                listOf("game.js" to page, "b" to page),
            )
        for (files in games) assertPlayError("validation_failed", "$files") { PackedGame.pack(sources(files), zip) }
        assertFalse(zip.exists())
    }

    @Test
    fun aFullDiskIsNamed() {
        if (!File("/dev/full").exists()) return
        WritableFile(File("/dev/full")).use { full -> assertPlayError("storage_full") { full.write(ByteArray(10)) } }
    }
}

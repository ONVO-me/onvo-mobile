package me.onvo.upload

import java.io.File
import java.io.IOException
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import me.onvo.upload.files.EntryFile
import me.onvo.upload.files.GameNames
import me.onvo.upload.files.GameReader
import me.onvo.upload.files.GameSource
import me.onvo.upload.files.ImportException
import me.onvo.upload.files.ImportFolder
import me.onvo.upload.files.SourceFile

class GameReaderTest {
    private val root = Samples.temporary()
    private val reader = GameReader(ImportFolder.Shelf(root))
    private val page = "<html><body>hi</body></html>".encodeToByteArray()

    private suspend fun refusal(
        source: GameSource,
        entry: String? = null,
    ): ImportRefusal {
        val error = assertFailsWith<ImportException> { reader.read(source, entry) }
        assertEquals(0, root.list().orEmpty().size, "Refused files are not kept")
        return error.refusal
    }

    private suspend fun problem(source: GameSource) = refusal(source).problem

    private fun bytes(count: Int = 1) = ByteArray(count)

    // Archives

    /** Made with a real packer: a folder around everything, a deflated page, an Arabic name, Mac extras. */
    private val archive =
        Base64.getDecoder().decode(
            "UEsDBBQAAAAAAAAAIVwAAAAAAAAAAAAAAAAFAAAAR2FtZS9QSwMEFAAAAAgAAAAhXAC3h20eAAAA4gAAAA8AAABHYW1lL2luZGV4Lmh0bWyzySjJzbGzScpPqbQryEmsVBgGhI0+2Ds2+mC/AQBQSwMEFAAACAAAAAAhXAHJ+rAGAAAABgAAABEAAABHYW1lL9i12YjYsdipLnBuZ4lQTkcxMlBLAwQUAAAAAAAAACFcgxbcjAEAAAABAAAAGgAAAF9fTUFDT1NYL0dhbWUvLl9pbmRleC5odG1seFBLAwQUAAAAAAAAACFcgxbcjAEAAAABAAAADgAAAEdhbWUvLkRTX1N0b3JleFBLAQIUAxQAAAAAAAAAIVwAAAAAAAAAAAAAAAAFAAAAAAAAAAAAAACAAQAAAABHYW1lL1BLAQIUAxQAAAAIAAAAIVwAt4dtHgAAAOIAAAAPAAAAAAAAAAAAAACAASMAAABHYW1lL2luZGV4Lmh0bWxQSwECFAMUAAAIAAAAACFcAcn6sAYAAAAGAAAAEQAAAAAAAAAAAAAAgAFuAAAAR2FtZS/YtdmI2LHYqS5wbmdQSwECFAMUAAAAAAAAACFcgxbcjAEAAAABAAAAGgAAAAAAAAAAAAAAgAGjAAAAX19NQUNPU1gvR2FtZS8uX2luZGV4Lmh0bWxQSwECFAMUAAAAAAAAACFcgxbcjAEAAAABAAAADgAAAAAAAAAAAAAAgAHcAAAAR2FtZS8uRFNfU3RvcmVQSwUGAAAAAAUABQAzAQAACQEAAAAA",
        )

    @Test
    fun anArchiveLosesItsFolderAndTheExtrasOfAMac() = runTest {
        val game = reader.read(Samples.single("Night_run.zip", archive))
        assertEquals(listOf("index.html", "صورة.png"), game.files.map { it.path })
        assertEquals("<html><body>" + "play ".repeat(40) + "</body></html>", game.files[0].file.readText())
        assertEquals(6, game.files[1].file.length())
        assertEquals(GameSourceKind.Archive, game.source)
        assertEquals("Night run", game.suggestedTitle)
        assertEquals(1, game.size.assets)
        assertEquals(
            2,
            game.folder.directory
                .list()
                ?.size,
            "The archive itself is gone",
        )
    }

    @Test
    fun storedFilesWorkToo() = runTest {
        val data = Samples.noise(200_000)
        val game = reader.read(Samples.single("a.zip", Samples.zip("index.html" to page, "a.bin" to data, isStored = true)))
        assertTrue(data.contentEquals(game.files[1].file.readBytes()))
    }

    @Test
    fun damagedAndLockedArchivesAreRefused() = runTest {
        val locked = archive.copyOf().also { it[directory(it, 0) + 8] = 1 }
        // The right length but other content: the checksum tells.
        val changed = Samples.zip("index.html" to page, isStored = true).also { it[30 + "index.html".length + 7] = 'x'.code.toByte() }
        val cut = archive.copyOf(archive.size - 8)
        for ((name, data) in mapOf(
            "words" to "no zip".encodeToByteArray(),
            "empty" to bytes(0),
            "locked" to locked,
            "changed" to changed,
            "cut" to cut,
        )) {
            assertEquals(ImportProblem.BadArchive, problem(Samples.single("a.zip", data)), name)
        }
    }

    @Test
    fun anArchiveThatClaimsTooMuchIsNeverUnpacked() = runTest {
        val bomb = archive.copyOf()
        byteArrayOf(0, 0, 0, 0x40).copyInto(bomb, directory(bomb, 1) + 24)
        assertEquals(ImportProblem.TooLarge, problem(Samples.single("a.zip", bomb)))
    }

    @Test
    fun anArchiveThatHoldsMoreThanItClaimsStopsThere() = runTest {
        val zeros = Samples.zip("index.html" to page + ByteArray(8 shl 20))
        byteArrayOf(100, 0, 0, 0).copyInto(zeros, directory(zeros, 0) + 24)
        assertEquals(ImportProblem.BadArchive, problem(Samples.single("a.zip", zeros)))
    }

    @Test
    fun namesThatLeadOutOfTheFolderAreRefused() = runTest {
        for (path in listOf("../a.js", "a/../../b.js", "/etc/a.js", "a//b.js", "a\\b.js", "a?.js", "a:b.js")) {
            val refusal = refusal(Samples.single("a.zip", Samples.zip("index.html" to page, path to bytes())))
            assertEquals(ImportProblem.BadPath, refusal.problem, path)
            assertEquals(1, refusal.names.size, path)
        }
        assertEquals(listOf("onvo-upload"), listOf(root.name.take(11)))
        assertFalse(File(root.parentFile, "a.js").exists())
    }

    private fun directory(
        zip: ByteArray,
        index: Int,
    ): Int {
        var found = -1
        repeat(index + 1) {
            found =
                (found + 1 until zip.size - 3).first {
                    zip[it] == 0x50.toByte() &&
                        zip[it + 1] == 0x4B.toByte() &&
                        zip[it + 2] == 1.toByte() &&
                        zip[it + 3] == 2.toByte()
                }
        }
        return found
    }

    // Folders

    @Test
    fun aFolderKeepsItsOrderAndLeavesHiddenFilesOut() = runTest {
        val game =
            reader.read(
                Samples.folder(
                    "js/b.js" to bytes(3),
                    "index.html" to page,
                    ".git/config" to bytes(),
                    "a.png" to bytes(5),
                    ".env" to bytes(),
                ),
            )
        assertEquals(listOf("index.html", "a.png", "js/b.js"), game.files.map { it.path })
        assertEquals(page.size + 8L, game.size.total)
        assertEquals(
            GameSize.Part.Entry,
            game.size.parts
                .first()
                .first,
        )
    }

    @Test
    fun aLinkInAFolderIsNotFollowed() = runTest {
        val folder = Samples.folder("index.html" to page)
        val secret = File(Samples.temporary(), "secret").apply { writeText("secret") }
        java.nio.file.Files
            .createSymbolicLink(File(File(secret.parentFile, "x").apply { mkdirs() }, "link").toPath(), secret.toPath())
        assertEquals(1, reader.read(folder).files.size)
        assertEquals(
            0,
            me.onvo.upload.files
                .DiskFolder(File(secret.parentFile, "x"))
                .files()
                .count(),
        )
    }

    @Test
    fun severalFilesCountAsOneFolder() = runTest {
        val files =
            listOf("game.js" to bytes(4), "index.html" to page).map { (name, data) ->
                SourceFile(name, null) { data.inputStream() }
            }
        assertEquals(listOf("index.html", "game.js"), reader.read(GameSource.Several("index.html", files)).files.map { it.path })
    }

    @Test
    fun everyRefusalHasItsOwnReason() = runTest {
        assertEquals(ImportProblem.NoEntry, problem(Samples.folder("game.js" to page)))
        assertEquals(ImportProblem.EntryIsNotHTML, problem(Samples.folder("index.html" to "words".encodeToByteArray())))
        assertEquals(ImportProblem.NotAGameScript, problem(Samples.single("a.js", "let a = 1".encodeToByteArray())))
        assertEquals(ImportProblem.UnsupportedFile, problem(Samples.single("a.exe", bytes())))
        assertEquals(ImportProblem.Access, problem(GameSource.Single(SourceFile("a.html", 4) { throw SecurityException("gone") })))
        assertEquals(
            ImportProblem.Space,
            problem(
                GameSource.Single(
                    SourceFile("a.html", 4) {
                        throw IOException("write failed: ENOSPC (No space left on device)")
                    },
                ),
            ),
        )
        assertEquals(
            ImportProblem.entries.size,
            ImportProblem.entries
                .map { it.textKey }
                .toSet()
                .size,
        )
    }

    @Test
    fun limitsAreExact() = runTest {
        val most = (1..2047).map { "a$it.png" to bytes(0) }.toTypedArray()
        assertEquals(2048, reader.read(Samples.folder("index.html" to page, *most)).files.size)
        root.listFiles().orEmpty().forEach { it.deleteRecursively() }
        val refusal = refusal(Samples.folder("index.html" to page, "last.png" to bytes(0), *most))
        assertEquals(ImportProblem.TooLarge, refusal.problem)
        assertEquals(2049, refusal.files)
        assertEquals(536_870_912, UploadLimits.BYTES)
        assertEquals(
            ImportProblem.TooLarge,
            problem(GameSource.Single(SourceFile("a.html", UploadLimits.BYTES + 1) { page.inputStream() })),
        )
    }

    /** The project folder of a tool, with the finished game inside. */
    @Test
    fun theFinishedGameInsideAProjectIsOffered() = runTest {
        val modules = (1..UploadLimits.FILES).map { "node_modules/m$it/index.js" to bytes() }.toTypedArray()
        val project =
            Samples.folder(
                "index.html" to page,
                "src/main.ts" to bytes(),
                "dist/index.html" to page,
                "dist/assets/a.js" to bytes(9),
                *modules,
            )
        val refusal = refusal(project)
        assertEquals(ImportProblem.TooLarge, refusal.problem)
        assertEquals(listOf(EntryChoice("dist/index.html", 2, page.size + 9L)), refusal.choices)

        val game = reader.read(project, entry = refusal.choices.first().path)
        assertEquals(listOf("index.html", "assets/a.js"), game.files.map { it.path })
    }

    @Test
    fun anotherPageCanBeTheEntry() = runTest {
        val zip = Samples.single("a.zip", Samples.zip("My Game/play.html" to page, "My Game/data.js" to bytes(3)))
        val refusal = refusal(zip)
        assertEquals(ImportProblem.NoEntry, refusal.problem)
        assertEquals(listOf("My Game/play.html"), refusal.choices.map { it.path })
        assertEquals(listOf("index.html", "data.js"), reader.read(zip, entry = "My Game/play.html").files.map { it.path })
        root.listFiles().orEmpty().forEach { it.deleteRecursively() }
        assertEquals(listOf("Index.html"), refusal(Samples.folder("Index.html" to page)).choices.map { it.path })
        assertEquals(ImportProblem.NoEntry, refusal(zip, entry = "gone.html").problem)
    }

    @Test
    fun readingCanBeStoppedAndLeavesNothing() = runTest {
        val started = CompletableDeferred<Unit>()
        val endless =
            object : java.io.InputStream() {
                override fun read() = 0

                override fun read(
                    b: ByteArray,
                    off: Int,
                    len: Int,
                ): Int {
                    started.complete(Unit)
                    Thread.sleep(2)
                    return 1
                }
            }
        val reading = async(Dispatchers.Default) { reader.read(GameSource.Single(SourceFile("a.html", null) { endless })) }
        started.await()
        reading.cancel()
        assertFailsWith<CancellationException> { reading.await() }
        reading.join()
        assertEquals(0, root.list()?.size)
    }

    // The first look at a file

    private fun entry(text: String) = EntryFile(File(Samples.temporary(), "entry").apply { writeText(text) })

    @Test
    fun pagesAndScriptsAreRecognized() {
        for (text in listOf("<p>", "a < b <br/>", "<my-game x", "<svg:g\n>")) assertTrue(entry(text).isPage, text)
        for (text in listOf("", "<", "<p", "< p>", "<!-- -->", "1 < 2 > 1", "<p>\u0000", "<b/")) assertFalse(entry(text).isPage, text)
        for (text in listOf("var OnvoGame = { mount() {} }", "mount;let\n OnvoGame=1", "OnvoGame; const OnvoGame\t= {mount}")) {
            assertTrue(entry(text).isScript, text)
        }
        for (text in listOf(
            "OnvoGame = { mount }",
            "var OnvoGames = { mount }",
            "var OnvoGame = { mounted }",
            "varOnvoGame = mount",
            "var OnvoGame",
        )) {
            assertFalse(entry(text).isScript, text)
        }
    }

    @Test
    fun aGameGetsAUsefulFirstName() {
        assertEquals("night run 2", GameNames.suggestion("night_run-2.zip"))
        assertEquals("", GameNames.suggestion("Dist.zip"))
        assertEquals("", GameNames.suggestion("index.html"))
        assertEquals("My game v1.2", GameNames.suggestion("My game v1.2"))
        assertEquals("Tom & Co", GameNames.suggestion("index.html", entry("<TITLE>\n Tom &amp; Co</TITLE>").pageTitle))
        assertEquals("Kart", GameNames.suggestion("build.zip", "Unity WebGL Player | Kart"))
        assertEquals("space run", GameNames.suggestion("space-run.zip", "Vite App"))
        assertNull(entry("<p>").pageTitle)
        assertTrue(GameNames.suggestion("🎮".repeat(60)).length <= 72)
    }
}

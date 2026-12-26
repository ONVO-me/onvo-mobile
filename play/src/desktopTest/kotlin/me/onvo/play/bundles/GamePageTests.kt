package me.onvo.play.bundles

import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import me.onvo.play.contract.PlayGame
import me.onvo.play.json.JSONValue

class GamePageTests {
    private val game = PlayGame(id = "moss", title = "Moss")
    private val folder = Files.createTempDirectory("onvo-page").toFile()

    @AfterTest
    fun removeFolder() {
        folder.deleteRecursively()
    }

    /** Games and the documents the browser player builds for them. */
    @Test
    fun pagesMatchTheBrowserPlayer() {
        for (name in listOf("pages.json", "export-page.json")) {
            val samples = requireNotNull(JSONValue.parse(vector(name).decodeToString()).array)
            assertTrue(samples.isNotEmpty())
            for (sample in samples) {
                val bundle = requireNotNull(sample["bundle"]?.string).encodeToByteArray()
                val expected = requireNotNull(sample["page"]?.string)
                val page = withoutAdditions(GamePage.of(bundle, game, nonce = "NONCE").html)
                assertContentEquals(expected.encodeToByteArray(), page.encodeToByteArray(), sample["name"]?.string)
            }
        }
    }

    /** Takes out what only a page of its own needs, and fails when any of it is missing. */
    private fun withoutAdditions(page: String): String {
        val scale = if ("nonce-NONCE" in page) ", user-scalable=no" else ""
        val additions =
            listOf(
                ", maximum-scale=1, user-scalable=no, viewport-fit=cover\">" to "$scale\">",
                "<style>html{-webkit-text-size-adjust:100%;text-size-adjust:100%}</style>" to "",
                "<script nonce=\"NONCE\">${GamePage.viewportGuard}</script>" to "",
            )
        return additions.fold(page) { text, (addition, original) ->
            assertTrue(addition in text, addition)
            text.replaceFirst(addition, original)
        }
    }

    // Games with files

    private fun page(vararg files: Pair<String, String>): GamePage {
        val content = folder.with("content", files.joinToString("") { it.second }.encodeToByteArray())
        val list =
            files.map {
                GameArchive.File(
                    it.first,
                    it.second
                        .encodeToByteArray()
                        .size
                        .toLong(),
                )
            }
        return GamePage.of(InstalledGame(list, content), game, nonce = "NONCE")
    }

    private fun policy(page: GamePage): Map<String, String> =
        page.html.substringAfter("Content-Security-Policy\" content=\"").substringBefore('"').split(";").associate { rule ->
            rule.trim().substringBefore(' ') to rule.trim().substringAfter(' ')
        }

    @Test
    fun aWebsiteMayUseItsOwnFilesAndNothingElse() {
        page("index.html" to "<p>Kingfisher</p>").use { page ->
            val rules = policy(page)
            assertEquals("'none'", rules["default-src"])
            assertEquals("https://game.invalid/", rules["base-uri"])
            assertEquals("'none'", rules["form-action"])
            assertEquals("blob:", rules["worker-src"])
            for (kind in listOf("connect-src", "img-src", "font-src", "media-src")) {
                assertEquals("blob: data: https://game.invalid/", rules[kind], kind)
            }
            assertEquals("'unsafe-inline' 'wasm-unsafe-eval' blob: data: https://game.invalid/", rules["script-src"])
            assertFalse("Kingfisher" in page.html, "The page reads its files itself, so its size does not depend on them")
            // An address before the base would mean another folder in one of the two ways of loading.
            val base = page.html.indexOf("<base href=\"https://game.invalid/\">")
            assertTrue(base in 0 until page.html.indexOf("function start(run)"))
            assertEquals("sandbox allow-scripts", page.headers["Content-Security-Policy"])
        }
    }

    @Test
    fun aScriptWithFilesIsAsLockedAsOneInThePage() {
        page("game.js" to "var OnvoGame;").use { page ->
            val old = GamePage.of("var OnvoGame;".encodeToByteArray(), game, nonce = "NONCE")
            assertEquals(policy(old), policy(page))
            assertTrue("<script nonce=\"NONCE\" crossorigin src=\"https://game.invalid/game.js\"></script>" in page.html)
            assertFalse("var OnvoGame;" in page.html)
            assertEquals(old.headers, page.headers)
        }
    }

    @Test
    fun headersIsolateTheGame() {
        val plain = GamePage.of("x".encodeToByteArray(), game).headers
        assertEquals("sandbox allow-scripts", plain["Content-Security-Policy"])
        assertEquals("no-referrer", plain["Referrer-Policy"])
        assertEquals("nosniff", plain["X-Content-Type-Options"])
        assertEquals("no-store", plain["Cache-Control"])
        val locked = GamePage.of("x".encodeToByteArray(), game.copy(pointerLock = true)).headers
        assertEquals("sandbox allow-scripts allow-pointer-lock", locked["Content-Security-Policy"])
    }

    @Test
    fun everyPageHasItsOwnNonce() {
        val bundle = "x".encodeToByteArray()
        assertNotEquals(GamePage.of(bundle, game).html, GamePage.of(bundle, game).html)
    }

    @Test
    fun byteOrderMarkAndBrokenTextDoNotStopAGame() {
        val mark = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        assertTrue("(JSON.parse(\"{}\")," in GamePage.of(mark + "ONVO-HTML/1\n{}".encodeToByteArray(), game).html)
        assertTrue("\uFFFDA" in GamePage.of(byteArrayOf(0xFF.toByte(), 0x41), game).html)
        for (empty in listOf(ByteArray(0), mark)) assertPlayError("missing") { GamePage.of(empty, game) }
    }

    /** A script can not end its own element, and an export can not leave the string it stands in. */
    @Test
    fun gamesCanNotBreakOutOfTheirElement() {
        val hostile = "a</ScRiPt><script>evil()</script </SCRIPT".encodeToByteArray()
        val script = GamePage.of(hostile, game, nonce = "NONCE").html.substringAfterLast("<script nonce=\"NONCE\">")
        assertEquals(1, Regex("</script", RegexOption.IGNORE_CASE).findAll(script).count())
        val export = GamePage.of("ONVO-HTML/1\n".encodeToByteArray() + hostile, game, nonce = "NONCE").html
        val quoted = export.substringAfter("(JSON.parse(\"").substringBefore("\"),")
        assertFalse('<' in quoted)
        assertEquals("a</ScRiPt><script>evil()</script </SCRIPT", JSONValue.parse("\"$quoted\"").string)
    }
}

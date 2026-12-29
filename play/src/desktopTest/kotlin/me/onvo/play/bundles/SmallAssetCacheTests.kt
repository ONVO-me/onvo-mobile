package me.onvo.play.bundles

import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import me.onvo.play.contract.PlayGame

class SmallAssetCacheTests {
    private val folder = Files.createTempDirectory("onvo-small-cache").toFile()

    @AfterTest
    fun cleanUp() {
        folder.deleteRecursively()
    }

    @Test
    fun cachesSmallAssetsAndAvoidsRedundantLoads() {
        val cache = SmallAssetCache(maxEntryBytes = 1024, maxTotalBytes = 2048)
        var loads = 0
        val payload = "console.log('moss');".encodeToByteArray()

        val first =
            cache.getOrLoad("https://game.invalid/app.js", payload.size.toLong()) {
                loads += 1
                payload
            }
        val second =
            cache.getOrLoad("https://game.invalid/app.js", payload.size.toLong()) {
                loads += 1
                error("should have hit cache")
            }

        assertNotNull(first)
        assertSame(first, second)
        assertEquals(1, loads)
        assertEquals(payload.size, cache.cachedBytes)
        assertEquals(1, cache.size)
    }

    @Test
    fun skipsOversizedAssetsAndEvictsLeastRecentlyUsed() {
        val cache = SmallAssetCache(maxEntryBytes = 100, maxTotalBytes = 160)
        assertNull(cache.getOrLoad("https://game.invalid/big.wasm", 101L) { ByteArray(101) })
        assertEquals(0, cache.size)

        val a = ByteArray(70) { 1 }
        val b = ByteArray(70) { 2 }
        val c = ByteArray(70) { 3 }
        assertTrue(cache.put("a", a))
        assertTrue(cache.put("b", b))
        // Touch "a" so "b" becomes least recently used.
        assertContentEquals(a, cache.get("a"))
        assertTrue(cache.put("c", c))

        assertNotNull(cache.get("a"))
        assertNull(cache.get("b"))
        assertNotNull(cache.get("c"))
        assertEquals(140, cache.cachedBytes)

        cache.clear()
        assertEquals(0, cache.size)
        assertEquals(0, cache.cachedBytes)
    }

    @Test
    fun gameFileAnswerPrecomputesWebViewHeaders() {
        val body = "export const version = 1;".encodeToByteArray()
        val content = folder.with("content", body)
        val installed = InstalledGame(listOf(GameArchive.File("mod.js", body.size.toLong())), content)
        GamePage.of(installed, PlayGame(id = "moss", title = "Moss"), nonce = "NONCE").use { page ->
            val files = requireNotNull(page.files)
            val whole1 = requireNotNull(files.answer("https://game.invalid/mod.js", range = null))
            val whole2 = requireNotNull(files.answer("https://game.invalid/mod.js", range = null))
            assertEquals(200, whole1.status)
            assertEquals("text/javascript", whole1.mimeType)
            assertEquals("utf-8", whole1.encoding)
            assertFalse("Content-Type" in whole1.webViewHeaders)
            assertFalse("Content-Length" in whole1.webViewHeaders)
            assertSame(whole1.webViewHeaders, whole2.webViewHeaders)

            val part = requireNotNull(files.answer("https://game.invalid/mod.js", range = "bytes=0-5"))
            assertEquals(206, part.status)
            assertEquals("bytes 0-5/${body.size}", part.webViewHeaders["Content-Range"])
            assertFalse("Content-Type" in part.webViewHeaders)
            assertFalse("Content-Length" in part.webViewHeaders)
        }
    }
}

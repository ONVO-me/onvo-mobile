package me.onvo.play.bundles

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import me.onvo.play.contract.PlayError
import me.onvo.play.crypto.SHA256Digest
import me.onvo.play.network.PlayCoding

class GameArchiveTests {
    /** The server computes the digest over its own JSON, and the app over a description that it has taken apart. */
    @Test
    fun digestsMatchTheServer() {
        val vector = ArchiveVector()
        assertEquals(vector.digest, vector.archive.digest)
        val odd = PlayCoding.decodeFromString<GameArchive>(vector.oddDescription)
        assertEquals(vector.oddDigest, odd.digest)
        odd.validate()
        assertEquals(vector.oddDigest, SHA256Digest.hex(vector.oddDescription.encodeToByteArray()))
    }

    /** An API client may rename `file_id` before anybody sees it. */
    @Test
    fun bothSpellingsOfTheFile() {
        val vector = ArchiveVector()
        assertEquals(vector.archive, PlayCoding.decodeFromString(vector.description.replace("file_id", "fileId")))
        assertFalse(vector.archive.key in vector.archive.toString())
    }

    private fun isValid(vararg files: Pair<String, Long>) = try {
        GameArchive.validate(files.map { GameArchive.File(it.first, it.second) })
        true
    } catch (_: PlayError) {
        false
    }

    @Test
    fun fileRules() {
        assertTrue(isValid("index.html" to 1, "a/b c/é.png" to 0))
        assertTrue(isValid("game.js" to (512L shl 20)))
        assertFalse(isValid())
        assertFalse(isValid("index.html" to 0))
        assertFalse(isValid("main.html" to 1))
        assertFalse(isValid("game.js" to 1, "a.png" to 1))
        assertFalse(isValid("index.html" to 1, "index.html" to 1))
        assertFalse(isValid("index.html" to 1, "a" to (512L shl 20)))
        assertFalse(isValid("index.html" to 1, "a" to -1))
        assertFalse(isValid("index.html" to 1, "a" to Long.MAX_VALUE, "b" to Long.MAX_VALUE))
        assertFalse(isValid("index.html" to 1, *Array(2048) { "$it" to 1L }))
        val bad =
            listOf(
                "",
                "/a",
                "a/",
                "a//b",
                ".",
                "..",
                "../a",
                "a/../b",
                "a/./b",
                "a\\b",
                "a?b",
                "a#b",
                "a%b",
                "a:b",
                "a\u0000",
                "a\nb",
                "a/\u0301/../b",
                "a".repeat(257),
                "a\uD83D",
            )
        for (path in bad) assertFalse(isValid("index.html" to 1, path to 1), path)
        assertTrue(isValid("index.html" to 1, "é".repeat(256) to 1))
        assertTrue(isValid("index.html" to 1, "é" to 1, "e\u0301" to 1), "Two spellings are two files")
    }

    @Test
    fun descriptionRules() {
        val good = ArchiveVector().archive
        good.validate()
        val bad =
            listOf(
                good.copy(size = good.plainBytes),
                good.copy(size = good.plainBytes + 1025),
                good.copy(size = -1),
                good.copy(sha256 = "x"),
                good.copy(sha256 = good.sha256.uppercase()),
                good.copy(key = good.key.dropLast(1)),
                good.copy(key = ""),
            )
        for (archive in bad) assertPlayError("wrong_release", "$archive") { archive.validate() }
    }
}

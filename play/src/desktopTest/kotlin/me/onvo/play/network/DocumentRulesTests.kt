package me.onvo.play.network

import kotlin.test.Test
import kotlin.test.assertEquals
import me.onvo.play.bundles.assertPlayError
import me.onvo.play.bundles.vector
import me.onvo.play.contract.PlayError
import me.onvo.play.json.JSONValue
import me.onvo.play.json.RawJSON

class DocumentRulesTests {
    private fun size(text: String): Int? = try {
        DocumentRules.bytesOf(RawJSON.trusted(text))
    } catch (error: PlayError) {
        assertEquals("validation_failed", error.code)
        null
    }

    @Test
    fun sizesMatchTheJavaScriptSDK() {
        val vectors = JSONValue.parse(vector("play-documents.json").decodeToString())
        val limits = with(DocumentRules) { listOf(maxKeys, maxDocumentBytes, maxBucketBytes, maxDepth) }
        assertEquals(listOf("keys", "document", "bucket", "depth").map { vectors["limits"]?.get(it)?.int }, limits.map { it })
        for (item in vectors["documents"]?.array.orEmpty()) {
            val (text, bytes) = requireNotNull(item.array)
            assertEquals(bytes.int, size(requireNotNull(text.string)), text.string)
        }
        for (item in vectors["sized"]?.array.orEmpty()) {
            val (start, middle, count, end, bytes) = requireNotNull(item.array)
            val text = start.string + middle.string?.repeat(requireNotNull(count.int)) + end.string
            assertEquals(bytes.int, size(text), "${middle.string} x ${count.int}")
        }
        for (broken in listOf("1e999", "{", "")) assertEquals(null, size(broken), broken)
    }

    @Test
    fun keys() {
        for (key in listOf("a", "Slot.1_b-c", "0", "k".repeat(64))) DocumentRules.checkKey(key)
        for (key in listOf("", ".a", "-a", "_a", "a/b", "a b", "é", "a\n", "k".repeat(65))) {
            assertPlayError("validation_failed", key) { DocumentRules.checkKey(key) }
        }
    }

    @Test
    fun revisions() {
        DocumentRules.checkRevision("308996c1-67b6-487a-bed3-f2bc676182c1")
        val bad =
            listOf(
                "",
                "308996C1-67b6-487a-bed3-f2bc676182c1",
                "308996c1067b6-487a-bed3-f2bc676182c1",
                "308996c1-67b6-487a-bed3-f2bc676182c",
                "308996c1-67b6-487a-bed3-f2bc676182cg",
            )
        for (revision in bad) assertPlayError("validation_failed", revision) { DocumentRules.checkRevision(revision) }
    }
}

package me.onvo.feature.share

import java.net.URI
import java.net.URLDecoder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import me.onvo.feature.share.item.PostShare
import me.onvo.feature.share.item.ShareTarget
import me.onvo.feature.share.item.plainAddress

class ShareItemTest {
    private val link = "https://onvo.me/maya#message"
    private val text = "Tea & milk = 1+1? →"

    private fun values(address: String) = URI(address).rawQuery.split("&").map { URLDecoder.decode(it.substringAfter("="), "UTF-8") }

    @Test
    fun `other platforms get the whole text`() {
        for (target in ShareTarget.entries) {
            val address = target.address(link, text)
            assertFalse("+" in URI(address).rawQuery, target.title)
            assertTrue(values(address).any { link in it }, target.title)
        }
        assertEquals(listOf(link, text), values(ShareTarget.X.address(link, text)))
    }

    @Test
    fun `the arrow follows the question`() {
        assertEquals("Tea? → Always", PostShare.text("Tea?", "Always"))
        assertEquals("شاي؟ ← دائمًا", PostShare.text("شاي؟", "دائمًا"))
        assertEquals("Always", PostShare.text(null, "Always"))
        assertTrue(PostShare.text("a".repeat(400), "b".repeat(400)).length <= 280)
    }

    @Test
    fun `an address is written without its scheme`() = assertEquals("onvo.me/maya#message", plainAddress(link))
}

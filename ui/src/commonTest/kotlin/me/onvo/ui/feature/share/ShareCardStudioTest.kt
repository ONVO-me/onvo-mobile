package me.onvo.ui.feature.share

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShareCardStudioTest {
    @Test
    fun templateInventoryMatchesIosPickerOrderAndTiers() {
        val expectedOrder = listOf(
            ShareCardTemplate.Noir,
            ShareCardTemplate.Mono,
            ShareCardTemplate.Container,
            ShareCardTemplate.Aurora,
            ShareCardTemplate.Sunset,
            ShareCardTemplate.Minimal,
            ShareCardTemplate.Frost,
            ShareCardTemplate.Retro,
            ShareCardTemplate.Bubble,
            ShareCardTemplate.Midnight,
            ShareCardTemplate.Spotlight,
            ShareCardTemplate.Ocean,
        )
        assertEquals(12, ShareCardTemplate.entries.size)
        assertEquals(expectedOrder, ShareCardTemplate.entries)
        assertEquals(ShareCardTemplate.Noir, ShareCardTemplate.initial)

        val expectedFree = setOf(
            ShareCardTemplate.Noir,
            ShareCardTemplate.Mono,
            ShareCardTemplate.Container,
            ShareCardTemplate.Midnight,
            ShareCardTemplate.Spotlight,
            ShareCardTemplate.Ocean,
        )
        assertEquals(expectedFree, ShareCardTemplate.free)

        for (template in ShareCardTemplate.entries) {
            assertEquals(template !in expectedFree, template.isPremium)
            assertEquals("share.template.${template.rawValue}", template.titleKey)
        }
    }

    @Test
    fun exportCanvasIs360x640At3xGiving1080x1920() {
        assertEquals(360f, ShareCardCanvasSize.width.value)
        assertEquals(640f, ShareCardCanvasSize.height.value)
        assertEquals(3f, SHARE_CARD_EXPORT_SCALE)
        assertEquals(1080, SHARE_CARD_EXPORT_WIDTH_PX)
        assertEquals(1920, SHARE_CARD_EXPORT_HEIGHT_PX)
    }

    @Test
    fun shareCardDataDerivedPropertiesMatchIos() {
        val post = ShareCardData(
            kind = ShareCardKind.Post,
            displayName = "nadia",
            username = "nadia_k",
            verified = true,
            headline = "Coffee first.",
            question = "Morning ritual?",
        )
        assertTrue(post.hasQuestion)
        assertEquals("N", post.initial)
        assertEquals("@nadia_k", post.handle)
        assertEquals("onvo.me/nadia_k", post.footer)

        val emptyNameProfile = ShareCardData(
            kind = ShareCardKind.Profile,
            displayName = "",
            username = "anon",
            question = "",
        )
        assertFalse(emptyNameProfile.hasQuestion)
        assertEquals("?", emptyNameProfile.initial)
        assertEquals("@anon", emptyNameProfile.handle)
        assertEquals("onvo.me/anon", emptyNameProfile.footer)
    }

    @Test
    fun seededRngIsDeterministicForAuroraAndMidnightSeeds() {
        // Seed 9 (Aurora) and Seed 42 (Midnight) must match Swift xorshift64 bit-for-bit.
        val auroraA = SeededRng(9UL)
        val auroraB = SeededRng(9UL)
        val midnight = SeededRng(42UL)

        repeat(20) {
            val a = auroraA.nextULong()
            val b = auroraB.nextULong()
            assertEquals(a, b)
            assertNotEquals(a, midnight.nextULong())
        }

        // Verify exact first xorshift64 value for seed 42:
        // state0 = 42 * 2685821657736338717 + 1 (mod 2^64)
        var s: ULong = 42UL * 2685821657736338717UL + 1UL
        s = s xor (s shl 13)
        s = s xor (s shr 7)
        s = s xor (s shl 17)
        assertEquals(s, SeededRng(42UL).nextULong())
    }

    @Test
    fun resolveShareAssetUrlHandlesAbsoluteAndRelativePaths() {
        assertNull(resolveShareAssetUrl(null))
        assertNull(resolveShareAssetUrl("   "))
        assertEquals("https://cdn.onvo.me/a.jpg", resolveShareAssetUrl("https://cdn.onvo.me/a.jpg"))
        assertEquals("https://onvo.me/uploads/a.jpg", resolveShareAssetUrl("/uploads/a.jpg"))
        assertEquals("https://onvo.me/uploads/a.jpg", resolveShareAssetUrl("uploads/a.jpg"))
    }
}

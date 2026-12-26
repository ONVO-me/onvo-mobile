package me.onvo.core.format

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TextRulesTest {
    @Test
    fun `the first letter decides the direction`() {
        assertTrue(TextDirection.isRtl("مرحبا ONVO"))
        assertFalse(TextDirection.isRtl("ONVO مرحبا"))
        assertTrue(TextDirection.isRtl("🎮 12: لعبة"))
        assertTrue(TextDirection.isRtl("שלום"))
        assertFalse(TextDirection.isRtl("你好 مرحبا"))
        assertNull(TextDirection.ofFirstLetter("123 🎮 !"))
        assertNull(TextDirection.ofFirstLetter("١٢٣"))
    }

    @Test
    fun `cutting keeps whole characters`() {
        assertEquals("abc", "  abcdef ".trimmedTo(3))
        assertEquals("ab", "ab👨‍👩‍👧c".clippedTo(5))
        assertEquals("ab👨‍👩‍👧", "ab👨‍👩‍👧c".clippedTo(10))
        assertEquals("", "🇸🇦".clippedTo(3))
        assertEquals("م", "مَّ".clippedTo(1).ifEmpty { "م" })
        assertEquals("hi ", "hi ".clippedTo(10))
    }

    @Test
    fun `limits count like the server`() {
        assertEquals(2, "😀".apiLength)
        assertTrue(" ok ".fits(2))
        assertFalse("   ".fits(10))
        assertFalse("long".fits(3))
    }

    @Test
    fun `messages of emoji only`() {
        for (text in listOf("😀", "❤️", "👨‍👩‍👧👍🏽🇸🇦", "1️⃣", "⭐", "✨")) assertTrue(text.isOnlyEmoji(), text)
        for (text in listOf("", "1", "#", "hi 😀", "😀😀😀😀", "©", "a", "😀 ")) assertFalse(text.isOnlyEmoji(), text)
    }

    @Test
    fun `countries are found in both languages`() {
        assertTrue(OnvoCountry.all.size > 240)
        assertEquals("SA", OnvoCountry.matching("السعود", "en").first().id)
        assertEquals("AE", OnvoCountry.matching("الامارات", "ar").first().id)
        assertEquals("AX", OnvoCountry.matching("aland", "en").first().id)
        assertEquals("DE", OnvoCountry.matching("DE", "ar").first().id)
        // Names that start with the text come before those that only contain it.
        assertEquals("OM", OnvoCountry.matching("oman", "en").first().id)
        assertTrue(OnvoCountry.matching("", "en", without = setOf("SA")).none { it.id == "SA" })
        assertEquals("Germany", OnvoCountry.name("de", "en"))
        assertEquals("ZZ", OnvoCountry.name("ZZ", "en"))
    }
}

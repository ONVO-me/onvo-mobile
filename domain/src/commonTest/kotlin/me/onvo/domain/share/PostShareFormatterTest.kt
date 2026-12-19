package me.onvo.domain.share

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PostShareFormatterTest {
    @Test
    fun format_uses_right_arrow_for_latin_and_left_arrow_for_arabic_questions() {
        assertEquals(
            "What is ONVO? → A social Q&A app",
            PostShareFormatter.format(question = "What is ONVO?", answer = "A social Q&A app"),
        )
        assertEquals(
            "ما هو أونفو؟ ← تطبيق أسئلة اجتماعي",
            PostShareFormatter.format(question = "ما هو أونفو؟", answer = "تطبيق أسئلة اجتماعي"),
        )
    }

    @Test
    fun format_omits_arrow_for_originated_post_without_question() {
        assertEquals(
            "Just an originated post",
            PostShareFormatter.format(question = null, answer = "  Just an originated post\n"),
        )
        assertEquals(
            "Step 1 → Step 2",
            PostShareFormatter.format(question = "   ", answer = "Step 1 → Step 2"),
        )
        assertEquals("", PostShareFormatter.format(question = null, answer = null))
    }

    @Test
    fun format_respects_budget_floor_and_truncates_both_halves_or_longer_half() {
        // Default urlLength = 24 => maxnum = max(40, 280 - 24 - 4) = 252, hfnum = 126.
        val longQ = "q".repeat(200)
        val longA = "a".repeat(200)
        val both = PostShareFormatter.format(longQ, longA)
        assertEquals("${"q".repeat(123)}... → ${"a".repeat(123)}...", both)

        // Only question exceeds halfNum, total > maxnum.
        val shortA = "short"
        val longQOnly = PostShareFormatter.format("q".repeat(260), shortA)
        assertEquals("${"q".repeat(252 - 5 - 3)}... → short", longQOnly)

        // Only answer exceeds halfNum, total > maxnum.
        val shortQ = "why?"
        val longAOnly = PostShareFormatter.format(shortQ, "a".repeat(260))
        assertEquals("why? → ${"a".repeat(252 - 4 - 3)}...", longAOnly)

        // Huge urlLength clamps budget to floor of 40 (hfnum = 20).
        val clamped = PostShareFormatter.format("q".repeat(30), "a".repeat(30), urlLength = 500)
        assertEquals("${"q".repeat(17)}... → ${"a".repeat(17)}...", clamped)
    }

    @Test
    fun graphemeCount_and_takeGraphemes_handle_surrogates_combining_marks_zwj_and_flags() {
        // Surrogate pairs (😀 = U+1F600, 2 UTF-16 code units).
        assertEquals(2, PostShareFormatter.graphemeCount("😀😃"))
        assertEquals("😀", PostShareFormatter.takeGraphemes("😀😃", 1))

        // Combining diacritic (e + combining acute accent U+0301).
        assertEquals(1, PostShareFormatter.graphemeCount("e\u0301"))
        assertEquals("e\u0301", PostShareFormatter.takeGraphemes("e\u0301x", 1))

        // Arabic harakat / combining marks attach to base letters.
        assertEquals(5, PostShareFormatter.graphemeCount("مَرْحَبًا"))
        assertEquals("مَرْ", PostShareFormatter.takeGraphemes("مَرْحَبًا", 2))

        // Variation selector + keycap enclosing mark.
        assertEquals(1, PostShareFormatter.graphemeCount("❤\uFE0F"))
        assertEquals(1, PostShareFormatter.graphemeCount("1\uFE0F\u20E3"))

        // Skin tone modifier + ZWJ sequences.
        assertEquals(1, PostShareFormatter.graphemeCount("👋🏽"))
        assertEquals(1, PostShareFormatter.graphemeCount("👨\u200D👩\u200D👧\u200D👦"))
        assertEquals(1, PostShareFormatter.graphemeCount("👩🏽\u200D💻"))
        assertEquals(1, PostShareFormatter.graphemeCount("🏳\uFE0F\u200D🌈"))

        // Regional indicator flag pairs: 2 flags = 2 graphemes (not 1 or 4).
        assertEquals(2, PostShareFormatter.graphemeCount("🇪🇬🇺🇸"))
        assertEquals("🇪🇬", PostShareFormatter.takeGraphemes("🇪🇬🇺🇸", 1))

        // CRLF is a single grapheme cluster.
        assertEquals(3, PostShareFormatter.graphemeCount("a\r\nb"))
    }

    @Test
    fun format_truncation_never_splits_emoji_clusters_mid_sequence() {
        val family = "👨\u200D👩\u200D👧\u200D👦"
        val longEmojiAnswer = family.repeat(50)
        // Budget floor = 40 (hfnum = 20); question empty => 37 graphemes + "...".
        val formatted =
            PostShareFormatter.format(
                question = null,
                answer = longEmojiAnswer,
                urlLength = 500,
            )
        assertEquals("${family.repeat(37)}...", formatted)
        assertTrue(PostShareFormatter.graphemeCount(formatted) == 40)
    }
}

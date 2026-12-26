package me.onvo.domain.play

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The rules of `present` in apps/api/src/modules/play/rooms.ts. */
class RoomNicknameTest {
    @Test
    fun `keeps names that are allowed`() {
        val names =
            listOf(
                "Mira" to "Mira",
                "  Mira   K  " to "Mira K",
                "ميرا" to "ميرا",
                "7" to "7",
                "🎮" to "🎮",
                "e\u0301" to "\u00E9",
                "a".repeat(24) to "a".repeat(24),
            )
        for ((typed, kept) in names) assertEquals(kept, RoomNickname.cleaned(typed), typed)
    }

    @Test
    fun `refuses what the service refuses`() {
        val names =
            listOf("", "   ", "@mira", "a\nb", "a\u200Bb", "a\u202Eb", "a\u2028b", "a\uD83Cb", "***", "#", "a".repeat(25), "🎮".repeat(13))
        for (typed in names) assertNull(RoomNickname.cleaned(typed), typed)
    }
}

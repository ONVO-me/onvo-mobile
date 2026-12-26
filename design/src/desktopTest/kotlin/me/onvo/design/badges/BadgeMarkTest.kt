package me.onvo.design.badges

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** The rule must give the same seals as `AccountBadges` on the web. */
class BadgeMarkTest {
    @Test
    fun `an account without anything has no seal`() = assertEquals(emptyList(), BadgeMark.marks())

    @Test
    fun memberships() {
        assertEquals(listOf(BadgeMark(BadgeArtwork.Plus)), BadgeMark.marks(membership = "plus"))
        assertEquals(listOf(BadgeMark(BadgeArtwork.Plus)), BadgeMark.marks(hasPlus = true))
        assertEquals(listOf(BadgeMark(BadgeArtwork.Creator)), BadgeMark.marks(membership = "creator", hasPlus = true))
    }

    @Test
    fun `a creator may pick other artwork for the same meaning`() {
        for (artwork in listOf(BadgeArtwork.Arcade, BadgeArtwork.Plus)) {
            assertEquals(
                listOf(BadgeMark(artwork, BadgeMeaning.Creator)),
                BadgeMark.marks(membership = "creator", creatorStyle = artwork.wireName),
            )
        }
    }

    @Test
    fun `only creators have a style and nobody can pick the staff seal`() {
        assertEquals(listOf(BadgeMark(BadgeArtwork.Plus)), BadgeMark.marks(membership = "plus", creatorStyle = "crown"))
        assertEquals(emptyList(), BadgeMark.marks(creatorStyle = "crown"))
        for (style in listOf("onvo", "next-year")) {
            assertEquals(listOf(BadgeMark(BadgeArtwork.Creator)), BadgeMark.marks(membership = "creator", creatorStyle = style))
        }
    }

    @Test
    fun `listed seals come first and appear once`() {
        assertEquals(
            listOf(BadgeMark(BadgeArtwork.Onvo), BadgeMark(BadgeArtwork.Plus)),
            BadgeMark.marks(membership = "plus", badges = listOf("onvo", "plus", "onvo")),
        )
        assertEquals(
            listOf(BadgeMark(BadgeArtwork.Onvo), BadgeMark(BadgeArtwork.Crown, BadgeMeaning.Creator)),
            BadgeMark.marks(membership = "creator", creatorStyle = "crown", badges = listOf("onvo")),
        )
    }

    @Test
    fun `verification shows only without another seal`() {
        assertEquals(listOf(BadgeMark.Verified), BadgeMark.marks(isVerified = true))
        assertEquals(listOf(BadgeMark(BadgeArtwork.Plus)), BadgeMark.marks(membership = "plus", isVerified = true))
        assertEquals(listOf(BadgeMark.Verified), BadgeMark.marks(badges = listOf("unknown"), isVerified = true))
        assertNotEquals(BadgeMark.Verified, BadgeMark(BadgeArtwork.Plus))
    }
}

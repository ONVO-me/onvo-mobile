package me.onvo.domain.stories

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import me.onvo.domain.people.Author

class StoryRulesTest {
    private val now = Instant.parse("2026-12-25T00:00:00Z")

    private fun story(
        id: Int,
        user: String,
        hoursAgo: Int = 1,
        seen: Boolean = false,
        ends: Int = 24,
    ) = Story(
        id = "$id",
        user = Author(user, user),
        createdAt = now - hoursAgo.hours,
        expiresAt = now + ends.hours,
        seen = seen,
    )

    @Test
    fun onePersonIsOneRing() {
        val tray =
            StoryTray(
                persistentListOf(
                    story(5, "maya", hoursAgo = 1),
                    story(4, "me"),
                    story(3, "leo", ends = 0),
                    story(2, "maya", hoursAgo = 3, seen = true),
                    story(1, "blocked"),
                ),
            )
        val rings = tray.rings(me = "me", blocked = setOf("blocked"), now = now)
        assertEquals("me", rings.own?.id)
        assertEquals(listOf("maya"), rings.others.map { it.id })
        assertEquals(listOf("2", "5"), rings.order(rings.others.single()))
        assertEquals(
            "5",
            rings.others
                .single()
                .start.id,
        )
        assertEquals(listOf("4"), rings.order(checkNotNull(rings.own)))
    }

    @Test
    fun storiesOfTheSameMomentKeepTheirNumberOrder() {
        assertEquals(listOf("9", "10"), listOf(story(10, "a"), story(9, "a")).oldestFirst().map { it.id })
    }

    @Test
    fun theAddressOfAGameIsNotPartOfTheWords() {
        val link = "https://onvo.me/games/mosslight"
        val caption = StoryCaption.of("Come and play\n$link")
        assertEquals("Come and play", caption.text)
        assertEquals("mosslight", caption.game?.id)
        assertEquals("Come and play\n$link", StoryCaption.joined(caption.text, caption.link))
        assertNull(StoryCaption.of("Come and play").game)
        assertNull(StoryCaption.joined("  "))
        assertEquals(StoryParcel.MAX_CAPTION - 2 - 1 - link.length, StoryCaption.left("Hi", link))
    }
}

package me.onvo.domain.people

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PeopleRulesTest {
    private fun person(
        username: String,
        name: String? = null,
        followed: Boolean = false,
    ) = Author(id = username, username = username, displayName = name, isFollowing = followed)

    @Test
    fun theBestMatchComesFirst() {
        val people =
            listOf(
                person("zed", "Tom Mayer"),
                person("anna", "Maya Lin"),
                person("friend", "Someone", followed = true),
                person("mayan"),
                person("maya"),
                person("other"),
            )
        assertEquals(listOf("maya", "mayan", "friend", "anna", "zed", "other"), PeopleSearch.ranked(people, " @Maya").map { it.username })
    }

    @Test
    fun findsNamesWithoutTheirAccents() {
        val people = listOf(person("a", "José Álvarez"), person("b", "Joseph"), person("c", "أحمد"))
        assertEquals(listOf("a", "b"), PeopleSearch.filtered(people, "jose").map { it.username })
        assertEquals(listOf("c"), PeopleSearch.filtered(people, "أحمد").map { it.username })
        assertEquals(people, PeopleSearch.filtered(people, "  "))
    }

    @Test
    fun aLinkOpensOnlyPagesAndMail() {
        fun open(
            url: String,
            type: LinkType = LinkType.GitHub,
        ) = ProfileLink("1", type, url).destination
        assertEquals("https://github.com/isla", open("https://github.com/isla"))
        assertEquals("https://github.com/isla", open("@isla"))
        assertEquals("https://example.org:8080/me", open("example.org:8080/me"))
        assertEquals("mailto:me@example.org", open("me@example.org", LinkType.Email))
        listOf(
            "",
            "https://github.com/",
            "javascript:alert(1)",
            "intent://scan/#Intent;end",
            "file:///data/data",
            "https://github.com@example.org",
            "github.com@example.org",
            "https://exa mple.org",
            "https:/\\example.org",
        ).forEach { assertNull(open(it), it) }
    }
}

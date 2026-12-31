package me.onvo.feature.profile.edit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.domain.account.AccountDetails
import me.onvo.domain.account.AccountLink
import me.onvo.domain.account.ProfileUpdate
import me.onvo.domain.people.LinkType
import me.onvo.domain.people.ProfileHeader

class ProfileDraftTest {
    private fun draft(vararg links: AccountLink) = ProfileDraft.of(
        AccountDetails(
            id = "1",
            username = "you",
            displayName = "You",
            bio = "Hi",
            interests = persistentListOf("gaming"),
            links = links.toList().toImmutableList(),
        ),
    )

    @Test
    fun onlyWhatChangedIsSent() {
        val old = draft()
        assertFalse(old.differs(old))
        assertFalse(old.withBio("  Hi  ").differs(old), "outer space is not a change")
        val new = old.withBio("Hello")
        assertEquals(ProfileUpdate(bio = "Hello"), new.update(old))
        assertFalse(new.changesLinks(old))
    }

    @Test
    fun profileVisibilityChangesIndependently() {
        val old = ProfileDraft.of(AccountDetails(id = "1", showCountry = false, showRoom = false))
        assertEquals(ProfileUpdate(showRoom = true), old.copy(showRoom = true).update(old))
        assertEquals(ProfileUpdate(showCountry = true), old.copy(showCountry = true).update(old))
    }

    @Test
    fun anEmptiedTextIsSentAsEmpty() {
        val old = draft()
        assertEquals(ProfileUpdate(bio = ""), old.withBio("").update(old))
    }

    @Test
    fun theLimitsCountLikeTheServer() {
        assertEquals(60, draft().withDisplayName("a".repeat(61)).displayName.length)
        assertEquals(60, draft().withDisplayName("🎮".repeat(40)).displayName.length)
        assertEquals("a".repeat(59), draft().withDisplayName("a".repeat(59) + "🎮").displayName, "an emoji is never cut in half")
        val family = "👨‍👩‍👧"
        assertEquals("a".repeat(55), draft().withDisplayName("a".repeat(55) + family).displayName, "nor a joined one")
    }

    @Test
    fun photos() {
        val old = draft()
        assertEquals(ProfileUpdate(clearAvatar = true), old.copy(photo = ProfileDraft.Photo.Removed).update(old))
        val update =
            old
                .copy(
                    photo = ProfileDraft.Photo.Uploaded("7"),
                    headerUpload = "8",
                    header = ProfileHeader.Image,
                ).update(old)
        assertEquals("7", update.avatarUploadId)
        assertEquals("8", update.headerUploadId)
        assertEquals("image", update.header)
        assertNull(update.clearAvatar)
    }

    @Test
    fun linksKeepTheirTitlesAndUnknownKinds() {
        val old =
            draft(
                AccountLink("gh", "https://github.com/you", "Code", id = "1"),
                AccountLink("zz", "https://new.example/you", "New", id = "2"),
            )
        val added = old.addLink(LinkType.Instagram)
        assertFalse(added.changesLinks(old), "nobody filled it in yet")
        val new = added.changeLink(added.links[2].key, "https://instagram.com/you")
        assertEquals(
            listOf(
                AccountLink("gh", "https://github.com/you", "Code"),
                AccountLink("zz", "https://new.example/you", "New"),
                AccountLink("ig", "https://instagram.com/you"),
            ),
            new.storedLinks,
        )
        assertTrue(new.changesLinks(old))
        assertFalse(LinkType.Instagram in new.unusedLinks)
        assertFalse(LinkType.GitHub in new.unusedLinks)
        assertEquals(new, new.addLink(LinkType.GitHub), "one for each network")
    }

    @Test
    fun anAddressHasToBeUsable() {
        val draft = draft().addLink(LinkType.GitHub)
        val key = draft.links[0].key
        val cases =
            mapOf(
                "javascript:alert(1)" to true,
                "onvo://x" to true,
                "https://" to true,
                "" to false,
                "github.com/x" to false,
                "https://github.com/x" to false,
                "octo" to false,
            )
        for ((text, isInvalid) in cases) assertEquals(isInvalid, draft.changeLink(key, text).links[0].isInvalid, text)
        assertEquals(
            "https://github.com/x",
            draft
                .changeLink(key, "github.com/x")
                .storedLinks
                .single()
                .url,
        )
        assertEquals(
            "https://github.com/octo",
            draft
                .changeLink(key, "@octo")
                .storedLinks
                .single()
                .url,
        )
        assertTrue(draft.changeLink(key, "https://").hasInvalidLinks)
    }

    @Test
    fun linksChangePlacesAroundOnesThatAreNotShown() {
        val draft =
            draft(
                AccountLink("gh", "https://github.com/a", id = "1"),
                AccountLink("zz", "https://new.example/a", id = "2"),
                AccountLink("ig", "https://instagram.com/a", id = "3"),
                AccountLink("yt", "https://youtube.com/@a", id = "4"),
            )

        fun ProfileDraft.order() = links.map { it.key }
        assertEquals(listOf("2", "3", "1", "4"), draft.moveLink("1", 1).order())
        assertEquals(listOf("3", "1", "2", "4"), draft.moveLink("3", -1).order())
        assertEquals(draft, draft.moveLink("1", -1))
        assertEquals(draft, draft.moveLink("4", 1))
        assertTrue(draft.moveLink("1", 1).changesLinks(draft), "the order is part of the list")
    }

    @Test
    fun twelveInterestsAndOnesFromElsewhere() {
        val full = ProfileDraft.topics(emptyList()).filter { it != "gaming" }.fold(draft()) { draft, topic -> draft.toggleInterest(topic) }
        assertEquals(12, full.interests.size)
        assertEquals(full, full.toggleInterest("chess"))
        assertEquals("chess", ProfileDraft.topics(listOf("chess")).last())
        assertFalse(full.toggleInterest("gaming").interests.contains("gaming"))
    }
}

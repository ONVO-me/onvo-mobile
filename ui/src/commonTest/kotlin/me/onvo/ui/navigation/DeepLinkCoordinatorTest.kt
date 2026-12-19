package me.onvo.ui.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import me.onvo.domain.navigation.DeepLink
import me.onvo.domain.navigation.DeepLinkTarget

class DeepLinkCoordinatorTest {
    @Test
    fun defers_cold_start_recipient_scoped_push_until_status_loads() {
        val link = DeepLink(target = DeepLinkTarget.Thread(postId = "51", messageId = "29"), recipientId = "1")
        assertEquals(DeepLinkResolution.Defer, resolveDeepLink(link, currentUserId = null))
        assertEquals(DeepLinkResolution.Defer, resolveDeepLink(link, currentUserId = ""))
    }

    @Test
    fun drops_push_when_recipient_id_does_not_match_current_user() {
        val link = DeepLink(target = DeepLinkTarget.Question(messageId = "42"), recipientId = "1")
        assertEquals(DeepLinkResolution.Drop, resolveDeepLink(link, currentUserId = "2"))
    }

    @Test
    fun delivers_all_deep_link_targets_to_exact_ios_tabs_and_routes() {
        assertEquals(
            DeepLinkResolution.NavigateTab(Notifications, listOf(Thread(postId = "51", messageId = "29"))),
            resolveDeepLink(DeepLink(DeepLinkTarget.Thread("51", "29"), recipientId = "1"), currentUserId = "1"),
        )
        assertEquals(
            DeepLinkResolution.NavigateTab(Notifications, listOf(Profile(username = "maya"))),
            resolveDeepLink(DeepLink(DeepLinkTarget.Profile("maya")), currentUserId = "1"),
        )
        assertEquals(
            DeepLinkResolution.NavigateTab(Inbox, listOf(Question(messageId = "42"))),
            resolveDeepLink(DeepLink(DeepLinkTarget.Question("42"), recipientId = "1"), currentUserId = "1"),
        )
        assertEquals(
            DeepLinkResolution.NavigateTab(Inbox, listOf(DirectMessages, DirectThread(userId = "7", username = "noah"))),
            resolveDeepLink(DeepLink(DeepLinkTarget.Dm("7", "noah"), recipientId = "1"), currentUserId = "1"),
        )
        assertEquals(
            DeepLinkResolution.OpenStory(storyId = "story-9"),
            resolveDeepLink(DeepLink(DeepLinkTarget.Story("story-9"), recipientId = "1"), currentUserId = "1"),
        )
        assertEquals(
            DeepLinkResolution.NavigateTab(Discover, listOf(Category(slug = "movies"))),
            resolveDeepLink(DeepLink(DeepLinkTarget.Category("movies")), currentUserId = "1"),
        )
        assertEquals(
            DeepLinkResolution.NavigateTab(ProfileTab, listOf(Bookmarks)),
            resolveDeepLink(DeepLink(DeepLinkTarget.Bookmarks), currentUserId = "1"),
        )
        assertEquals(
            DeepLinkResolution.NavigateTab(Notifications, emptyList()),
            resolveDeepLink(DeepLink(DeepLinkTarget.Notifications), currentUserId = "1"),
        )
    }
}

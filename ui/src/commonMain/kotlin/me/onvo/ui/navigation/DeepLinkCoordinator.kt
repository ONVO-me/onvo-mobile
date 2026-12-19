package me.onvo.ui.navigation

import me.onvo.domain.navigation.DeepLink
import me.onvo.domain.navigation.DeepLinkParser
import me.onvo.domain.navigation.DeepLinkTarget

/**
 * Pure routing decision for an inbound [DeepLink] against the currently loaded signed-in user id.
 *
 * Mirrors iOS `AppShell.consumePending()`:
 * - Cold start: if [DeepLink.recipientId] is present and [currentUserId] has not loaded yet from
 *   `GET /v3/auth/status`, return [Defer] so the link remains queued until status arrives.
 * - Cross-account guard: if `recipientId != currentUserId`, return [Drop] (discard silently).
 * - Otherwise map [DeepLink.target] to the exact tab + pushed routes or full-screen story overlay.
 */
sealed interface DeepLinkResolution {
    /** Wait for `GET /v3/auth/status` to populate `currentUserId` before consuming. */
    data object Defer : DeepLinkResolution

    /** Discard because the link targets another account. */
    data object Drop : DeepLinkResolution

    /** Switch to [tab] and replace its pushed stack with [pushedRoutes]. */
    data class NavigateTab(
        val tab: OnvoRoute,
        val pushedRoutes: List<OnvoRoute>,
    ) : DeepLinkResolution

    /** Present the full-screen story deep-link viewer for [storyId]. */
    data class OpenStory(
        val storyId: String,
    ) : DeepLinkResolution
}

fun resolveDeepLink(
    link: DeepLink,
    currentUserId: String?,
): DeepLinkResolution {
    if (link.recipientId != null && currentUserId.isNullOrBlank()) {
        return DeepLinkResolution.Defer
    }
    if (!DeepLinkParser.shouldDeliver(link, currentUserId)) {
        return DeepLinkResolution.Drop
    }
    return when (val target = link.target) {
        is DeepLinkTarget.Thread ->
            DeepLinkResolution.NavigateTab(
                tab = Notifications,
                pushedRoutes = listOf(Thread(postId = target.postId, messageId = target.messageId)),
            )
        is DeepLinkTarget.Profile ->
            DeepLinkResolution.NavigateTab(
                tab = Notifications,
                pushedRoutes = listOf(Profile(username = target.usernameOrId)),
            )
        is DeepLinkTarget.Question ->
            DeepLinkResolution.NavigateTab(
                tab = Inbox,
                pushedRoutes = listOf(Question(messageId = target.messageId)),
            )
        is DeepLinkTarget.Dm ->
            DeepLinkResolution.NavigateTab(
                tab = Inbox,
                pushedRoutes =
                    listOf(
                        DirectMessages,
                        DirectThread(
                            userId = target.userId,
                            username = target.username.takeIf { it.isNotBlank() },
                        ),
                    ),
            )
        is DeepLinkTarget.Story -> DeepLinkResolution.OpenStory(storyId = target.storyId)
        is DeepLinkTarget.Category ->
            DeepLinkResolution.NavigateTab(
                tab = Discover,
                pushedRoutes = listOf(Category(slug = target.slug)),
            )
        DeepLinkTarget.Bookmarks ->
            DeepLinkResolution.NavigateTab(
                tab = ProfileTab,
                pushedRoutes = listOf(Bookmarks),
            )
        DeepLinkTarget.Notifications ->
            DeepLinkResolution.NavigateTab(
                tab = Notifications,
                pushedRoutes = emptyList(),
            )
    }
}

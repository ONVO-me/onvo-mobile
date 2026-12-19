package me.onvo.domain.navigation

/**
 * A parsed deep link from a push notification tap or incoming URL.
 *
 * When [recipientId] is non-null, delivery must be gated against the currently
 * signed-in user id via [DeepLinkParser.shouldDeliver].
 */
data class DeepLink(
    val target: DeepLinkTarget,
    val recipientId: String? = null,
)

/**
 * In-app destination targeted by a push notification or deep-link URL.
 */
sealed interface DeepLinkTarget {
    data class Thread(
        val postId: String,
        val messageId: String? = null,
    ) : DeepLinkTarget

    data class Profile(
        val usernameOrId: String,
    ) : DeepLinkTarget

    data class Question(
        val messageId: String,
    ) : DeepLinkTarget

    data class Dm(
        val userId: String,
        val username: String = "",
    ) : DeepLinkTarget

    data class Story(
        val storyId: String,
    ) : DeepLinkTarget

    data class Category(
        val slug: String,
    ) : DeepLinkTarget

    data object Bookmarks : DeepLinkTarget

    data object Notifications : DeepLinkTarget
}

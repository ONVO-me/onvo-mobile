package me.onvo.ui.feature.share

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import me.onvo.presentation.feature.share.ShareCardCacheKey

/** Whether the card represents a Q&A post or a user profile. */
enum class ShareCardKind {
    Post,
    Profile,
}

/**
 * The content rendered onto a share card — independent of which template draws it.
 * Mirrors iOS `ShareCardData.swift`.
 */
@Immutable
data class ShareCardData(
    val kind: ShareCardKind,
    val displayName: String,
    val username: String,
    val verified: Boolean = false,
    /** Author's avatar (answerer / profile owner). */
    val avatar: ImageBitmap? = null,
    /** Real ONVO Guest avatar that asked the question; null shows a neutral guest glyph. */
    val guestAvatar: ImageBitmap? = null,
    /** Answer body (posts) or bio/tagline (profiles). */
    val headline: String? = null,
    /** Anonymous question (Q&A posts). */
    val question: String? = null,
    /** Optional source URLs carried for deterministic render cache keys. */
    val avatarUrl: String? = null,
    val guestAvatarUrl: String? = null,
) {
    val hasQuestion: Boolean
        get() = !question.isNullOrEmpty()

    val initial: String
        get() = displayName.firstOrNull()?.uppercaseChar()?.toString() ?: "?"

    val handle: String
        get() = "@$username"

    val footer: String
        get() = "onvo.me/$username"

    fun toCacheKey(
        template: ShareCardTemplate,
        localeCode: String,
    ): ShareCardCacheKey =
        ShareCardCacheKey(
            templateId = template.rawValue,
            isProfile = kind == ShareCardKind.Profile,
            displayName = displayName,
            username = username,
            verified = verified,
            headline = headline,
            question = question,
            avatarUrl = avatarUrl,
            guestAvatarUrl = guestAvatarUrl,
            hasAvatarBitmap = avatar != null,
            hasGuestAvatarBitmap = guestAvatar != null,
            localeCode = localeCode,
        )
}

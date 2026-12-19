package me.onvo.data.auth

import kotlinx.collections.immutable.persistentListOf
import me.onvo.domain.feature.profile.CurrentUser
import me.onvo.domain.feature.profile.SocialLinkKind
import me.onvo.domain.feature.profile.User
import me.onvo.domain.feature.profile.UserCounts
import me.onvo.domain.feature.profile.UserPermissions
import me.onvo.domain.feature.profile.UserSettings
import me.onvo.domain.repository.AppDialog
import me.onvo.domain.repository.AppStatus
import me.onvo.domain.repository.StatusCounts
import me.onvo.domain.repository.StatusUser
import me.onvo.domain.repository.WebModal

internal fun StatusV3Dto.toAppStatus(): AppStatus = AppStatus(
    user = StatusUser(
        id = user.id,
        username = user.username?.removePrefix("@"),
        displayName = user.displayName,
        avatarUrl = user.avatarUrl,
        isVerified = user.isVerified,
        emailVerified = user.emailVerified,
        plusActive = user.plusActive,
    ),
    counts = StatusCounts(
        unreadNotifications = counts.unreadNotifications,
        pendingFollowRequests = counts.pendingFollowRequests,
        unreadMessages = counts.unreadMessages,
        pendingInbox = counts.pendingInbox,
        archived = counts.archived,
        sent = counts.sent,
    ),
    vuse = vuse,
    guestAvatarUrl = guestAvatarUrl,
    webModal = webModal?.takeIf { it.id.isNotBlank() && it.url.isNotBlank() }?.let { modal ->
        WebModal(
            id = modal.id,
            url = modal.url,
            title = modal.title,
            showHeader = modal.showHeader,
            manualClose = modal.manualClose,
            showCloseAfter = modal.showCloseAfter,
        )
    },
    dialog = dialog?.takeIf { it.id.isNotBlank() }?.let { dlg ->
        AppDialog(
            id = dlg.id,
            title = dlg.title,
            body = dlg.body,
            buttonLabel = dlg.buttonLabel,
            buttonUrl = dlg.buttonUrl,
            dismissible = dlg.dismissible,
        )
    },
)

/**
 * Strip the leading `@` from a username if present. RN's `/v2/auth/check`
 * returns `@l1911l` while `/v2/auth/login.data.username` returns `l1911l`.
 * Normalize to no-prefix at the domain boundary.
 */
private fun String?.stripAtPrefix(): String = this?.removePrefix("@").orEmpty()

/**
 * onvo-new-api: build a domain [CurrentUser] from `GET /v3/auth/status`'s `data` payload.
 *
 * The `/v3` status user is THIN — it carries id, username, display_name, avatar_url, is_verified,
 * email_verified, plus_active and two unread counts only. Everything else the legacy [User] model
 * has (bio, follower/following counts, social links, cover, follow flags, …) has no source here, so
 * we fill sensible defaults/zeros. `display_name` maps to [User.fullName]; `plus_active` drives
 * [User.hasPlus] + [UserPermissions]; counts come from `unread_notifications` / `unread_messages`.
 */
internal fun StatusV3Dto.toCurrentUser(): CurrentUser {
    val statusUser = user
    val domainUser =
        User(
            id = statusUser.id,
            username = statusUser.username.stripAtPrefix(),
            fullName = statusUser.displayName.orEmpty(),
            firstName = "",
            bio = "",
            avatarUrl = statusUser.avatarUrl,
            coverUrl = null,
            isVerified = statusUser.isVerified,
            hasPlus = statusUser.plusActive,
            postsCount = 0,
            followersCount = "0",
            followingCount = "0",
            socialLinks = persistentListOf(),
            isBlocked = false,
            isMuted = false,
            isFollowing = false,
            isFollowedBy = false,
        )
    return CurrentUser(
        user = domainUser,
        email = "",
        phone = null,
        permissions =
            UserPermissions(
                canPostStory = statusUser.plusActive,
                canSendAnonymousReply = statusUser.plusActive,
                canExtendMedia = statusUser.plusActive,
                isPlusSubscriber = statusUser.plusActive,
            ),
        counts =
            UserCounts(
                messages = counts.unreadMessages,
                archives = 0,
                sent = 0,
                notifications = counts.unreadNotifications + counts.pendingFollowRequests,
            ),
        settings =
            UserSettings(
                onlyRegisteredCanMessage = false,
                onlyVerifiedCanMessage = false,
                filterProfanity = false,
                countryFilter = null,
                hideStoryViews = false,
                notifyOnNewQuestion = true,
                notifyOnFollower = true,
                notifyOnReply = true,
                notifyOnRecommendation = true,
                notifyOnStoryLike = true,
                notifyOnStoryView = true,
            ),
    )
}

/**
 * Map an RN `link.t` shortcode (`SocialIcons.jsx:64-81`) to the canonical
 * [SocialLinkKind]. Unknown shortcodes fall back to [SocialLinkKind.Website]
 * so we never drop a row — the UI renders a placeholder for unmapped kinds.
 */
internal fun String?.toSocialLinkKind(): SocialLinkKind = when (this?.lowercase()) {
    "tw", "twitter", "x" -> SocialLinkKind.Twitter
    "ig", "instagram" -> SocialLinkKind.Instagram
    "tk", "tiktok" -> SocialLinkKind.TikTok
    "yt", "youtube" -> SocialLinkKind.YouTube
    "sn", "snapchat" -> SocialLinkKind.Snapchat
    "dc", "discord" -> SocialLinkKind.Discord
    "fb", "facebook" -> SocialLinkKind.Facebook
    "ln", "linkedin" -> SocialLinkKind.LinkedIn
    "gh", "github" -> SocialLinkKind.GitHub
    "rd", "reddit" -> SocialLinkKind.Reddit
    "pt", "pinterest" -> SocialLinkKind.Pinterest
    "sp", "spotify" -> SocialLinkKind.Spotify
    "sc", "soundcloud" -> SocialLinkKind.SoundCloud
    "wa", "whatsapp" -> SocialLinkKind.WhatsApp
    "bh", "behance" -> SocialLinkKind.Behance
    "an", "anghami" -> SocialLinkKind.Anghami
    "gm", "email" -> SocialLinkKind.Email
    else -> SocialLinkKind.Website
}

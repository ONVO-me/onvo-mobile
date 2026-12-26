package me.onvo.domain.feature.profile

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/** Public-facing user — the signed-in profile + every other-user profile share this shape. */
data class User(
    val id: String,
    val username: String,
    val fullName: String,
    /** RN `firstname` (nickname). Separate from [fullName]; used in the profile edit nickname field. */
    val firstName: String,
    val bio: String,
    val avatarUrl: String?,
    val coverUrl: String?,
    val isVerified: Boolean,
    val hasPlus: Boolean,
    val postsCount: Int,
    /**
     * Pre-formatted follower/following counts as the backend ships them under `user.cnt`
     * (e.g. "1.2K") — RN renders these verbatim (`components/profile/Header.jsx:91,97`).
     * They are display STRINGS, not integers, to preserve the server's abbreviation.
     */
    val followersCount: String,
    val followingCount: String,
    val socialLinks: ImmutableList<SocialLink>,
    val isBlocked: Boolean,
    val isMuted: Boolean,
    val isFollowing: Boolean,
    val isFollowedBy: Boolean,
    val isPrivate: Boolean = false,
    val followRequested: Boolean = false,
    val country: String? = null,
) {
    companion object {
        val EMPTY =
            User(
                id = "",
                username = "",
                fullName = "",
                firstName = "",
                bio = "",
                avatarUrl = null,
                coverUrl = null,
                isVerified = false,
                hasPlus = false,
                postsCount = 0,
                followersCount = "0",
                followingCount = "0",
                socialLinks = persistentListOf(),
                isBlocked = false,
                isMuted = false,
                isFollowing = false,
                isFollowedBy = false,
            )
    }
}

data class SocialLink(
    val kind: SocialLinkKind,
    val handle: String,
)

/**
 * Social-link providers the profile header shows as 22dp tinted glyphs.
 *
 * RN parity (`components/profile/SocialIcons.jsx:64-81`): RN keys provider
 * shorthands like `tw`/`ig`/`yt` to `socialIcons` lookups. The KMP layer
 * stores a higher-fidelity enum so we can switch on the brand explicitly.
 * Unknown providers fall to [Website], so this enum stays small.
 */
enum class SocialLinkKind {
    Twitter,
    Instagram,
    TikTok,
    YouTube,
    Snapchat,
    Discord,
    Facebook,
    LinkedIn,
    GitHub,
    Reddit,
    Pinterest,
    Spotify,
    SoundCloud,
    WhatsApp,
    Behance,
    Anghami,
    Website,
    Email,
}

/** Signed-in user — superset of public User with private fields. */
data class CurrentUser(
    val user: User,
    val email: String,
    val phone: String?,
    val permissions: UserPermissions,
    val settings: UserSettings,
    /** Per-tab unread counts driven from RN `userData.data.counts`. Drives badge pills. */
    val counts: UserCounts = UserCounts(),
)

/** RN `data.counts` from `/v2/auth/login` + `/v2/status`. */
data class UserCounts(
    val messages: Int = 0,
    val archives: Int = 0,
    val sent: Int = 0,
    val notifications: Int = 0,
)

data class UserPermissions(
    val canPostStory: Boolean,
    val canSendAnonymousReply: Boolean,
    val canExtendMedia: Boolean,
    val isPlusSubscriber: Boolean,
)

data class UserSettings(
    val onlyRegisteredCanMessage: Boolean,
    val onlyVerifiedCanMessage: Boolean,
    val filterProfanity: Boolean,
    val countryFilter: String?,
    val hideStoryViews: Boolean,
    val notifyOnNewQuestion: Boolean,
    val notifyOnFollower: Boolean,
    val notifyOnReply: Boolean,
    val notifyOnRecommendation: Boolean,
    val notifyOnStoryLike: Boolean,
    val notifyOnStoryView: Boolean,
)

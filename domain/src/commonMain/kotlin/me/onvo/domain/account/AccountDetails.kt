package me.onvo.domain.account

import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import me.onvo.domain.people.Affiliation
import me.onvo.domain.people.LookCategory
import me.onvo.domain.people.ProfileLook
import me.onvo.domain.people.ProfileSkin

/** The own account as the settings show it. */
data class AccountDetails(
    val id: String,
    val username: String? = null,
    val email: String? = null,
    val emailVerified: Boolean = false,
    /** The ways to sign in besides the password. */
    val providers: Set<SignInProvider> = emptySet(),
    val phone: String? = null,
    val displayName: String? = null,
    val givenName: String? = null,
    /** Only the account settings can read a birth date. */
    val birthDate: String? = null,
    val showGender: Boolean = true,
    val profileSetupRequired: Boolean = false,
    val gender: String? = null,
    /** Null when the account has no photo of its own. */
    val avatarUrl: String? = null,
    val bio: String? = null,
    /** ISO code of two letters. */
    val country: String? = null,
    val interests: ImmutableList<String> = persistentListOf(),
    val isVerified: Boolean = false,
    val plusActive: Boolean = false,
    val membershipBadge: String? = null,
    val creatorBadge: String? = null,
    val storyRing: String? = null,
    val badges: ImmutableList<String> = persistentListOf(),
    val isBusiness: Boolean = false,
    val affiliation: Affiliation? = null,
    /** Optional public profile language override; null follows the account language. */
    val profileLanguage: String? = null,
    /** Active server-defined public page skin wire name (`"classic"`, `"gamer"`, ...). */
    val skin: String = "classic",
    /** "game", "none" or "image". */
    val header: String = "game",
    val headerUrl: String? = null,
    val showCountry: Boolean = false,
    /** Shows the public room this person is in on their profile. */
    val showRoom: Boolean = false,
    val createdAt: Instant? = null,
    val links: ImmutableList<AccountLink> = persistentListOf(),
    /** Server-rendered previews of public page looks (`GET /v3/settings` -> `profile_looks`). */
    val looks: ImmutableList<ProfileLook> = persistentListOf(),
    /** Server-curated categories ordering looks (`GET /v3/settings` -> `look_categories`). */
    val lookCategories: ImmutableList<LookCategory> = persistentListOf(),
) {
    val profileSkin: ProfileSkin get() = ProfileSkin(skin)
}

/** A link of the own profile. [type] is the short name of the service, such as "ig". */
data class AccountLink(
    val type: String,
    val url: String,
    val title: String? = null,
    val id: String? = null,
) {
    companion object {
        const val MAX_COUNT = 20
    }
}

/** What to change on the profile. A field that stays null keeps its value. */
data class ProfileUpdate(
    val displayName: String? = null,
    val givenName: String? = null,
    val bio: String? = null,
    /** The file ID of a finished upload of the kind `avatar`. */
    val avatarUploadId: String? = null,
    /** True takes the photo away. */
    val clearAvatar: Boolean? = null,
    val interests: List<String>? = null,
    val skin: String? = null,
    val header: String? = null,
    /** The file ID of a finished upload of the kind `header`. */
    val headerUploadId: String? = null,
    val smallAvatar: Boolean? = null,
    val showCountry: Boolean? = null,
    val showGender: Boolean? = null,
    val gender: String? = null,
    val birthDate: String? = null,
    val showRoom: Boolean? = null,
    val country: String? = null,
    val profileLanguage: String? = null,
    /** True clears any saved public profile language override (`"profile_language": null`). */
    val clearProfileLanguage: Boolean = false,
) {
    val isEmpty: Boolean get() = this == ProfileUpdate()

    companion object {
        const val MAX_INTERESTS = 12
    }
}

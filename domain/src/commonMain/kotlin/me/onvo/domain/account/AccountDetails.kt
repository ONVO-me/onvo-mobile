package me.onvo.domain.account

import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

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
    /** The app offers "male", "female" and "other". Null when it was never set. */
    val gender: String? = null,
    /** Null when the account has no photo of its own. */
    val avatarUrl: String? = null,
    val bio: String? = null,
    /** ISO code of two letters. */
    val country: String? = null,
    val interests: ImmutableList<String> = persistentListOf(),
    val isVerified: Boolean = false,
    val plusActive: Boolean = false,
    /** "classic" or "gamer". */
    val skin: String = "classic",
    /** "game", "none" or "image". */
    val header: String = "game",
    val headerUrl: String? = null,
    val smallAvatar: Boolean = false,
    val showCountry: Boolean = false,
    /** Shows the public room this person is in on their profile. */
    val showRoom: Boolean = false,
    val createdAt: Instant? = null,
    val links: ImmutableList<AccountLink> = persistentListOf(),
)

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
    val showRoom: Boolean? = null,
    val country: String? = null,
) {
    val isEmpty: Boolean get() = this == ProfileUpdate()

    companion object {
        const val MAX_INTERESTS = 12
    }
}

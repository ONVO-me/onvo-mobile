package me.onvo.domain.people

/** Changes of the own profile. A field that stays null keeps its value. */
data class ProfileUpdate(
    val displayName: String? = null,
    val givenName: String? = null,
    val bio: String? = null,
    /** The file id of a finished upload of the kind `Avatar`. */
    val avatarUploadId: String? = null,
    /** True takes the photo away. */
    val clearAvatar: Boolean? = null,
    val preferredCategories: List<String>? = null,
    val skin: ProfileSkin? = null,
    val header: ProfileHeader? = null,
    /** The file id of a finished upload of the kind `Header`. */
    val headerUploadId: String? = null,
    val smallAvatar: Boolean? = null,
    val showCountry: Boolean? = null,
    val showRoom: Boolean? = null,
    /** ISO 3166-1 alpha-2. */
    val country: String? = null,
) {
    val isEmpty: Boolean get() = this == ProfileUpdate()

    companion object {
        const val MAX_INTERESTS = 12
    }
}

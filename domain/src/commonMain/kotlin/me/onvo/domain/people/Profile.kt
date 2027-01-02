package me.onvo.domain.people

import kotlin.jvm.JvmInline
import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf

/** Open identifier for a server-defined public page look (`"classic"`, `"gamer"`, or any newer server skin). */
@JvmInline
value class ProfileSkin(
    val wire: String,
) {
    companion object {
        val Classic = ProfileSkin("classic")
        val Gamer = ProfileSkin("gamer")

        fun of(wire: String?): ProfileSkin? = wire?.trim()?.takeIf { it.isNotEmpty() }?.let(::ProfileSkin)
    }
}

/** Multilingual text map returned by the server for looks, categories, and chat themes. */
data class LocalizedWords(
    val texts: ImmutableMap<String, String> = persistentMapOf(),
) {
    fun own(language: String): String? {
        texts[language]?.takeIf { it.isNotBlank() }?.let { return it }
        val base = language.substringBefore('-').lowercase()
        return texts[base]?.takeIf { it.isNotBlank() }
    }

    fun shown(language: String): String =
        own(language)
            ?: texts["en"]?.takeIf { it.isNotBlank() }
            ?: texts.entries.minByOrNull { it.key }?.value.orEmpty()

    val all: Collection<String> get() = texts.values
}

/**
 * One way the public page can look: preview pictures of this account's public page rendered by
 * the server (`GET /v3/settings` -> `profile_looks` or `GET /v3/users/:id` -> `profile_look`).
 */
data class ProfileLook(
    val skin: ProfileSkin,
    val name: LocalizedWords = LocalizedWords(),
    val about: LocalizedWords = LocalizedWords(),
    val image: Picture,
    val linkImage: Picture? = null,
    val storyImage: Picture? = null,
    val motion: Picture? = null,
    val previewUrl: String? = null,
    val moods: ImmutableList<String> = persistentListOf(),
    val isPlus: Boolean = false,
) {
    data class Picture(
        val url: String,
        val width: Double = 0.0,
        val height: Double = 0.0,
    ) {
        val ratio: Float get() = if (width > 0.0 && height > 0.0) (width / height).toFloat() else 0.8f
    }

    enum class Place(
        val wire: String,
    ) {
        Page("page"),
        Link("link"),
        Story("story"),
    }

    val imageUrl: String get() = image.url
    val ratio: Float get() = image.ratio

    fun picture(place: Place): Picture? = when (place) {
        Place.Page -> image
        Place.Link -> linkImage
        Place.Story -> storyImage
    }

    val places: List<Place>
        get() = buildList {
            add(Place.Page)
            if (linkImage != null) add(Place.Link)
            if (storyImage != null) add(Place.Story)
        }

    fun name(language: String): String = name.shown(language)

    fun about(language: String): String = about.shown(language)

    /** A member keeps using their currently saved look even if Plus expires. */
    fun isLocked(
        hasPlus: Boolean,
        current: ProfileSkin?,
    ): Boolean = isPlus && !hasPlus && skin != current
}

/** Server-curated category grouping looks in `AllLooks` (`GET /v3/settings` -> `look_categories`). */
data class LookCategory(
    val id: String,
    val name: LocalizedWords = LocalizedWords(),
    val looks: ImmutableList<ProfileSkin> = persistentListOf(),
)

/** What stands at the top of a profile. */
enum class ProfileHeader(
    val wire: String,
) {
    None("none"),

    /** The game the creator pinned, if any. */
    Game("game"),
    Image("image"),
}

data class Profile(
    /** The person as lists show them, with the relationship filled in. */
    val author: Author,
    val status: Status = Status.Active,
    val givenName: String? = null,
    val country: String? = null,
    val gender: String? = null,
    val tagline: String? = null,
    val plusActive: Boolean = false,
    /** Public profile display language resolved by the server (`profile_language` override or owner's account language). */
    val profileLanguage: String? = null,
    val skin: ProfileSkin = ProfileSkin.Classic,
    /** Preview card for this member's active public page look (`profile_look`). */
    val look: ProfileLook? = null,
    val header: ProfileHeader = ProfileHeader.Game,
    val headerUrl: String? = null,
    /** A story the viewer can open. */
    val storyId: String? = null,
    val createdAt: Instant? = null,
    val links: ImmutableList<ProfileLink> = persistentListOf(),
    val counts: Counts = Counts(),
    val isPrivate: Boolean = false,
    /** The viewer blocked this account. The API calls it muted. */
    val isBlocked: Boolean = false,
) {
    enum class Status { Active, Suspended, Deactivated, Deleted }

    data class Counts(
        val followers: Int = 0,
        val following: Int = 0,
        /** Own posts and answers. */
        val posts: Int = 0,
    )

    /** What the viewer gets to see below the header. */
    enum class Access { Open, Blocked, Locked, Requested }

    val id: String get() = author.id
    val username: String get() = author.username
    val name: String get() = author.name
    val avatarUrl: String? get() = author.avatarUrl
    val avatarUrlLarge: String? get() = author.avatarUrlLarge
    val isVerified: Boolean get() = author.isVerified
    val bio: String? get() = author.bio
    val follow: FollowState get() = author.follow
    val isAvailable: Boolean get() = status == Status.Active

    fun access(isSelf: Boolean): Access = when {
        isSelf -> Access.Open
        isBlocked -> Access.Blocked
        !isPrivate || follow == FollowState.Following -> Access.Open
        follow == FollowState.Requested -> Access.Requested
        else -> Access.Locked
    }

    /** Shows a tap at once, and the answer of the server after it. */
    fun with(next: FollowState): Profile {
        if (next == follow) return this
        val change =
            when {
                next == FollowState.Following -> 1
                follow == FollowState.Following -> -1
                else -> 0
            }
        return copy(
            author = author.with(next),
            counts = counts.copy(followers = (counts.followers + change).coerceAtLeast(0)),
            // Only private accounts answer with a request.
            isPrivate = isPrivate || next == FollowState.Requested,
        )
    }
}

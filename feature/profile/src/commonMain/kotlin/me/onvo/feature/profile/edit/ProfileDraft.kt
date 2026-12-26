package me.onvo.feature.profile.edit

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.format.clippedTo
import me.onvo.domain.account.AccountDetails
import me.onvo.domain.account.AccountLink
import me.onvo.domain.account.AccountPreferences
import me.onvo.domain.account.ProfileUpdate
import me.onvo.domain.people.LinkType
import me.onvo.domain.people.ProfileHeader
import me.onvo.domain.people.ProfileLink
import me.onvo.domain.people.ProfileSkin
import me.onvo.domain.posts.Category

/** The own profile while it is edited. Only what differs from the loaded one is ever sent. */
@Immutable
data class ProfileDraft(
    val username: String = "",
    val displayName: String = "",
    val givenName: String = "",
    val bio: String = "",
    val interests: ImmutableList<String> = persistentListOf(),
    val skin: ProfileSkin = ProfileSkin.Classic,
    val header: ProfileHeader = ProfileHeader.Game,
    /** The file of a cover that was uploaded here. */
    val headerUpload: String? = null,
    val photo: Photo = Photo.Kept,
    val smallAvatar: Boolean = false,
    /** ISO code of two letters. */
    val country: String? = null,
    val showCountry: Boolean = false,
    val showRoom: Boolean = false,
    val links: ImmutableList<Link> = persistentListOf(),
    /** New followers need an approval. Null while the preferences are not known. */
    val isPrivate: Boolean? = null,
    /** The artwork a Creator shows next to the name. Null is the standard one. */
    val creatorBadge: String? = null,
) {
    @Immutable
    sealed interface Photo {
        data object Kept : Photo

        data object Removed : Photo

        data class Uploaded(
            val id: String,
        ) : Photo
    }

    /** @property type is raw, because a kind this version does not know has to survive saving. */
    @Immutable
    data class Link(
        val key: String,
        val type: String,
        val url: String,
        val title: String? = null,
    ) {
        val kind: LinkType? get() = LinkType.of(type)

        /** Nothing typed after the address of the network. */
        val isEmpty: Boolean get() = url.isBlank() || url.trim() == kind?.prefix

        val destination: String? get() = kind?.let { ProfileLink(key, it, url, title).destination }

        val isInvalid: Boolean get() = kind != null && !isEmpty && destination == null

        internal val stored: AccountLink
            get() {
                val text = url.trim()
                // The web opens what is stored, so an address needs its beginning.
                val isWhole = kind == null || "://" in text || text.startsWith("mailto:", ignoreCase = true)
                return AccountLink(type, if (isWhole) text else destination ?: text, title)
            }
    }

    /** Pasted names come with an @ and spaces around them. */
    fun withUsername(text: String) = copy(username = text.trim().trim('@').trim())

    // The server cuts longer texts without a word, so they are never typed.

    fun withDisplayName(text: String) = copy(displayName = text.clippedTo(Limit.DISPLAY_NAME))

    fun withGivenName(text: String) = copy(givenName = text.clippedTo(Limit.GIVEN_NAME))

    fun withBio(text: String) = copy(bio = text.clippedTo(Limit.BIO))

    // Interests

    val canAddInterest: Boolean get() = interests.size < ProfileUpdate.MAX_INTERESTS

    fun toggleInterest(topic: String): ProfileDraft = when {
        topic in interests -> copy(interests = interests.filter { it != topic }.toImmutableList())
        canAddInterest -> copy(interests = (interests + topic).toImmutableList())
        else -> this
    }

    // Links

    /** One link for each network. */
    val unusedLinks: List<LinkType>
        get() {
            if (links.size >= AccountLink.MAX_COUNT) return emptyList()
            val used = links.mapTo(HashSet()) { it.type }
            return LinkType.entries.filter { it.wire !in used }
        }

    fun addLink(type: LinkType): ProfileDraft {
        if (type !in unusedLinks) return this
        return copy(links = (links + Link(key = "new-${type.wire}", type = type.wire, url = type.prefix)).toImmutableList())
    }

    fun changeLink(
        key: String,
        url: String,
    ) = copy(links = links.map { if (it.key == key) it.copy(url = url) else it }.toImmutableList())

    fun removeLink(key: String) = copy(links = links.filter { it.key != key }.toImmutableList())

    /** Moves past the neighbour that is on screen. Kinds nobody sees here keep their place. */
    fun moveLink(
        key: String,
        by: Int,
    ): ProfileDraft {
        val shown = links.filter { it.kind != null }
        val from = shown.indexOfFirst { it.key == key }
        val target = shown.getOrNull(from + by)
        if (from < 0 || by == 0 || target == null) return this
        val moving = shown[from]
        val rest = links.filter { it.key != key }
        val place = rest.indexOfFirst { it.key == target.key } + if (by > 0) 1 else 0
        return copy(links = rest.toMutableList().apply { add(place, moving) }.toImmutableList())
    }

    val hasInvalidLinks: Boolean get() = links.any(Link::isInvalid)

    /** The whole list, because the server replaces it. A link nobody filled in is left out. */
    val storedLinks: List<AccountLink> get() = links.filter { it.kind == null || !it.isEmpty }.map(Link::stored)

    // Changes

    /** What belongs to the profile itself. The name, the links and the preferences are saved on their own. */
    fun update(from: ProfileDraft): ProfileUpdate = ProfileUpdate(
        displayName = changed(from) { displayName.trim() },
        givenName = changed(from) { givenName.trim() },
        bio = changed(from) { bio.trim() },
        avatarUploadId = (photo as? Photo.Uploaded)?.id.takeIf { photo != from.photo },
        clearAvatar = true.takeIf { photo == Photo.Removed && photo != from.photo },
        interests = interests.takeIf { it.toSet() != from.interests.toSet() },
        skin = changed(from) { skin.wire },
        header = changed(from) { header.wire },
        headerUploadId = headerUpload.takeIf { it != from.headerUpload },
        smallAvatar = changed(from) { smallAvatar },
        country = changed(from) { country },
        showCountry = changed(from) { showCountry },
        showRoom = changed(from) { showRoom },
    )

    fun changesLinks(from: ProfileDraft): Boolean = storedLinks.map { it.copy(id = null) } != from.storedLinks.map { it.copy(id = null) }

    fun differs(from: ProfileDraft): Boolean = !update(from).isEmpty ||
        changesLinks(from) ||
        hasInvalidLinks ||
        username != from.username ||
        isPrivate != from.isPrivate ||
        creatorBadge != from.creatorBadge

    private fun <T> changed(
        from: ProfileDraft,
        value: ProfileDraft.() -> T,
    ): T? = value().takeIf { it != from.value() }

    object Limit {
        const val DISPLAY_NAME = 60
        const val GIVEN_NAME = 30
        const val BIO = 280
    }

    companion object {
        fun of(
            account: AccountDetails,
            preferences: AccountPreferences? = null,
        ): ProfileDraft = ProfileDraft(
            username = account.username.orEmpty(),
            displayName = account.displayName.orEmpty(),
            givenName = account.givenName.orEmpty(),
            bio = account.bio.orEmpty(),
            interests = account.interests,
            skin = ProfileSkin.entries.firstOrNull { it.wire == account.skin } ?: ProfileSkin.Classic,
            header = ProfileHeader.entries.firstOrNull { it.wire == account.header } ?: ProfileHeader.Game,
            smallAvatar = account.smallAvatar,
            country = account.country?.uppercase(),
            showCountry = account.showCountry,
            showRoom = account.showRoom,
            links =
                account.links
                    .mapIndexed { index, link -> Link(link.id ?: "$index", link.type, link.url, link.title) }
                    .toImmutableList(),
            isPrivate = preferences?.isPrivate,
            creatorBadge = preferences?.creatorBadge,
        )

        /** Everything on offer, and whatever else was chosen elsewhere. */
        fun topics(chosen: List<String>): List<String> {
            val offered = Category.entries.map(Category::slug)
            return offered + chosen.filter { it !in offered }
        }
    }
}

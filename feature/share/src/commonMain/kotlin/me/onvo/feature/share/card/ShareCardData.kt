package me.onvo.feature.share.card

import androidx.compose.runtime.Immutable
import me.onvo.core.format.OnvoFormat
import me.onvo.core.format.TextDirection
import me.onvo.design.badges.BadgeMark
import me.onvo.navigation.ShareItem

/** What a card says. The template decides only how it looks. */
@Immutable
internal data class ShareCardData(
    val kind: Kind,
    val name: String,
    val username: String,
    val marks: List<BadgeMark>,
    val avatarUrl: String?,
    /** The picture ONVO shows for people who ask without a name. */
    val guestAvatarUrl: String?,
    /** The answer or the post, or the bio of a profile. */
    val headline: String?,
    val question: String?,
    /** "onvo.me". */
    val host: String,
) {
    enum class Kind { Post, Profile, Question }

    /** The large text. A question on its own takes that place. */
    val lead: String? get() = if (kind == Kind.Question) question else headline

    val initial: String get() = name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"

    /** An address keeps its order inside Arabic text. */
    val handle: String get() = OnvoFormat.leftToRight("@$username")
    val footer: String get() = OnvoFormat.leftToRight("$host/$username")

    /** A card is read on its own, so it follows the direction of its text and not that of the app. */
    val isRtl: Boolean get() = TextDirection.isRtl(lead ?: question ?: name)

    companion object {
        fun of(
            item: ShareItem,
            guestAvatarUrl: String?,
            site: String,
        ): ShareCardData = ShareCardData(
            kind =
                when (item.kind) {
                    // A story is shared as its address only, see [ShareItem.hasCard].
                    ShareItem.Kind.Post, ShareItem.Kind.Story -> Kind.Post
                    ShareItem.Kind.Question -> Kind.Question
                    ShareItem.Kind.Profile, ShareItem.Kind.MessageLink -> Kind.Profile
                },
            name = item.author.name,
            username = item.author.username,
            marks =
                BadgeMark.marks(
                    membership = item.author.membershipBadge,
                    creatorStyle = item.author.creatorBadge,
                    badges = item.author.badges,
                    isVerified = item.author.isVerified,
                ),
            avatarUrl = item.author.avatarUrlLarge ?: item.author.avatarUrl,
            guestAvatarUrl = guestAvatarUrl,
            headline = item.text?.trim()?.ifEmpty { null },
            question = item.question?.trim()?.ifEmpty { null },
            host = site.substringAfter("://").trimEnd('/'),
        )
    }
}

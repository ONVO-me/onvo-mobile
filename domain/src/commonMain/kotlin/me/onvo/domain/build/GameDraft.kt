package me.onvo.domain.build

import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import me.onvo.domain.games.GameManifest

/** The Store review of one immutable build. */
data class GameReview(
    val version: Int,
    /** Null for a decision that this version of the app does not know. It is not an approval. */
    val decision: Decision?,
    val issues: ImmutableList<Issue> = persistentListOf(),
    val reviewedAt: Instant? = null,
    val note: String? = null,
    val submittedAt: Instant? = null,
) {
    enum class Decision(
        val wire: String,
    ) {
        Pending("pending"),
        Approved("approved"),
        ChangesRequested("changes_requested"),
        ;

        companion object {
            fun of(wire: String?): Decision? = entries.firstOrNull { it.wire == wire }
        }
    }

    /**
     * One thing to fix: `title`, `description`, `cover` or the files, which are called `archive`.
     * A text of a translation has the language in front, as in `ar.title`.
     */
    data class Issue(
        val id: String,
    ) {
        val field: String get() = id.substringAfter('.')
        val language: String? get() = if ('.' in id) id.substringBefore('.') else null
    }
}

/** A private address that plays one build without the Store. */
data class GamePlayLink(
    /** `link_` and 40 hex digits. Works as a game ID for the page, the player and rooms. */
    val id: String,
    val version: Int,
    val guests: Boolean,
)

/** One uploaded version, with the listing it was uploaded with. */
data class GameBuild(
    val game: String,
    /** Unique inside one project. */
    val version: Int,
    val sha256: String,
    val createdAt: Instant? = null,
    val manifest: GameManifest = GameManifest(),
    val review: GameReview? = null,
    val creator: String? = null,
    val storeStatus: String? = null,
)

/** Who would notice a new release. Null means that the room service did not answer. */
data class GameImpact(
    /** Send it back when publishing, so that nobody else's release is overwritten. */
    val live: Int?,
    val players: Int?,
    val rooms: Int?,
)

/** What people in rooms get when a new version comes out. */
enum class UpdateNotice(
    val wire: String,
) {
    /** They can finish, and change when they want. */
    Notify("notify"),

    /** Their game restarts after a countdown. */
    Reload("reload"),
}

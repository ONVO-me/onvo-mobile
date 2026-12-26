package me.onvo.domain.build

import me.onvo.domain.games.GameID
import me.onvo.domain.games.GameLimits
import me.onvo.domain.games.GameManifest
import me.onvo.domain.games.GameText

/**
 * A project that does not exist yet.
 *
 * @property id permanent. Keep the same one for a second try, so that it can not make two games.
 */
data class NewGame(
    val listing: GameManifest,
    val id: String = GameID.new(listing.title),
)

/** One image of a listing in its new order. */
sealed interface GameImage {
    /** Its place in the images that the server has now. */
    data class Existing(
        val index: Int,
    ) : GameImage

    /** The ID of a finished upload of the kind `UploadKind.GameImage`. */
    data class Uploaded(
        val fileId: String,
    ) : GameImage
}

/**
 * An edit of a listing. Only what changed is sent, so that an option this version of the app does
 * not know keeps its value.
 */
data class GameEdit(
    /** What the edit is based on. The server refuses it when somebody saved another one since. */
    val base: Project,
    val listing: GameManifest = base.listing,
    /** All images in their new order, or null to leave them alone. */
    val gallery: List<GameImage>? = null,
) {
    /** The server refuses an edit that changes nothing. */
    val isEmpty: Boolean get() = gallery == null && listing.copy(images = base.listing.images) == base.listing
}

/** Why the server would refuse a listing. Publishing checks more. */
sealed interface ListingProblem {
    data class Title(
        val language: String,
    ) : ListingProblem

    data class Description(
        val language: String,
    ) : ListingProblem

    data object Capacity : ListingProblem

    data object MinPlayers : ListingProblem
}

val GameManifest.problems: List<ListingProblem>
    get() = buildList {
        val texts = listOf(defaultLocale to GameText(title, description)) + translations.entries.sortedBy { it.key }.map { it.key to it.value }
        for ((language, text) in texts) {
            // Outer spaces count here: the server checks before it trims.
            if (text.title.isBlank() || text.title.length > GameLimits.title) add(ListingProblem.Title(language))
            if (text.description.length > GameLimits.description) add(ListingProblem.Description(language))
        }
        if (capacity !in (if (online) GameLimits.onlineCapacity else GameLimits.seats)) add(ListingProblem.Capacity)
        if (minPlayers !in 1..(if (online) capacity.coerceAtLeast(1) else 1)) add(ListingProblem.MinPlayers)
    }

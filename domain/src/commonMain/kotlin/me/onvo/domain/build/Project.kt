package me.onvo.domain.build

import kotlin.time.Instant
import me.onvo.domain.games.GameManifest

/**
 * A creator's own game: the listing as it would be published next, and where versions of it can be
 * played.
 */
data class Project(
    val id: String,
    val listing: GameManifest,
    /** The number of the newest version, 0 before the first one. */
    val latest: Int = 0,
    /** The version in the Store. Null while the game is not published. */
    val live: Int? = null,
    /** Exactly as the server wrote it, because an edit has to send it back. */
    val updatedAt: String = "",
    /** The check of the newest version. */
    val review: GameReview? = null,
    val link: GamePlayLink? = null,
    /** The listing differs from the one of the newest version. Null while unknown. */
    val isListingChanged: Boolean? = null,
    /** Only right after publishing: how many people in rooms were told about the new version. */
    val notified: Int? = null,
    val pageUrl: String? = null,
) {
    val title: String get() = listing.title
    val cover: String? get() = listing.cover
    val updated: Instant? get() = Instant.parseOrNull(updatedAt)
    val isPublished: Boolean get() = live != null

    /**
     * Takes over the answer of a write. It says nothing about the link, the check and whether the
     * listing is ahead, and that does not mean that they are gone.
     */
    fun taking(answer: Project): Project = answer.copy(
        link = answer.link ?: link,
        review = answer.review ?: review.takeIf { answer.latest == latest },
        isListingChanged = answer.isListingChanged ?: isListingChanged,
    )

    sealed interface Status {
        /** @property behind the listing or a newer version is ahead of what players get. */
        data class Store(
            val version: Int,
            val behind: Boolean,
        ) : Status

        data class Link(
            val version: Int,
            val behind: Boolean,
        ) : Status

        data object Approved : Status

        data object ChangesRequested : Status

        data object Draft : Status
    }

    val status: Status
        get() {
            val isEdited = isListingChanged ?: false
            val decision = review?.decision
            return when {
                live != null -> Status.Store(live, behind = isEdited || live != latest)
                link != null -> Status.Link(link.version, behind = isEdited || link.version != latest)
                isEdited || decision == null -> Status.Draft
                decision == GameReview.Decision.Approved -> Status.Approved
                else -> Status.ChangesRequested
            }
        }

    enum class Place { Store, Link, Drafts }

    /** A game in the Store counts only there, even when it has a link too. */
    val place: Place
        get() =
            when {
                live != null -> Place.Store
                link != null -> Place.Link
                else -> Place.Drafts
            }

    /** The one thing the page suggests. */
    enum class NextStep { AddBuild, FixReview, CreateLink, UpdateStore, UpdateLink, Share }

    /** @param isCurrent the newest version has exactly the listing on screen. */
    fun nextStep(isCurrent: Boolean): NextStep = when {
        latest == 0 -> NextStep.AddBuild
        isCurrent && newestDecision == GameReview.Decision.ChangesRequested -> NextStep.FixReview
        live != null -> if (isCurrent && live == latest) NextStep.Share else NextStep.UpdateStore
        link == null -> NextStep.CreateLink
        else -> if (isCurrent && link.version == latest) NextStep.Share else NextStep.UpdateLink
    }

    /** Where the way into the Store stands. */
    enum class StoreStage { NeedsBuild, Published, Approved, ChangesRequested, NeedsUpdate, NeedsReview }

    fun storeStage(isCurrent: Boolean): StoreStage = when {
        latest == 0 -> StoreStage.NeedsBuild
        isCurrent && live == latest -> StoreStage.Published
        isCurrent && newestDecision == GameReview.Decision.Approved -> StoreStage.Approved
        isCurrent && newestDecision == GameReview.Decision.ChangesRequested -> StoreStage.ChangesRequested
        live != null -> StoreStage.NeedsUpdate
        else -> StoreStage.NeedsReview
    }

    private val newestDecision: GameReview.Decision? get() = review?.takeIf { it.version == latest }?.decision

    /** What one version of the game is right now. */
    enum class VersionState { StoreAndLink, Store, Link, Approved, ChangesRequested, Private }

    fun state(of: GameBuild): VersionState = when {
        live == of.version && link?.version == of.version -> VersionState.StoreAndLink
        live == of.version -> VersionState.Store
        link?.version == of.version -> VersionState.Link
        of.review?.decision == GameReview.Decision.Approved -> VersionState.Approved
        of.review?.decision == GameReview.Decision.ChangesRequested -> VersionState.ChangesRequested
        else -> VersionState.Private
    }

    /**
     * In the title, the permanent name or a translated title. Ignores case, accents and the short
     * vowels of Arabic.
     */
    fun matches(search: String): Boolean {
        val wanted = plainText(search)
        if (wanted.isEmpty()) return true
        return (listOf(listing.title, id) + listing.translations.values.map { it.title }).any { wanted in plainText(it) }
    }
}

/** Lower case, without accents, short vowels and the line that stretches Arabic words. */
internal expect fun plainText(text: String): String

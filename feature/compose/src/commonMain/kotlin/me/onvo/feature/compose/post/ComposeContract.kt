package me.onvo.feature.compose.post

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import me.onvo.domain.games.GameRef
import me.onvo.domain.media.CatalogPick
import me.onvo.domain.media.Gif
import me.onvo.domain.people.Author
import me.onvo.domain.posts.Category
import me.onvo.domain.posts.PostAudience
import me.onvo.feature.compose.logic.PostSpace
import me.onvo.feature.compose.logic.PublishProblem
import me.onvo.feature.compose.logic.SavedCard
import me.onvo.navigation.ComposeDraft

@Immutable
data class ComposeState(
    val me: Author? = null,
    /** Reading the last draft. It takes a moment, and nobody has to wait for it to type. */
    val isLoading: Boolean = true,
    val text: String = "",
    /** Grows when the text changed without the person typing it. The field takes it over then. */
    val textEdition: Int = 0,
    val audience: PostAudience = PostAudience.Public,
    val topic: Category? = null,
    val attachment: Attachment = Attachment.None,
    /** The post that is quoted. */
    val quote: QuotedCard? = null,
    val space: PostSpace = PostSpace.Plenty,
    /** The words on screen come from the last visit. */
    val isRestored: Boolean = false,
    /** Why this post did not go out the last time. */
    val problem: PublishProblem? = null,
    val asksAboutLeaving: Boolean = false,
    /** Other drafts, and posts that did not go out. */
    val drafts: ImmutableList<DraftRow> = persistentListOf(),
    val canPost: Boolean = false,
) {
    val isQuote: Boolean get() = quote != null

    /** Only a private account narrows "Everyone". */
    val isNarrowed: Boolean get() = !isQuote && audience == PostAudience.Public && me?.isPrivate == true
}

/** The one thing a post carries besides its text. */
@Immutable
sealed interface Attachment {
    data object None : Attachment

    /** A picture is made ready. */
    data object Loading : Attachment

    data class Picture(
        val path: String,
        val look: SavedCard.Picture.Look,
        val ratio: Float,
    ) : Attachment

    data class Game(
        val ref: GameRef,
    ) : Attachment

    data class Catalog(
        val pick: CatalogPick,
    ) : Attachment
}

@Immutable
data class QuotedCard(
    val author: Author? = null,
    val body: String? = null,
    val isLoading: Boolean = false,
    /** Deleted, or not for everybody. It can not be quoted. */
    val isGone: Boolean = false,
)

@Immutable
data class DraftRow(
    val id: String,
    val text: String,
    val savedAt: Long,
    val attachment: Attachment,
    val isQuote: Boolean,
    /** Null for a draft. */
    val problem: PublishProblem? = null,
)

sealed interface ComposeIntent {
    data class Open(
        val draft: ComposeDraft,
    ) : ComposeIntent

    data class Write(
        val text: String,
    ) : ComposeIntent

    /** A block of its own at the end of the words, such as code. */
    data class Insert(
        val block: String,
    ) : ComposeIntent

    data class ChooseAudience(
        val audience: PostAudience,
    ) : ComposeIntent

    data class ChooseTopic(
        val topic: Category?,
    ) : ComposeIntent

    /** A picture from the library, the camera, another app or the drawing board. */
    class AttachPicture(
        val bytes: ByteArray,
        val look: SavedCard.Picture.Look,
        val width: Int,
        val height: Int,
    ) : ComposeIntent

    data class AttachGif(
        val gif: Gif,
    ) : ComposeIntent

    data class AttachGame(
        val ref: GameRef,
    ) : ComposeIntent

    data class AttachCatalog(
        val pick: CatalogPick,
    ) : ComposeIntent

    data object RemoveAttachment : ComposeIntent

    /** Leaves only what the composer was opened with. */
    data object StartOver : ComposeIntent

    data class OpenDraft(
        val id: String,
    ) : ComposeIntent

    data class DeleteDraft(
        val id: String,
    ) : ComposeIntent

    data object RetryQuote : ComposeIntent

    data object Post : ComposeIntent

    /** The cross, or the way back. */
    data object Leave : ComposeIntent

    data object SaveAndLeave : ComposeIntent

    data object DiscardAndLeave : ComposeIntent

    data object KeepWriting : ComposeIntent

    /** The app goes to the background. */
    data object Pause : ComposeIntent
}

sealed interface ComposeEffect {
    data object Close : ComposeEffect

    /** The post is in line, and the composer closes. */
    data object Sent : ComposeEffect

    data class Say(
        val key: String,
    ) : ComposeEffect
}

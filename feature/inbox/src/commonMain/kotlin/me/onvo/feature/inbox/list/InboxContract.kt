package me.onvo.feature.inbox.list

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import me.onvo.core.error.AppError
import me.onvo.domain.chats.DirectChat
import me.onvo.domain.chats.GroupChat
import me.onvo.domain.chats.GroupLeaving
import me.onvo.domain.chats.InboxEntry
import me.onvo.domain.chats.InboxFilter
import me.onvo.domain.chats.MessageTagCount
import me.onvo.domain.people.Author
import me.onvo.domain.questions.Question

/** The rows of one place with everything around them. The inbox and its shelves share it. */
data class InboxListState(
    val phase: Phase = Phase.Loading,
    val rows: ImmutableList<InboxRowState> = persistentListOf(),
    /** Some rows are missing or may be old. */
    val hasProblem: Boolean = false,
    val isOffline: Boolean = false,
    /** Older rows are there to load. */
    val hasMore: Boolean = false,
    val isLoadingMore: Boolean = false,
    /** Somebody pulled the list down. */
    val isRefreshing: Boolean = false,
    /** Differs whenever the end of the list, still on screen, has to ask for more again. */
    val end: Any = Unit,
) {
    enum class Phase { Loading, Ready, Empty, Failed }
}

/** A question the inbox asks before something that can not be taken back. */
sealed interface InboxConfirmation {
    data class Delete(
        val question: Question,
    ) : InboxConfirmation

    data class Unsend(
        val question: Question,
    ) : InboxConfirmation

    data class Leave(
        val group: GroupChat,
        val meaning: GroupLeaving,
    ) : InboxConfirmation

    data class Block(
        val person: Author,
    ) : InboxConfirmation

    data class DeleteDirect(
        val person: Author,
    ) : InboxConfirmation

    data class Restore(
        val question: Question,
    ) : InboxConfirmation
}

/** What can be done to a row, by a swipe, in its menu or with TalkBack. */
sealed interface InboxRowIntent {
    data class Open(
        val row: InboxRowState,
    ) : InboxRowIntent

    data class SetMuted(
        val entry: InboxEntry,
        val muted: Boolean,
    ) : InboxRowIntent

    data class MarkRead(
        val entry: InboxEntry,
    ) : InboxRowIntent

    data class SetArchived(
        val question: Question,
        val archived: Boolean,
    ) : InboxRowIntent

    data class SetSenderBlocked(
        val question: Question,
        val blocked: Boolean,
    ) : InboxRowIntent

    data class Unblock(
        val person: Author,
    ) : InboxRowIntent

    /** Taking a question back belongs to ONVO Plus. Everybody else sees the plans. */
    data class AskUnsend(
        val question: Question,
    ) : InboxRowIntent

    /** Restoring an answered question back to the inbox belongs to ONVO Plus. */
    data class AskRestore(
        val question: Question,
    ) : InboxRowIntent

    /** Asks the server who owns the group first, because the words of the question depend on it. */
    data class AskLeave(
        val group: GroupChat,
    ) : InboxRowIntent

    data class Ask(
        val about: InboxConfirmation,
    ) : InboxRowIntent

    data object Confirm : InboxRowIntent

    data object Cancel : InboxRowIntent
}

/** What a row wants from the app around it. */
sealed interface InboxRowEffect {
    data class OpenDirect(
        val handle: String,
    ) : InboxRowEffect

    data class OpenGroup(
        val id: String,
    ) : InboxRowEffect

    data class OpenQuestion(
        val id: String,
    ) : InboxRowEffect

    data object OpenPlans : InboxRowEffect

    data object OpenRestorePlans : InboxRowEffect

    data object Restored : InboxRowEffect

    /** Can be undone from the toast. */
    data class Archived(
        val question: Question,
    ) : InboxRowEffect

    data class Muted(
        val entry: InboxEntry,
        val muted: Boolean,
    ) : InboxRowEffect

    data class SenderBlocked(
        val blocked: Boolean,
    ) : InboxRowEffect

    data class PersonBlocked(
        val username: String,
    ) : InboxRowEffect

    data object Unsent : InboxRowEffect

    /** The change was taken back. */
    data class Refused(
        val error: AppError,
    ) : InboxRowEffect
}

data class InboxState(
    val filter: InboxFilter = InboxFilter.All,
    val query: String = "",
    val list: InboxListState = InboxListState(),
    /** Newer rows wait above the reader. */
    val hasNews: Boolean = false,
    /** Accounts on ONVO that fit the search and have no chat among the rows. */
    val people: ImmutableList<Author> = persistentListOf(),
    val viewer: Author? = null,
    val archivedCount: Int = 0,
    val sentCount: Int = 0,
    val notificationCount: Int = 0,
    val requestCount: Int = 0,
    val filterRequests: Boolean = false,
    /** Blocked accounts, for the words of the menus. */
    val blocked: Set<String> = emptySet(),
    val hasPlus: Boolean = false,
    val confirmation: InboxConfirmation? = null,
    val tags: ImmutableList<MessageTagCount> = persistentListOf(),
    val selectedTag: String? = null,
    val feedbackChats: ImmutableList<DirectChat> = persistentListOf(),
    val isLoadingFeedback: Boolean = false,
) {
    val isSearching: Boolean get() = query.isNotBlank()
    val showsRequests: Boolean get() = requestCount > 0 || filterRequests || filter == InboxFilter.Requests
}

sealed interface InboxIntent {
    /** The list is on screen, or not any more. Only then it reads what changed. */
    data class Visible(
        val isVisible: Boolean,
    ) : InboxIntent

    data class Choose(
        val filter: InboxFilter,
    ) : InboxIntent

    data class SelectTag(
        val tag: String?,
    ) : InboxIntent

    data class Search(
        val query: String,
    ) : InboxIntent

    /** Back to all rows, from a search without a match. */
    data object ClearSearch : InboxIntent

    data object Refresh : InboxIntent

    data object Retry : InboxIntent

    data object LoadMore : InboxIntent

    /** The first row went off the screen, or came back. */
    data class AtTop(
        val isAtTop: Boolean,
    ) : InboxIntent

    data class Write(
        val person: Author,
    ) : InboxIntent

    data class Row(
        val intent: InboxRowIntent,
    ) : InboxIntent
}

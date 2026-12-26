package me.onvo.feature.stories.viewer

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.PersistentSet
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.persistentSetOf
import me.onvo.domain.people.Author
import me.onvo.domain.stories.Story

/** Why there is no story to show. */
enum class StoryAbsence { Unavailable, Failed, Offline }

/** What lies over the paused story. */
sealed interface StoryPanel {
    data object Menu : StoryPanel

    data object Comments : StoryPanel

    data class Activity(
        val showsLikes: Boolean,
    ) : StoryPanel

    data object Caption : StoryPanel

    data object Manage : StoryPanel
}

/** Asked before something that nobody can take back. */
enum class StoryQuestion { Delete, Block }

enum class ReplyProblem {
    /** Privacy settings, a block or words the server does not take. Never says which. */
    NotAccepted,
    Failed,
    Offline,
}

@Immutable
data class StoryViewerState(
    val me: Author? = null,
    /** Null until the story is found. */
    val playback: StoryPlayback? = null,
    val absence: StoryAbsence? = null,
    /** The stories around the one on screen. */
    val stories: PersistentMap<String, Story> = persistentMapOf(),
    /** Ended, deleted or not to be seen any more. */
    val over: PersistentSet<String> = persistentSetOf(),
    /** The art of shared games whose story has no picture of its own, by story. */
    val art: PersistentMap<String, String> = persistentMapOf(),
    /** The first story of the people next to the one on screen. */
    val before: StoryStop? = null,
    val after: StoryStop? = null,
    val panel: StoryPanel? = null,
    val question: StoryQuestion? = null,
    /** Answers that were not sent, by story. */
    val drafts: PersistentMap<String, String> = persistentMapOf(),
    val replyProblem: ReplyProblem? = null,
    /** The plan allows another own story next to the ones that run. */
    val canAdd: Boolean = false,
    /** The own story is being written to the photos of this device. */
    val isSaving: Boolean = false,
) {
    val isMember: Boolean get() = me != null
    val story: Story? get() = playback?.let { stories[it.current] }
    val draft: String get() = playback?.let { drafts[it.current] }.orEmpty()
    val isSending: Boolean get() = playback?.pauses?.contains(StoryPause.Sending) == true

    fun isOwn(story: Story): Boolean = me != null && story.user.id == me.id

    fun isOver(id: String): Boolean = id in over
}

sealed interface StoryViewerIntent {
    data object Load : StoryViewerIntent

    /** The picture can be seen, or there is none to wait for. */
    data class Ready(
        val id: String,
    ) : StoryViewerIntent

    /** It loads once more. */
    data object Reload : StoryViewerIntent

    data class Pause(
        val reason: StoryPause,
        val isOn: Boolean,
    ) : StoryViewerIntent

    data object Next : StoryViewerIntent

    data object Back : StoryViewerIntent

    data object NextPerson : StoryViewerIntent

    data object PreviousPerson : StoryViewerIntent

    data object ToggleLike : StoryViewerIntent

    data class Write(
        val text: String,
    ) : StoryViewerIntent

    data object SendReply : StoryViewerIntent

    /** Sends one sign at once, and leaves what was written alone. */
    data class React(
        val sign: String,
    ) : StoryViewerIntent

    /** Null closes what is open. */
    data class Show(
        val panel: StoryPanel?,
    ) : StoryViewerIntent

    /** A finger pushed the card up: what people said, or who looked. */
    data object OpenBelow : StoryViewerIntent

    data class Ask(
        val question: StoryQuestion?,
    ) : StoryViewerIntent

    data object Delete : StoryViewerIntent

    data object SavePicture : StoryViewerIntent
}

sealed interface StoryViewerEffect {
    data object Close : StoryViewerEffect

    /** [person] can be written to in their chat. */
    data class ReplySent(
        val person: Author,
    ) : StoryViewerEffect

    data class Tell(
        val news: StoryNews,
    ) : StoryViewerEffect
}

enum class StoryNews(
    val isGood: Boolean = false,
) {
    /** An answer came too late. */
    EndedBeforeReply,
    LikeFailed,
    TooFast,
    Offline,
    DeleteFailed,
    PictureSaved(isGood = true),
    PictureNotSaved,
    PictureNotAllowed,
}

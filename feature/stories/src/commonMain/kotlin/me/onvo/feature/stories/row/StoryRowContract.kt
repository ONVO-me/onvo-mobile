package me.onvo.feature.stories.row

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import me.onvo.core.stories.RingStyle
import me.onvo.domain.people.Author
import me.onvo.domain.stories.Story
import me.onvo.domain.stories.StoryPerson
import me.onvo.domain.stories.StoryPublishing

@Immutable
data class StoryRowState(
    /** Null for a guest. */
    val me: Author? = null,
    val isPlus: Boolean = false,
    val ownRingStyle: RingStyle? = null,
    val own: StoryPerson? = null,
    val others: ImmutableList<StoryPerson> = persistentListOf(),
    /** People at the end of the row, whose stories do not play by themselves. */
    val muted: ImmutableList<StoryPerson> = persistentListOf(),
    val isLoaded: Boolean = false,
    val hasFailed: Boolean = false,
    val isRetrying: Boolean = false,
    val publishing: StoryPublishing = StoryPublishing.Idle,
    /** The plan allows another own story next to the ones that run. */
    val canAdd: Boolean = false,
    /** The own story that is asked about. */
    val deleting: Story? = null,
) {
    val isPublishing: Boolean get() = publishing != StoryPublishing.Idle
    val isEmpty: Boolean get() = others.isEmpty() && muted.isEmpty()

    /** A guest has nothing to add, so an empty row says nothing to them. */
    val isVisible: Boolean get() = me != null || !isEmpty || (!isLoaded && !hasFailed)

    /** Everything that plays when this ring is tapped. The own stories and quiet people play alone. */
    fun order(person: StoryPerson): List<String> =
        (if (others.any { it.id == person.id }) others else listOf(person)).flatMap { someone -> someone.stories.map(Story::id) }

    /** How far the own story is, from 0 to 1. The last step has no length of its own. */
    val progress: Float?
        get() =
            when (publishing) {
                StoryPublishing.Idle -> null
                is StoryPublishing.Uploading -> publishing.share * 0.9f
                StoryPublishing.Sharing -> 0.95f
            }
}

sealed interface StoryRowIntent {
    /** The row came on screen, or the app is in front again. */
    data object Appear : StoryRowIntent

    data object Retry : StoryRowIntent

    data class Mute(
        val person: StoryPerson,
        val isMuted: Boolean,
    ) : StoryRowIntent

    /** Null keeps the story. */
    data class AskToDelete(
        val story: Story?,
    ) : StoryRowIntent

    data object Delete : StoryRowIntent
}

sealed interface StoryRowEffect {
    data object DeleteFailed : StoryRowEffect

    data class Muted(
        val person: StoryPerson,
    ) : StoryRowEffect
}

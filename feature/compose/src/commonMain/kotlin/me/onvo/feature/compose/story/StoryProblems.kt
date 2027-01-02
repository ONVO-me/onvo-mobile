package me.onvo.feature.compose.story

import me.onvo.core.text.Strings
import me.onvo.domain.stories.StoryProblem

/** Keeps why a story was not published in the file of the story. */
internal object StoryProblems {
    private val simple =
        listOf(
            StoryProblem.UploadFailed,
            StoryProblem.VideoUploadFailed,
            StoryProblem.VideoTooLarge,
            StoryProblem.VideoUnreadable,
            StoryProblem.Limit,
            StoryProblem.NeedsPlan,
            StoryProblem.RoomGone,
            StoryProblem.RoomClosed,
            StoryProblem.GameGone,
            StoryProblem.SoloOnly,
            StoryProblem.RoomsDown,
            StoryProblem.TooFast,
            StoryProblem.Offline,
            StoryProblem.Other,
        ).associateBy { it.toString() }

    fun write(problem: StoryProblem): String = when (problem) {
        is StoryProblem.PhotoFailed -> "photo:${problem.index}"
        is StoryProblem.TooMany -> "many:${problem.free}"
        else -> problem.toString()
    }

    fun read(text: String): StoryProblem {
        val number = text.substringAfter(':', "").toIntOrNull()
        return when {
            number != null && text.startsWith("photo") -> StoryProblem.PhotoFailed(number)
            number != null && text.startsWith("many") -> StoryProblem.TooMany(number)
            else -> simple[text] ?: StoryProblem.Other
        }
    }

    fun text(problem: StoryProblem): String = when (problem) {
        is StoryProblem.PhotoFailed -> Strings.text("stories.composer.photoUploadError", "n" to problem.index + 1)
        is StoryProblem.TooMany -> Strings.plural("stories.composer.tooMany", problem.free)
        else -> Strings.text(key(problem))
    }

    private fun key(problem: StoryProblem): String = when (problem) {
        StoryProblem.UploadFailed -> "stories.composer.uploadError"
        StoryProblem.VideoUploadFailed -> "stories.video.uploadError"
        StoryProblem.VideoTooLarge -> "stories.video.tooLarge"
        StoryProblem.VideoUnreadable -> "stories.video.openError"
        StoryProblem.Limit -> "stories.composer.limitUnknown"
        StoryProblem.NeedsPlan -> "stories.composer.needsPlan"
        StoryProblem.RoomGone -> "stories.composer.roomGone"
        StoryProblem.RoomClosed -> "stories.composer.roomClosed"
        StoryProblem.GameGone -> "stories.composer.gameGone"
        StoryProblem.SoloOnly -> "stories.composer.soloOnly"
        StoryProblem.RoomsDown -> "stories.composer.roomsDown"
        StoryProblem.TooFast -> "compose.problem.tooFast"
        StoryProblem.Offline -> "stories.composer.offline"
        else -> "stories.composer.error"
    }
}

/** Sending it again as it is can only work when time alone may help. */
internal val StoryProblem.canRetry: Boolean
    get() =
        !needsOtherGame &&
            this !is StoryProblem.TooMany &&
            this != StoryProblem.Limit &&
            this != StoryProblem.NeedsPlan &&
            this != StoryProblem.VideoTooLarge &&
            this != StoryProblem.VideoUnreadable

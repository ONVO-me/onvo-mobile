package me.onvo.feature.stories.viewer

import me.onvo.core.error.AppError
import me.onvo.core.result.EmptyResult
import me.onvo.domain.stories.Story

/** What the viewer needs from the rest of the app besides the stories themselves. */
interface StoryDesk {
    val isOnline: Boolean

    /** Sends a private message that answers the story. The same words never arrive twice. */
    suspend fun reply(
        story: Story,
        text: String,
    ): EmptyResult<AppError>

    /** The art of a shared game, for a story without a picture. */
    suspend fun art(story: Story): String?

    /** Writes a picture to the photos of this device. */
    suspend fun save(
        address: String,
        name: String,
    ): PictureSaving
}

enum class PictureSaving { Done, NotAllowed, Failed }

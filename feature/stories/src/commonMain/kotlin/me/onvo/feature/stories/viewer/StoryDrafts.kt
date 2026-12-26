package me.onvo.feature.stories.viewer

/**
 * Private answers that were begun and not sent. They wait for the person to come back to the
 * story, until the app ends or somebody else signs in.
 */
class StoryDrafts {
    private var owner: String? = null
    private val texts = mutableMapOf<String, String>()

    fun of(me: String): Map<String, String> {
        if (owner != me) texts.clear()
        owner = me
        return texts.toMap()
    }

    fun keep(
        me: String,
        story: String,
        text: String,
    ) {
        of(me)
        if (text.isEmpty()) texts.remove(story) else texts[story] = text
    }
}

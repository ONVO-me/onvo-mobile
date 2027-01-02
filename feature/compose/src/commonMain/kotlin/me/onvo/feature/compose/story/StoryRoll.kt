package me.onvo.feature.compose.story

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable
import me.onvo.domain.games.SharePlan
import me.onvo.domain.stories.StoryPlacement
import me.onvo.feature.compose.logic.SavedGame

/** One photo of a new story with what belongs to it. */
@Immutable
@Serializable
data class StoryPhoto(
    /** The name of its file. */
    val id: String,
    val caption: String = "",
    /** Goes out as an address at the end of the caption: a story holds a picture or a game, not both. */
    val game: SavedGame? = null,
    /** The whole photo over its blurred copy, not cut to the shape of the screen. */
    val fits: Boolean = false,
    /** What is in the frame. Null is its middle. */
    val part: PhotoPart? = null,
    /** Freeform placement once moved, zoomed or turned. Overrides [fits] and [part]. */
    val place: SavedPlacement? = null,
    /** Width through height. */
    val ratio: Float = 1f,
    val decor: StoryDecor = StoryDecor(),
) {
    val link: String? get() = game?.let { SharePlan(it.id, isMultiplayer = false).address() }

    /** Units that are left for words. Below zero there are too many. */
    val left: Int get() = StoryWords.left(caption, decor.mentions, link)

    val sentCaption: String? get() = StoryWords.joined(caption, decor.mentions, link)
}

/** Serializable counterpart of [StoryPlacement] stored inside story drafts and outbox parcels. */
@Immutable
@Serializable
data class SavedPlacement(
    val scale: Double = 1.0,
    val x: Double = 0.0,
    val y: Double = 0.0,
    val angle: Double = 0.0,
) {
    fun toDomain(): StoryPlacement = StoryPlacement(scale = scale, x = x, y = y, angle = angle)

    companion object {
        fun of(place: StoryPlacement): SavedPlacement =
            SavedPlacement(scale = place.scale, x = place.x, y = place.y, angle = place.angle)
    }
}

/** A part of a photo, in shares of its width and height. */
@Immutable
@Serializable
data class PhotoPart(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
)

/**
 * The photos of a new story in the order they will play. One of them is on the table: its frame,
 * words and game are the ones being changed.
 */
@Immutable
@Serializable
data class StoryRoll(
    val photos: List<StoryPhoto> = emptyList(),
    val selected: String? = null,
) {
    val count: Int get() = photos.size
    val isEmpty: Boolean get() = photos.isEmpty()
    val current: StoryPhoto? get() = photos.firstOrNull { it.id == selected }

    fun indexOf(id: String): Int = photos.indexOfFirst { it.id == id }

    /** Changes the photo on the table. */
    fun change(make: StoryPhoto.() -> StoryPhoto): StoryRoll = copy(photos = photos.map { if (it.id == selected) it.make() else it })

    /**
     * The first new one comes on the table, because it has no words yet.
     *
     * @param caption what was written before there was a photo.
     */
    fun add(
        new: List<StoryPhoto>,
        caption: String = "",
    ): StoryRoll {
        if (new.isEmpty()) return this
        val first = if (isEmpty) listOf(new.first().copy(caption = caption)) + new.drop(1) else new
        return StoryRoll(photos + first, first.first().id)
    }

    /** Another photo in the place of this one. Words, game and stickers stay. */
    fun replaceCurrent(
        id: String,
        ratio: Float,
    ): StoryRoll = change { copy(id = id, ratio = ratio, part = null, place = null) }.copy(selected = id)

    fun select(id: String): StoryRoll = if (indexOf(id) < 0) this else copy(selected = id)

    /** The neighbor comes on the table. */
    fun remove(id: String): StoryRoll {
        val index = indexOf(id)
        if (index < 0) return this
        val rest = photos.filterNot { it.id == id }
        val next = if (selected == id) rest.getOrNull(index.coerceAtMost(rest.size - 1))?.id else selected
        return StoryRoll(rest, next)
    }

    fun move(
        id: String,
        place: Int,
    ): StoryRoll {
        val index = indexOf(id)
        if (index < 0 || place !in photos.indices || place == index) return this
        return copy(photos = photos.toMutableList().also { it.add(place, it.removeAt(index)) })
    }
}

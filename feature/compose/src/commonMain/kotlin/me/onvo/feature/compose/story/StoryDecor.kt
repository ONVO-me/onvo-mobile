package me.onvo.feature.compose.story

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable
import me.onvo.feature.compose.store.Shelf

/** What was put on a picture. It becomes a part of it, because a story on the server is one picture. */
@Immutable
@Serializable
data class StoryDecor(
    /** The last one lies on top. */
    val stickers: List<Sticker> = emptyList(),
    /** What was drawn with the finger. It lies below the stickers. */
    val ink: List<InkLine> = emptyList(),
) {
    val isEmpty: Boolean get() = stickers.isEmpty() && ink.isEmpty()

    /** Changes a sticker, or adds a new one on top. */
    fun with(sticker: Sticker): StoryDecor {
        val index = stickers.indexOfFirst { it.id == sticker.id }
        if (index < 0) return if (stickers.size >= MOST) this else copy(stickers = stickers + sticker)
        return copy(stickers = stickers.toMutableList().also { it[index] = sticker })
    }

    fun without(id: String): StoryDecor = copy(stickers = stickers.filterNot { it.id == id })

    /** What is touched comes to the top. */
    fun raised(id: String): StoryDecor {
        val touched = stickers.firstOrNull { it.id == id } ?: return this
        return if (stickers.last() == touched) this else copy(stickers = stickers - touched + touched)
    }

    /** Names and addresses that a picture alone can not open. They go into the caption. */
    val mentions: List<String> get() = stickers.mapNotNull { it.reference }.distinct()

    companion object {
        const val MOST = 20
    }
}

/**
 * One line of a pen.
 *
 * @property width in units of a phone that is `StoryPainter.WIDE` units wide.
 * @property points x and y in turn, as shares of the width and height of the picture.
 */
@Immutable
@Serializable
data class InkLine(
    val tint: Sticker.Tint,
    val width: Float,
    val points: List<Float>,
    /** Light through which the picture still shows. */
    val isMarker: Boolean = false,
)

/**
 * Something on a story that can be moved, turned and resized.
 *
 * @property x the middle, as a share of the width of the picture. [y] is a share of its height.
 */
@Immutable
@Serializable
data class Sticker(
    val id: String = Shelf.newId(),
    val kind: Kind,
    val text: String,
    val detail: String? = null,
    /** The cover of a song, a film or a game. */
    val picture: String? = null,
    val face: Face = Face.Strong,
    val tint: Tint = Tint.White,
    val hasPlate: Boolean = false,
    val x: Float = 0.5f,
    val y: Float = 0.42f,
    val scale: Float = 1f,
    /** In degrees. */
    val rotation: Float = 0f,
) {
    enum class Kind { Text, Mention, Link, Song, Movie }

    /** The styles of a text. */
    enum class Face { Strong, Classic, Mono, Poster }

    enum class Tint(
        val ink: Long,
        /** For a text on a plate of this color. */
        val onPlate: Long,
    ) {
        White(0xFFFFFFFF, 0xFF0B0D08),
        Ink(0xFF0B0D08, 0xFFFFFFFF),
        Lemon(0xFFC8F552, 0xFF0B0D08),
        Coral(0xFFFF6B4A, 0xFFFFFFFF),
        Pink(0xFFFF5FA8, 0xFFFFFFFF),
        Violet(0xFF9B7BFF, 0xFFFFFFFF),
        Sky(0xFF4FB6FF, 0xFF0B0D08),
        Mint(0xFF45E0A0, 0xFF0B0D08),
    }

    val reference: String?
        get() =
            when (kind) {
                Kind.Mention -> "@$text"
                Kind.Link -> detail ?: text
                Kind.Text, Kind.Song, Kind.Movie -> null
            }

    /** The middle stays on the picture, so that nothing gets lost outside of it. */
    fun moved(
        dx: Float,
        dy: Float,
    ): Sticker = copy(x = (x + dx).coerceIn(0f, 1f), y = (y + dy).coerceIn(0f, 1f))

    fun resized(by: Float): Sticker = copy(scale = (scale * by).coerceIn(SMALLEST, LARGEST))

    /** Snaps to upright, or a text never stands quite straight. */
    fun turned(by: Float): Sticker = copy(rotation = (rotation + by).mod(360f))

    /** The angle to draw. Close to upright is upright. */
    val shownRotation: Float
        get() {
            val nearest = (rotation / 90f).let { kotlin.math.round(it) } * 90f
            return if (kotlin.math.abs(rotation - nearest) < SNAP) nearest else rotation
        }

    companion object {
        const val SMALLEST = 0.4f
        const val LARGEST = 4f
        private const val SNAP = 4f

        /** What fits on a story and can still be read. */
        const val MOST_TEXT = 200
    }
}

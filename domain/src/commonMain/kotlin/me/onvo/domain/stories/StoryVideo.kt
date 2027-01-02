package me.onvo.domain.stories

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin
import kotlinx.serialization.Serializable

/** Canonical 2D size / point / rect helpers shared across domain & story placement math. */
data class StorySize(
    val width: Double,
    val height: Double,
)

data class StoryPoint(
    val x: Double,
    val y: Double,
)

data class StoryRect(
    val left: Double,
    val top: Double,
    val width: Double,
    val height: Double,
)

/** What snapped during a placement drag (vertical/horizontal center, upright quarter-turn, or fill/fit size). */
enum class StoryGuide {
    Vertical,
    Horizontal,
    Upright,
    Size,
}

/** Shared 9:16 fitted frame shape for photos and videos in the story viewer and composer. */
object StoryFrameShape {
    fun radius(space: StorySize): Double = space.width * 0.058

    fun place(
        photo: StorySize,
        space: StorySize,
    ): StoryRect {
        if (photo.width <= 0.0 || photo.height <= 0.0) return StoryRect(0.0, 0.0, space.width, space.height)
        val room = StorySize(space.width * 0.93, space.height * 0.8)
        val scale = min(room.width / photo.width, room.height / photo.height)
        val drawn = StorySize(photo.width * scale, photo.height * scale)
        return StoryRect(
            left = (space.width - drawn.width) / 2.0,
            top = (space.height - drawn.height) / 2.0,
            width = drawn.width,
            height = drawn.height,
        )
    }
}

/** Freeform placement of a photo or video inside a 9:16 story canvas. */
@Serializable
data class StoryPlacement(
    val scale: Double = 1.0,
    val x: Double = 0.0,
    val y: Double = 0.0,
    /** Rotation in radians, clockwise. */
    val angle: Double = 0.0,
) {
    fun size(
        photo: StorySize,
        space: StorySize,
    ): StorySize {
        val b = base(photo, space)
        return StorySize(b.width * scale, b.height * scale)
    }

    fun center(space: StorySize): StoryPoint = StoryPoint(space.width * (0.5 + x), space.height * (0.5 + y))

    fun covers(
        space: StorySize,
        photo: StorySize,
    ): Boolean {
        val sine = abs(sin(angle))
        val cosine = abs(cos(angle))
        if (sine >= 0.0005 && cosine >= 0.0005) return false
        val drawn = size(photo, space)
        val w = if (sine > 0.5) drawn.height else drawn.width
        val h = if (sine > 0.5) drawn.width else drawn.height
        val c = center(space)
        return c.x - w / 2.0 <= 0.5 &&
            c.x + w / 2.0 >= space.width - 0.5 &&
            c.y - h / 2.0 <= 0.5 &&
            c.y + h / 2.0 >= space.height - 0.5
    }

    fun snapped(
        photo: StorySize,
        space: StorySize,
    ): Pair<StoryPlacement, Set<StoryGuide>> {
        var next = this
        val guides = mutableSetOf<StoryGuide>()
        if (abs(next.x) * space.width < 7.0) {
            next = next.copy(x = 0.0)
            guides += StoryGuide.Vertical
        }
        if (abs(next.y) * space.height < 7.0) {
            next = next.copy(y = 0.0)
            guides += StoryGuide.Horizontal
        }
        val quarter = PI / 2.0
        val nearest = round(next.angle / quarter) * quarter
        if (abs(next.angle - nearest) < 0.06) {
            next = next.copy(angle = nearest)
            guides += StoryGuide.Upright
        }
        val fitScale = fitted(photo, space).scale
        for (target in listOf(1.0, fitScale)) {
            if (abs(next.scale - target) < target * 0.035) {
                next = next.copy(scale = target)
                guides += StoryGuide.Size
                break
            }
        }
        return next to guides
    }

    companion object {
        val SCALES = 0.15..8.0
        val FILLED = StoryPlacement()

        fun base(
            photo: StorySize,
            space: StorySize,
        ): StorySize {
            if (photo.width <= 0.0 || photo.height <= 0.0) return space
            val scale = max(space.width / photo.width, space.height / photo.height)
            return StorySize(photo.width * scale, photo.height * scale)
        }

        fun fitted(
            photo: StorySize,
            space: StorySize,
        ): StoryPlacement {
            val baseWidth = base(photo, space).width
            if (baseWidth <= 0.0) return FILLED
            return StoryPlacement(scale = StoryFrameShape.place(photo, space).width / baseWidth)
        }

        fun showing(
            left: Double,
            top: Double,
            width: Double,
            height: Double,
            photo: StorySize,
            space: StorySize,
        ): StoryPlacement {
            if (width <= 0.0 || height <= 0.0) return FILLED
            val b = base(photo, space)
            if (b.width <= 0.0) return FILLED
            val wholeW = space.width / width
            val wholeH = space.height / height
            val midX = -left * wholeW + wholeW / 2.0
            val midY = -top * wholeH + wholeH / 2.0
            return StoryPlacement(
                scale = wholeW / b.width,
                x = (midX - space.width / 2.0) / space.width,
                y = (midY - space.height / 2.0) / space.height,
            )
        }
    }
}

/** A video attached to a published story. */
data class StoryVideo(
    val url: String,
    val lightUrl: String = url,
    val width: Int = 0,
    val height: Int = 0,
    val duration: Double = 0.0,
    val place: StoryPlacement? = null,
    val overlayUrl: String? = null,
) {
    /** Seconds the story plays for. */
    val playTime: Double get() = if (duration.isFinite() && duration > 0.0) duration.coerceIn(1.0, 600.0) else 7.6

    /** Milliseconds the story plays for. */
    val playTimeMs: Long get() = (playTime * 1000.0).toLong()
}

/** Wire payload for `POST stories` when publishing a video story. */
data class VideoShare(
    val uploadId: String,
    val posterUploadId: String,
    val width: Int,
    val height: Int,
    val duration: Double,
    val overlayUploadId: String? = null,
    val place: StoryPlacement? = null,
)

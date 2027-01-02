package me.onvo.feature.compose.story

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin
import me.onvo.domain.stories.StoryGuide
import me.onvo.domain.stories.StoryPlacement
import me.onvo.domain.stories.StoryPoint
import me.onvo.domain.stories.StoryRect
import me.onvo.domain.stories.StorySize

/** A snap guide line in units of the 390 x 693.33 story canvas. */
sealed interface StoryLine {
    data class Vertical(
        val x: Float,
    ) : StoryLine

    data class Horizontal(
        val y: Float,
    ) : StoryLine
}

/** Result of snapping a [StoryPlacement] against the canvas and other elements. */
data class AlignedPlacement(
    val place: StoryPlacement,
    val lines: Set<StoryLine>,
    val guides: Set<StoryGuide>,
)

/** Result of snapping a [Sticker] against the canvas and other elements. */
data class AlignedSticker(
    val sticker: Sticker,
    val lines: Set<StoryLine>,
    val isUpright: Boolean,
)

/** Where items settle while dragged: canvas center, margins, and edges/centers of other items. */
class StoryAlignment(
    space: StorySize = CANVAS,
    others: List<StoryRect> = emptyList(),
) {
    private val across = mutableListOf(space.width / 2.0, MARGIN, space.width - MARGIN)
    private val down = mutableListOf(space.height / 2.0, MARGIN, space.height - MARGIN)

    init {
        for (box in others) {
            across += box.left
            across += box.left + box.width / 2.0
            across += box.left + box.width
            down += box.top
            down += box.top + box.height / 2.0
            down += box.top + box.height
        }
    }

    /** How far to move [box] so its center or an edge stands on a guide line. Center wins ties. */
    fun settle(box: StoryRect): Pair<StoryPoint, Set<StoryLine>> {
        val midX = box.left + box.width / 2.0
        val midY = box.top + box.height / 2.0
        val x = nearest(listOf(midX, box.left, box.left + box.width), across)
        val y = nearest(listOf(midY, box.top, box.top + box.height), down)
        val lines = mutableSetOf<StoryLine>()
        if (x != null) lines += StoryLine.Vertical(x.second.toFloat())
        if (y != null) lines += StoryLine.Horizontal(y.second.toFloat())
        return StoryPoint(x?.first ?: 0.0, y?.first ?: 0.0) to lines
    }

    private fun nearest(
        points: List<Double>,
        lines: List<Double>,
    ): Pair<Double, Double>? {
        var best: Pair<Double, Double>? = null
        for (point in points) {
            for (line in lines) {
                val dist = abs(line - point)
                val bestDist = best?.let { abs(it.first) } ?: Double.POSITIVE_INFINITY
                if (dist < REACH && dist < bestDist - 0.01) {
                    best = (line - point) to line
                }
            }
        }
        return best
    }

    companion object {
        const val REACH = 6.0
        const val MARGIN = 16.0
        val CANVAS = StorySize(StoryPainter.WIDE.toDouble(), StoryPainter.WIDE.toDouble() / StoryPainter.SHAPE)

        /** Upright bounding box around a rotated element. */
        fun box(
            center: StoryPoint,
            size: StorySize,
            angleRadians: Double,
        ): StoryRect {
            val w = abs(size.width * cos(angleRadians)) + abs(size.height * sin(angleRadians))
            val h = abs(size.width * sin(angleRadians)) + abs(size.height * cos(angleRadians))
            return StoryRect(center.x - w / 2.0, center.y - h / 2.0, w, h)
        }
    }
}

/** Snaps a [StoryPlacement] to canvas centers, quarter-turns, fill/fit scale, and [alignment] lines. */
fun StoryPlacement.aligned(
    photo: StorySize,
    space: StorySize,
    alignment: StoryAlignment,
): AlignedPlacement {
    var (place, guides) = snapped(photo, space)
    val lines = mutableSetOf<StoryLine>()
    if (StoryGuide.Vertical in guides) lines += StoryLine.Vertical((space.width / 2.0).toFloat())
    if (StoryGuide.Horizontal in guides) lines += StoryLine.Horizontal((space.height / 2.0).toFloat())
    if (place.covers(space, photo)) return AlignedPlacement(place, lines, guides)
    val box = StoryAlignment.box(place.center(space), place.size(photo, space), place.angle)
    val (move, found) = alignment.settle(box)
    for (line in found) {
        when (line) {
            is StoryLine.Vertical ->
                if (StoryGuide.Vertical !in guides) {
                    place = place.copy(x = place.x + move.x / space.width)
                    lines += line
                }
            is StoryLine.Horizontal ->
                if (StoryGuide.Horizontal !in guides) {
                    place = place.copy(y = place.y + move.y / space.height)
                    lines += line
                }
        }
    }
    return AlignedPlacement(place, lines, guides)
}

/** Snaps a [Sticker] to canvas/item alignment lines and 45-degree angles. */
fun Sticker.aligned(
    drawnWidth: Float,
    drawnHeight: Float,
    space: StorySize,
    alignment: StoryAlignment,
): AlignedSticker {
    val eighth = 45f
    val nearest = round(rotation / eighth) * eighth
    val isUpright = abs(rotation - nearest) < 3.5f
    val snappedRotation = if (isUpright) nearest else rotation
    val center = StoryPoint(x * space.width, y * space.height)
    val box = StoryAlignment.box(center, StorySize(drawnWidth.toDouble(), drawnHeight.toDouble()), snappedRotation * PI / 180.0)
    val (move, lines) = alignment.settle(box)
    val next =
        copy(
            x = (x + (move.x / space.width).toFloat()).coerceIn(0.06f, 0.94f),
            y = (y + (move.y / space.height).toFloat()).coerceIn(0.08f, 0.92f),
            rotation = snappedRotation,
        )
    return AlignedSticker(next, lines, isUpright)
}

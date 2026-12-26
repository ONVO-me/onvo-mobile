package me.onvo.shared.tools.drawing

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What a finger draws with. */
@Serializable
internal enum class InkTool {
    /** A line that gets thinner when it is fast, or lighter with a stylus. */
    Pen,

    /** The same width everywhere. */
    Marker,

    /** Wide and see-through. */
    Highlighter,
    Eraser,
}

@Serializable
internal enum class ShapeKind { Line, Arrow, Rectangle, Ellipse }

/**
 * One thing that can be undone. All places are in the units of the drawing, not of the screen, and
 * colors are ARGB numbers, so that a drawing looks the same on every phone.
 */
@Serializable
internal sealed interface DrawingStep {
    /** [points] holds x, y and pressure after each other. Pressure goes from 0 to 1. */
    @Serializable
    @SerialName("ink")
    data class Ink(
        val tool: InkTool,
        val color: Int,
        val width: Float,
        val opacity: Float,
        val points: List<Float>,
    ) : DrawingStep

    @Serializable
    @SerialName("shape")
    data class Shape(
        val kind: ShapeKind,
        val color: Int,
        val width: Float,
        val opacity: Float,
        val fromX: Float,
        val fromY: Float,
        val toX: Float,
        val toY: Float,
    ) : DrawingStep

    /** Pours a color into the area around one place. */
    @Serializable
    @SerialName("fill")
    data class Fill(
        val color: Int,
        val opacity: Float,
        val x: Float,
        val y: Float,
        /** How different a neighbour may be and still count as the same area, 0 to 1. */
        val tolerance: Float,
    ) : DrawingStep

    /** Another color for the paper. */
    @Serializable
    @SerialName("paper")
    data class Paper(
        val color: Int,
    ) : DrawingStep

    @Serializable
    @SerialName("clear")
    data object Clear : DrawingStep
}

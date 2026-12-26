package me.onvo.domain.feature.drawing

import kotlinx.collections.immutable.ImmutableList

data class Drawing(
    val strokes: ImmutableList<DrawingStroke>,
    val canvasWidth: Float,
    val canvasHeight: Float,
    val backgroundHex: String,
    val renderedPng: ByteArray? = null,
)

data class DrawingStroke(
    val colorHex: String,
    val strokeWidth: Float,
    val points: ImmutableList<DrawingPoint>,
)

data class DrawingPoint(
    val x: Float,
    val y: Float,
    val pressure: Float = 1f,
)

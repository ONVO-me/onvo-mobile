package me.onvo.design.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/** Corner radii. A shape inside another uses the outer radius minus the padding. */
object OnvoRadius {
    val sm = 8.dp
    val md = 11.dp

    /** Thumbnails in rows. */
    val lg = 14.dp

    /** Covers in a grid. */
    val xl = 18.dp

    /** Large covers and media. */
    val xxl = 22.dp

    /** Cards and grouped sections. */
    val card = 24.dp
    val bubble = 20.dp

    /** The corner of a bubble next to its sender. */
    val bubbleTail = 6.dp
}

object OnvoSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp

    /** Between the sections of a page. */
    val section = 28.dp

    /** The side margin of a page. */
    val page = 16.dp
}

object OnvoSize {
    /** The smallest comfortable touch target. */
    val touch = 48.dp

    /** Text columns stop growing here on tablets and in landscape. */
    val readable = 640.dp

    /** Grids and store pages stop growing here. */
    val wide = 1080.dp
}

object OnvoShape {
    val sm = RoundedCornerShape(OnvoRadius.sm)
    val md = RoundedCornerShape(OnvoRadius.md)
    val lg = RoundedCornerShape(OnvoRadius.lg)
    val xl = RoundedCornerShape(OnvoRadius.xl)
    val xxl = RoundedCornerShape(OnvoRadius.xxl)
    val card = RoundedCornerShape(OnvoRadius.card)
    val bubble = RoundedCornerShape(OnvoRadius.bubble)
    val pill = RoundedCornerShape(percent = 50)
    val sheet = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
}

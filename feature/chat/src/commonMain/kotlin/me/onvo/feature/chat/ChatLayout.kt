package me.onvo.feature.chat

import androidx.compose.ui.unit.dp

/** The measures of a conversation. */
internal object ChatLayout {
    /** How wide a conversation gets on a tablet. */
    val column = 760.dp

    /** The free side of a bubble, beside the margin of the page. */
    val free = 56.dp
    val bubble = 480.dp
    val face = 28.dp

    /** Between two messages of a run, and between two runs. */
    val run = 3.dp
    val gap = 14.dp

    /** Closer to the end than this counts as reading the newest message. */
    val end = 36.dp
}

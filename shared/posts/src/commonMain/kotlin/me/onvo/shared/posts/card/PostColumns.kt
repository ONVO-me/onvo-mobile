package me.onvo.shared.posts.card

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import me.onvo.design.theme.OnvoTheme

/** The measures that posts, replies and their skeletons share, so that their lines meet. */
object PostMetrics {
    val face = 40.dp
    val gap = 12.dp

    /** From a face to the end of the line that leads to it. */
    val lineGap = 5.dp
    val line = 2.dp

    /** Where the words of a post begin. */
    val gutter = face + gap
}

/**
 * The two columns of a post: the face, and everything beside it. Lines lead from this face to the
 * one above and below, which joins a question with its answer and the posts of a conversation.
 *
 * Put the vertical padding inside with [top] and [bottom]: the lines run through it.
 */
@Composable
fun PostColumns(
    face: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    faceSize: Dp = PostMetrics.face,
    leadsUp: Boolean = false,
    leadsDown: Boolean = false,
    top: Dp = 0.dp,
    bottom: Dp = 0.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .threadLine(OnvoTheme.colors.hairline, leadsUp, leadsDown, faceSize, top)
            .padding(top = top, bottom = bottom),
    ) {
        Box(Modifier.width(PostMetrics.face), contentAlignment = Alignment.TopCenter) { face() }
        Column(Modifier.padding(start = PostMetrics.gap).weight(1f), content = content)
    }
}

/** The line through the middle of the face, with a small gap around it. */
private fun Modifier.threadLine(
    color: Color,
    up: Boolean,
    down: Boolean,
    face: Dp,
    top: Dp,
): Modifier {
    if (!up && !down) return this
    return drawBehind {
        val inset = PostMetrics.face.toPx() / 2
        val x = if (layoutDirection == LayoutDirection.Rtl) size.width - inset else inset
        val gap = PostMetrics.lineGap.toPx()
        val faceTop = top.toPx()
        val stroke = PostMetrics.line.toPx()

        fun line(
            from: Float,
            to: Float,
        ) {
            if (to > from) drawLine(color, Offset(x, from), Offset(x, to), stroke, StrokeCap.Round)
        }
        if (up) line(0f, faceTop - gap)
        if (down) line(faceTop + face.toPx() + gap, size.height)
    }
}

package me.onvo.design.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import me.onvo.design.theme.OnvoColors
import me.onvo.design.theme.OnvoTheme

/**
 * The pictures of empty and failed pages: ink lines on neutral shapes, with one part in solid
 * lemon. They are decoration, so TalkBack skips them.
 */
enum class EmptyArt {
    Timeline,
    Inbox,
    Archive,
    Sent,
    Notifications,
    Profile,
    Bookmarks,
    Search,
    Discover,
    People,
    Games,
    Rooms,
    Reviews,
    Offline,
    Locked,
    Wait,
    Broken,
}

@Composable
fun EmptyArtImage(
    art: EmptyArt,
    modifier: Modifier = Modifier,
    size: Dp = 132.dp,
) {
    val colors = OnvoTheme.colors
    Spacer(
        modifier.size(size).drawWithCache {
            val marks = marksOf(art)
            // The paper plane flies in the reading direction.
            val isMirrored = art == EmptyArt.Sent && layoutDirection == LayoutDirection.Rtl
            onDrawBehind {
                val unit = this.size.width / CANVAS
                scale(if (isMirrored) -1f else 1f, 1f) {
                    scale(unit, unit, Offset.Zero) { for (mark in marks) paint(mark, colors) }
                }
            }
        },
    )
}

private fun DrawScope.paint(
    mark: ArtMark,
    colors: OnvoColors,
) {
    when (mark.paint) {
        ArtPaint.Soft -> drawPath(mark.path, colors.fillPressed)
        ArtPaint.Body -> {
            drawPath(mark.path, colors.cardRaised)
            drawPath(mark.path, colors.text, style = pen)
        }
        ArtPaint.Lemon -> {
            drawPath(mark.path, colors.action)
            drawPath(mark.path, colors.onAction, style = pen)
        }
        ArtPaint.Line -> drawPath(mark.path, colors.text, style = pen)
        ArtPaint.LineOnLemon -> drawPath(mark.path, colors.onAction, style = pen)
        ArtPaint.Detail -> drawPath(mark.path, colors.textTertiary, style = pen)
        ArtPaint.Gap -> drawPath(mark.path, colors.canvas, style = widePen)
    }
}

private const val CANVAS = 120f
private val pen = Stroke(3f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val widePen = Stroke(11f, cap = StrokeCap.Round, join = StrokeJoin.Round)

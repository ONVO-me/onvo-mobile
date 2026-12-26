package me.onvo.feature.compose.post

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.IconButton
import me.onvo.design.glass.GlassVariant
import me.onvo.design.glass.glass
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.Label
import me.onvo.design.text.tabular
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.compose.logic.PostLength
import me.onvo.feature.compose.logic.PostSpace

/** What can be added to a post. */
internal enum class ComposerTool(
    val icon: OnvoIcon,
    val textKey: String,
    /** The server takes it in a quote, too. */
    val fitsQuote: Boolean = false,
    /** Goes into the text, so it works beside an attachment. */
    val isText: Boolean = false,
) {
    Library(OnvoIcon.Image, "feed.composer.library", fitsQuote = true),
    Camera(OnvoIcon.Camera, "feed.composer.takePhoto", fitsQuote = true),
    Game(OnvoIcon.Games, "feed.composer.shareGame"),
    Gif(OnvoIcon.Gif, "compose.tool.gif", fitsQuote = true),
    Music(OnvoIcon.Music, "compose.tool.music"),
    Movie(OnvoIcon.Clapper, "compose.tool.movie"),
    Drawing(OnvoIcon.Brush, "compose.tool.drawing", fitsQuote = true),
    Code(OnvoIcon.Code, "compose.tool.code", fitsQuote = true, isText = true),
    Mention(OnvoIcon.Mention, "compose.tool.mention", fitsQuote = true, isText = true),
}

/** Floats above the keyboard. Tools that can not be used now are not there. */
@Composable
internal fun ComposerTools(
    tools: List<ComposerTool>,
    space: PostSpace,
    onTool: (ComposerTool) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = OnvoSpacing.md, vertical = OnvoSpacing.sm)
            .glass(GlassVariant.Regular, OnvoShape.pill)
            .heightIn(min = 52.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(0.dp), Alignment.CenterVertically) {
            for (tool in ComposerTool.entries) {
                AnimatedVisibility(tool in tools, enter = OnvoTheme.motion.appear, exit = OnvoTheme.motion.disappear) {
                    IconButton(tool.icon, tr(tool.textKey), { onTool(tool) }, size = 44.dp)
                }
            }
        }
        LengthMark(space, Modifier.padding(start = 4.dp, end = 10.dp))
    }
}

/** A ring that fills up. The number comes when it starts to matter. */
@Composable
private fun LengthMark(
    space: PostSpace,
    modifier: Modifier = Modifier,
) {
    val colors = OnvoTheme.colors
    val left =
        when (space) {
            PostSpace.Plenty -> return
            is PostSpace.Left -> space.count
            is PostSpace.Over -> -space.count
        }
    val color =
        when {
            left < 0 -> colors.danger
            left <= 20 -> colors.warning
            else -> colors.accent
        }
    val says = if (left < 0) trPlural("feed.composer.over", -left) else trPlural("feed.composer.left", left)
    val filled by animateFloatAsState(
        1f - left.coerceAtLeast(0) / PostLength.WARNS_AT.toFloat(),
        OnvoTheme.motion.control(),
        label = "length",
    )
    Row(
        modifier.clearAndSetSemantics {
            contentDescription = says
            // Not at every letter: that would talk over the person's own words.
            if (left < 0 || left % 40 == 0) liveRegion = LiveRegionMode.Polite
        },
        Arrangement.spacedBy(7.dp),
        Alignment.CenterVertically,
    ) {
        Label("$left", style = OnvoTheme.type.caption.tabular(), color = if (left < 0) colors.danger else colors.textSecondary)
        Box(Modifier.size(20.dp)) {
            Canvas(Modifier.matchParentSize()) {
                val line = 2.5.dp.toPx()
                val box = Size(size.width - line, size.height - line)
                drawArc(colors.fillPressed, 0f, 360f, false, Offset(line / 2, line / 2), box, style = Stroke(line))
                drawArc(color, -90f, 360f * filled, false, Offset(line / 2, line / 2), box, style = Stroke(line, cap = StrokeCap.Round))
            }
        }
    }
}

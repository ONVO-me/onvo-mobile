package me.onvo.feature.studio.importing

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.FlowLayout
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.upload.GameSize
import me.onvo.upload.UploadLimits

@Composable
internal fun sizeText(bytes: Long): String = OnvoFormat.bytes(bytes, LocalLanguage.current)

/** The limit as the server and the web client name it, in units of 1024. */
@Composable
internal fun limitText(): String = tr("studio.upload.size.mib", "count" to (UploadLimits.BYTES shr 20))

/** How large the build is, and what takes the space. */
@Composable
internal fun SizeBreakdown(size: GameSize) {
    val colors = OnvoTheme.colors
    val shares = size.parts.map { (part, bytes) -> color(part) to bytes.toFloat() / UploadLimits.BYTES }
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, Arrangement.spacedBy(OnvoSpacing.md)) {
        Column {
            Text(tr("studio.upload.size"), style = OnvoTheme.type.meta, color = colors.textSecondary)
            FlowLayout(lineSpacing = 2.dp) {
                Text(sizeText(size.total), Modifier.alignByBaseline(), style = OnvoTheme.type.title, color = colors.text)
                Text(tr("studio.upload.uncompressed"), Modifier.alignByBaseline(), style = OnvoTheme.type.meta, color = colors.textTertiary)
                Text(
                    tr("studio.upload.remaining", "size" to sizeText((UploadLimits.BYTES - size.total).coerceAtLeast(0))),
                    Modifier.alignByBaseline(),
                    style = OnvoTheme.type.meta,
                    color = colors.textSecondary,
                )
            }
        }
        Box(
            Modifier.fillMaxWidth().height(10.dp).clip(OnvoShape.pill).background(colors.fill).clearAndSetSemantics {}.drawBehind {
                val isMirrored = layoutDirection == LayoutDirection.Rtl
                var start = 0f
                for ((color, share) in shares) {
                    // A small part still has to be seen.
                    val width = (this.size.width * share).coerceAtLeast(3.dp.toPx())
                    val x = if (isMirrored) this.size.width - start - width else start
                    drawRect(color, Offset(x, 0f), Size(width, this.size.height))
                    start += width + 1.5.dp.toPx()
                }
            },
        )
        FlowLayout(spacing = OnvoSpacing.lg, lineSpacing = 6.dp) {
            for ((part, bytes) in size.parts) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(color(part), CircleShape))
                    Text(tr(part.titleKey), style = OnvoTheme.type.caption, color = colors.textSecondary)
                    Text(sizeText(bytes), style = OnvoTheme.type.caption, color = colors.text)
                }
            }
        }
        Text(
            if (size.assets == 0) tr("games.info.size.single") else trPlural("games.info.size.assets", size.assets),
            style = OnvoTheme.type.caption,
            color = colors.textTertiary,
        )
    }
}

@Composable
private fun color(part: GameSize.Part): Color = when (part) {
    GameSize.Part.Entry -> OnvoTheme.colors.ring
    GameSize.Part.Code -> OnvoTheme.colors.verified
    GameSize.Part.Images -> OnvoTheme.colors.star
    GameSize.Part.Models -> OnvoTheme.colors.heart
    GameSize.Part.Audio -> OnvoTheme.colors.warning
    GameSize.Part.Other -> OnvoTheme.colors.textTertiary
}

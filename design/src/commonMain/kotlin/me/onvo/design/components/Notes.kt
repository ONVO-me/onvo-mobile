package me.onvo.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

enum class NoteTone { Neutral, Highlight, Warning, Danger }

/** A quiet remark inside a page or form, with an optional way to act on it. */
@Composable
fun InfoNote(
    text: String,
    modifier: Modifier = Modifier,
    icon: OnvoIcon? = OnvoIcon.Info,
    tone: NoteTone = NoteTone.Neutral,
    actionTitle: String? = null,
    onAction: () -> Unit = {},
) {
    val colors = OnvoTheme.colors
    val type = OnvoTheme.type
    val (mark, surface) =
        when (tone) {
            NoteTone.Neutral -> colors.textSecondary to colors.fill
            NoteTone.Highlight -> colors.accent to colors.accentSoft
            NoteTone.Warning -> colors.warning to colors.warning.copy(alpha = 0.12f)
            NoteTone.Danger -> colors.danger to colors.dangerSoft
        }
    Row(
        modifier
            .fillMaxWidth()
            .clip(OnvoShape.xl)
            .background(surface)
            .speaks(tone == NoteTone.Danger)
            .padding(14.dp),
        Arrangement.spacedBy(10.dp),
    ) {
        if (icon != null) FirstLineIcon(icon, mark, type.meta.firstLine(), 19.dp.besideText())
        Column(Modifier.weight(1f), Arrangement.spacedBy(OnvoSpacing.md)) {
            Text(text, style = type.meta, color = if (tone == NoteTone.Neutral) colors.textSecondary else colors.text)
            if (actionTitle != null) OnvoButton(actionTitle, onAction, kind = ButtonKind.Inverse, size = ButtonSize.Small)
        }
    }
}

enum class HintTone { Neutral, Success, Warning, Danger }

/** A line of help below a control. */
@Composable
fun Hint(
    text: String,
    modifier: Modifier = Modifier,
    icon: OnvoIcon? = null,
    tone: HintTone = HintTone.Neutral,
) {
    val colors = OnvoTheme.colors
    val style = OnvoTheme.type.meta
    val color =
        when (tone) {
            HintTone.Neutral -> colors.textSecondary
            HintTone.Success -> colors.repost
            HintTone.Warning -> colors.warning
            HintTone.Danger -> colors.danger
        }
    Row(modifier.speaks(tone == HintTone.Danger), Arrangement.spacedBy(6.dp)) {
        if (icon != null) FirstLineIcon(icon, color, style.firstLine(), 16.dp.besideText())
        Text(text, style = style, color = color)
    }
}

/** Reads a problem aloud when it appears. It often stands far from the button that was tapped. */
private fun Modifier.speaks(isProblem: Boolean) = if (isProblem) semantics { liveRegion = LiveRegionMode.Polite } else this

/** Stays beside the first line when the text wraps. */
@Composable
private fun FirstLineIcon(
    icon: OnvoIcon,
    tint: Color,
    line: Dp,
    size: Dp,
) = Box(Modifier.height(maxOf(line, size)), Alignment.Center) { Icon(icon, null, size = size, tint = tint) }

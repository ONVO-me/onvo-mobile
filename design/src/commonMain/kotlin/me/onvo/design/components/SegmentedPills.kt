package me.onvo.design.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.motion.PressIndication
import me.onvo.design.text.Label
import me.onvo.design.text.opticallyCentered
import me.onvo.design.text.tabular
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme

enum class PillsSize(
    internal val segment: Dp,
    internal val inset: Dp,
) {
    /** Fits a bar at the top of a page. */
    Compact(34.dp, 14.dp),

    /** For pages and forms, where the options stack at very large text sizes. */
    Regular(42.dp, 18.dp),
}

/**
 * Two to four options side by side. The chosen one sits on a solid capsule that slides to the
 * next choice. [fullWidth] gives every option the same share of the width. [label] says for
 * TalkBack what is being chosen.
 */
@Composable
fun <V> SegmentedPills(
    selection: V,
    choices: ImmutableList<Choice<V>>,
    onSelect: (V) -> Unit,
    modifier: Modifier = Modifier,
    size: PillsSize = PillsSize.Regular,
    fullWidth: Boolean = false,
    label: String? = null,
    enabled: Boolean = true,
) {
    if (size == PillsSize.Compact) {
        CappedText { Pills(selection, choices, onSelect, modifier, size, fullWidth, label, enabled, isStacked = false) }
    } else {
        Pills(selection, choices, onSelect, modifier, size, fullWidth, label, enabled, isStacked = isLargeText())
    }
}

@Composable
private fun <V> Pills(
    selection: V,
    choices: ImmutableList<Choice<V>>,
    onSelect: (V) -> Unit,
    modifier: Modifier,
    size: PillsSize,
    fullWidth: Boolean,
    label: String?,
    enabled: Boolean,
    isStacked: Boolean,
) {
    val colors = OnvoTheme.colors
    val mark = rememberSlidingMark(selection)
    val haptics = rememberHaptics()
    val shape = if (isStacked) OnvoShape.card else OnvoShape.pill
    val base =
        modifier
            .then(if (fullWidth || isStacked) Modifier.fillMaxWidth() else Modifier)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .clip(shape)
            .background(colors.fill)
            .padding(3.dp)
            .selectableGroup()
            .semantics { if (label != null) contentDescription = label }
            .drawBehind {
                val place = mark.place ?: return@drawBehind
                val corner = CornerRadius(minOf(place.height / 2, 21.dp.toPx()))
                drawRoundRect(colors.text, place.topLeft, place.size, corner, alpha = mark.alpha)
            }
    val segment = @Composable { choice: Choice<V>, place: Modifier ->
        Segment(
            choice,
            choice.value == selection,
            size,
            // Words matter more than icons when large text has to share one line.
            showsIcon = isStacked || LocalDensity.current.fontScale < 1.25f,
            isTight = fullWidth,
            enabled = enabled,
            modifier = with(mark) { place.markedPlace(choice.value) },
        ) {
            if (choice.value != selection) haptics.select()
            onSelect(choice.value)
        }
    }
    if (isStacked) {
        Column(base, Arrangement.spacedBy(3.dp)) { for (choice in choices) segment(choice, Modifier.fillMaxWidth()) }
    } else {
        Row(base, Arrangement.spacedBy(3.dp)) {
            for (choice in choices) segment(choice, if (fullWidth) Modifier.weight(1f) else Modifier.weight(1f, fill = false))
        }
    }
}

@Composable
private fun <V> Segment(
    choice: Choice<V>,
    isSelected: Boolean,
    size: PillsSize,
    showsIcon: Boolean,
    isTight: Boolean,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = OnvoTheme.colors
    val type = OnvoTheme.type
    val ink by animateColorAsState(if (isSelected) colors.canvas else colors.textSecondary, OnvoTheme.motion.fade())
    Row(
        modifier
            .clip(OnvoShape.pill)
            .selectable(isSelected, remember { MutableInteractionSource() }, PressIndication(), enabled, Role.Tab, onClick)
            .heightIn(min = size.segment)
            // Equal shares already leave air around short titles and are tight for long ones.
            .padding(horizontal = if (isTight) 8.dp else size.inset, vertical = 4.dp),
        Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        Alignment.CenterVertically,
    ) {
        if (showsIcon && choice.icon != null) Icon(choice.icon, null, isSolid = isSelected, size = 17.dp.besideText(), tint = ink)
        val style = if (size == PillsSize.Compact) type.meta.copy(fontWeight = FontWeight.SemiBold) else type.label
        FittingLabel(choice.title, style, ink, Modifier.weight(1f, fill = false))
        if (choice.note != null) ChoiceNote(choice.note)
        if (choice.count > 0) ChoiceNote(shortCount(choice.count))
    }
}

/** Shrinks a little before it cuts a long word. */
@Composable
internal fun FittingLabel(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    BasicText(
        text,
        modifier.opticallyCentered(style, text),
        style = style,
        color = { color },
        overflow = TextOverflow.Ellipsis,
        softWrap = false,
        maxLines = 1,
        autoSize = remember(style) { TextAutoSize.StepBased(style.fontSize * 0.8f, style.fontSize, style.fontSize * 0.05f) },
    )
}

/** A small lemon mark inside a segment. */
@Composable
private fun ChoiceNote(text: String) {
    val colors = OnvoTheme.colors
    Box(
        Modifier
            .clip(OnvoShape.pill)
            .background(colors.action)
            .defaultMinSize(18.dp, 18.dp)
            .padding(horizontal = 6.dp),
        Alignment.Center,
    ) {
        Label(
            text,
            style =
                OnvoTheme.type.caption
                    .copy(fontWeight = FontWeight.Bold)
                    .tabular(),
            color = colors.onAction,
        )
    }
}

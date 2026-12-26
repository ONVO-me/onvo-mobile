package me.onvo.design.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.motion.PressIndication
import me.onvo.design.text.Label
import me.onvo.design.text.tabular
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

enum class TabsArrangement {
    /** Every tab gets the same width. */
    Equal,

    /** Tabs start at the page margin and scroll when they do not fit. */
    Leading,
}

/**
 * Tabs of a page, such as Posts, Games and Replies on a profile. A short line slides under the
 * chosen one. Tapping the chosen tab calls [onSelect] again, so that a page can scroll to its top.
 */
@Composable
fun <V> UnderlineTabs(
    selection: V,
    choices: ImmutableList<Choice<V>>,
    onSelect: (V) -> Unit,
    modifier: Modifier = Modifier,
    arrangement: TabsArrangement = TabsArrangement.Leading,
) {
    val colors = OnvoTheme.colors
    val mark = rememberSlidingMark(selection)
    val haptics = rememberHaptics()
    val line = onePixel()
    val outer =
        modifier.fillMaxWidth().drawBehind {
            drawRect(colors.hairline, Offset(0f, size.height - line.toPx()), Size(size.width, line.toPx()))
        }
    // Inside the scrolling part, so that the line moves along with its tab.
    val underline =
        Modifier.drawBehind {
            val place = mark.place ?: return@drawBehind
            val bar = Size(28.dp.toPx(), 3.dp.toPx())
            val start = Offset(place.center.x - bar.width / 2, size.height - bar.height)
            drawRoundRect(colors.ring, start, bar, CornerRadius(bar.height / 2), alpha = mark.alpha)
        }
    val tabs = @Composable { place: @Composable () -> Modifier, isEqual: Boolean ->
        for (choice in choices) {
            Tab(choice, choice.value == selection, isEqual, with(mark) { place().markedPlace(choice.value) }) {
                if (choice.value != selection) haptics.select()
                onSelect(choice.value)
            }
        }
    }
    // Equal shares get too narrow for large text.
    if (arrangement == TabsArrangement.Equal && !isLargeText()) {
        Row(outer.then(underline).selectableGroup()) { tabs({ Modifier.weight(1f) }, true) }
    } else {
        val scroll = rememberScrollState()
        KeepInView(scroll, choices.indexOfFirst { it.value == selection }, choices.size) { mark.place }
        Row(
            outer
                .horizontalScroll(scroll)
                .padding(horizontal = OnvoSpacing.page - TAB_INSET)
                .then(underline)
                .selectableGroup(),
            Arrangement.spacedBy(OnvoSpacing.xl - TAB_INSET * 2),
        ) { tabs({ Modifier }, false) }
    }
}

@Composable
private fun <V> Tab(
    choice: Choice<V>,
    isSelected: Boolean,
    isEqual: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = OnvoTheme.colors
    val type = OnvoTheme.type
    val ink by animateColorAsState(if (isSelected) colors.text else colors.textSecondary, OnvoTheme.motion.fade())
    Row(
        modifier
            .selectable(isSelected, remember { MutableInteractionSource() }, PressIndication(), true, Role.Tab, onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = if (isEqual) 4.dp else TAB_INSET),
        Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        Alignment.CenterVertically,
    ) {
        if (choice.icon != null) Icon(choice.icon, null, isSolid = isSelected, size = 18.dp.besideText(), tint = ink)
        if (isEqual) {
            FittingLabel(choice.title, type.label, ink, Modifier.weight(1f, fill = false))
        } else {
            Label(choice.title, style = type.label, color = ink)
        }
        if (choice.count > 0) Label(shortCount(choice.count), style = type.caption.tabular(), color = colors.textTertiary)
    }
}

/** Part of the tab and not of the space between tabs, so that a short title is still easy to hit. */
private val TAB_INSET = 8.dp

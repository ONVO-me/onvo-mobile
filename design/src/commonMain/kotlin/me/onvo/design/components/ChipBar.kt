package me.onvo.design.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.Haptic
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.Label
import me.onvo.design.text.tabular
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/**
 * A row of filter chips with one chosen at a time. It scrolls sideways, keeps the chosen chip in
 * view and fades out at both edges. [label] says for TalkBack what is being filtered.
 *
 * As a sticky header it needs a background, so that rows do not show through:
 * `ChipBar(…, Modifier.pinnedHeader())`.
 */
@Composable
fun <V> ChipBar(
    selection: V,
    choices: ImmutableList<Choice<V>>,
    onSelect: (V) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    margin: Dp = OnvoSpacing.page,
) {
    val scroll = rememberScrollState()
    val places = remember { mutableStateMapOf<V, Rect>() }
    KeepInView(scroll, choices.indexOfFirst { it.value == selection }, choices.size) { places[selection] }
    ChipRow(modifier.semantics { if (label != null) contentDescription = label }, margin, scroll) {
        for (choice in choices) {
            Chip(
                choice.title,
                { onSelect(choice.value) },
                Modifier.onPlaced { places[choice.value] = it.boundsInParent() },
                choice.icon,
                choice.count,
                isOn = choice.value == selection,
                role = Role.Tab,
            )
        }
    }
}

/** The scrolling strip behind [ChipBar], for chips that switch on and off on their own. */
@Composable
fun ChipRow(
    modifier: Modifier = Modifier,
    margin: Dp = OnvoSpacing.page,
    scroll: ScrollState = rememberScrollState(),
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .fadedSides(margin)
            .horizontalScroll(scroll)
            .padding(horizontal = margin)
            .selectableGroup(),
        Arrangement.spacedBy(OnvoSpacing.sm),
        Alignment.CenterVertically,
        content,
    )
}

/** Fades what scrolls past the sides. As wide as the margin, so nothing looks faded at rest. */
fun Modifier.fadedSides(margin: Dp): Modifier = if (margin.value <= 0f) {
    this
} else {
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
        val edge = (margin.toPx() / size.width.coerceAtLeast(1f)).coerceAtMost(0.5f)
        val fade =
            Brush.horizontalGradient(
                0f to Color.Transparent,
                edge to Color.Black,
                1 - edge to Color.Black,
                1f to Color.Transparent,
            )
        onDrawWithContent {
            drawContent()
            drawRect(fade, blendMode = BlendMode.DstIn)
        }
    }
}

/**
 * One capsule in a [ChipRow]. Chosen chips are solid ink on light and white on dark.
 * [showsClear] ends an active chip with a cross, for filters that a tap removes.
 */
@Composable
fun Chip(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: OnvoIcon? = null,
    count: Int = 0,
    isOn: Boolean = false,
    showsClear: Boolean = false,
    enabled: Boolean = true,
    role: Role = Role.Checkbox,
) {
    val colors = OnvoTheme.colors
    val type = OnvoTheme.type
    val motion = OnvoTheme.motion
    val ink by animateColorAsState(if (isOn) colors.canvas else colors.text, motion.fade())
    val surface by animateColorAsState(if (isOn) colors.text else colors.fill, motion.fade())
    Box(
        modifier
            .pressable(enabled = enabled, role = role, haptic = Haptic.Select, scale = 0.95f, shape = OnvoShape.pill, onClick = onClick)
            .semantics {
                selected = isOn
                if (count > 0) stateDescription = count.toString()
            }.heightIn(min = OnvoSize.touch)
            .alpha(if (enabled) 1f else DISABLED_ALPHA),
        Alignment.Center,
    ) {
        Row(
            Modifier
                .clip(OnvoShape.pill)
                .background(surface)
                .heightIn(min = 36.dp)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            Arrangement.spacedBy(6.dp),
            Alignment.CenterVertically,
        ) {
            if (icon != null) Icon(icon, null, isSolid = isOn, size = 17.dp.besideText(), tint = ink)
            Label(title, style = type.meta.copy(fontWeight = FontWeight.SemiBold), color = ink)
            if (count > 0) {
                val style = type.caption.copy(fontWeight = FontWeight.SemiBold).tabular()
                Label(shortCount(count), Modifier.alpha(0.64f), style, ink)
            }
            if (isOn && showsClear) Icon(OnvoIcon.Close, null, size = 13.dp.besideText(), tint = ink)
        }
    }
}

/** For a sticky header: covers the rows that scroll underneath. */
@Composable
fun Modifier.pinnedHeader(): Modifier = fillMaxWidth().background(OnvoTheme.colors.canvas).padding(vertical = OnvoSpacing.xs)

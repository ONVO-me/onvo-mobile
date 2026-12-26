package me.onvo.feature.player.sheet

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.design.components.ActionRow
import me.onvo.design.components.cardSurface
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.Haptic
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/** A page of the sheet that scrolls, with even space between its cards. */
@Composable
internal fun PanelPage(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) = Column(
    modifier
        .verticalScroll(rememberScrollState())
        .fillMaxWidth()
        .padding(horizontal = OnvoSpacing.page)
        .padding(top = OnvoSpacing.sm, bottom = OnvoSpacing.xxl),
    Arrangement.spacedBy(OnvoSpacing.xl),
    content = content,
)

/** Whether the text is so large that things next to each other no longer fit. */
@Composable
internal fun isTextLarge(): Boolean = LocalDensity.current.fontScale > 1.3f

/** Things of the same size side by side, or below each other when large text leaves no room. */
@Composable
internal fun AdaptiveRow(
    count: Int,
    modifier: Modifier = Modifier,
    spacing: Dp = OnvoSpacing.sm,
    item: @Composable (Int, Modifier) -> Unit,
) {
    if (isTextLarge()) {
        Column(modifier.fillMaxWidth(), Arrangement.spacedBy(spacing)) { repeat(count) { item(it, Modifier.fillMaxWidth()) } }
    } else {
        Row(modifier.fillMaxWidth().height(IntrinsicSize.Max), Arrangement.spacedBy(spacing)) {
            repeat(count) { item(it, Modifier.weight(1f).fillMaxHeight()) }
        }
    }
}

/** A row that shows and hides what belongs to it, right below. */
@Composable
internal fun DisclosureRow(
    title: String,
    icon: OnvoIcon,
    isOpen: Boolean,
    onChange: (Boolean) -> Unit,
    value: String? = null,
) {
    val state = tr(if (isOpen) "player.a11y.open" else "player.a11y.closed")
    ActionRow(title, { onChange(!isOpen) }, Modifier.semantics { stateDescription = state }, icon = icon, value = value) {
        Icon(if (isOpen) OnvoIcon.ChevronUp else OnvoIcon.ChevronDown, null, size = 18.dp, tint = OnvoTheme.colors.textTertiary)
    }
}

/** One of a few words, chosen in a menu that opens from the row. */
@Composable
internal fun <V> ChoiceRow(
    title: String,
    selection: V,
    choices: List<Pair<V, String>>,
    onSelect: (V) -> Unit,
    enabled: Boolean = true,
) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        ActionRow(title, { isOpen = true }, value = choices.firstOrNull { it.first == selection }?.second, enabled = enabled) {
            Icon(OnvoIcon.ChevronDown, null, size = 18.dp, tint = OnvoTheme.colors.textTertiary)
        }
        // The menu belongs to the value at the end of the row.
        Box(Modifier.align(Alignment.CenterEnd).padding(end = OnvoSpacing.lg)) {
            OnvoMenu(
                isOpen,
                { isOpen = false },
                choices.map { (value, name) -> MenuEntry(name, null, isChecked = value == selection) { onSelect(value) } },
            )
        }
    }
}

/** One of a few big choices. The chosen one wears the lemon ring. */
@Composable
internal fun ChoiceTile(
    isOn: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val ring by animateColorAsState(if (isOn) OnvoTheme.colors.ring else Color.Transparent, OnvoTheme.motion.fade())
    Box(
        modifier
            .pressable(onClick, role = Role.RadioButton, shape = OnvoShape.xl, haptic = Haptic.Select)
            .semantics { selected = isOn }
            .cardSurface(OnvoShape.xl, isRaised = true)
            .border(2.dp, ring, OnvoShape.xl)
            .heightIn(min = 56.dp)
            .padding(horizontal = 10.dp, vertical = OnvoSpacing.sm),
        Alignment.CenterStart,
    ) { content() }
}

/** The title of a part of the sheet that has no card around it. */
@Composable
internal fun PanelTitle(
    text: String,
    modifier: Modifier = Modifier,
) = Text(text, modifier.semantics { heading() }, color = OnvoTheme.colors.text, style = OnvoTheme.type.title2)

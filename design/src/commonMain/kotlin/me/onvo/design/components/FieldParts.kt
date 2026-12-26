package me.onvo.design.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.onvo.core.format.OnvoFormat
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.Label
import me.onvo.design.text.tabular
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoTheme

/** The small cross inside a field. */
@Composable
fun ClearButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.pressable(scale = 0.9f, onClick = onClick).named(tr("ui.field.clear")).size(40.dp, 44.dp), Alignment.Center) {
        Icon(OnvoIcon.CloseCircle, null, isSolid = true, size = 19.dp, tint = OnvoTheme.colors.textTertiary)
    }
}

/** "12/80", red above the limit. */
@Composable
fun CharacterCount(
    count: Int,
    limit: Int,
    modifier: Modifier = Modifier,
) {
    val colors = OnvoTheme.colors
    val spoken = tr("ui.field.count", "used" to count, "total" to limit)
    Label(
        OnvoFormat.leftToRight("$count/$limit"),
        modifier.semantics { contentDescription = spoken },
        OnvoTheme.type.caption.tabular(),
        if (count > limit) colors.danger else colors.textTertiary,
    )
}

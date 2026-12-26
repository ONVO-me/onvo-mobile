package me.onvo.feature.agents.parts

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.onvo.design.components.OnvoRow
import me.onvo.design.components.pressableRow
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.theme.OnvoTheme

/** One of several answers, with a sentence about what it means. [icon] gives way to the check mark. */
@Composable
internal fun ChoiceRow(
    title: String,
    detail: String?,
    icon: OnvoIcon,
    isOn: Boolean,
    onClick: () -> Unit,
) {
    val colors = OnvoTheme.colors
    OnvoRow(
        title,
        Modifier.pressableRow(role = Role.RadioButton, onClick = onClick).semantics { selected = isOn },
        detail = detail,
        leading = {
            Icon(
                if (isOn) OnvoIcon.CheckCircle else icon,
                label = null,
                modifier = Modifier.padding(horizontal = 2.dp),
                isSolid = isOn,
                size = 22.dp,
                tint = if (isOn) colors.accent else colors.textSecondary,
            )
        },
    )
}

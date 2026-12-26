package me.onvo.design.controls

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/**
 * The top of a sheet: title, optional line below it, and a close button.
 *
 * @param onClose replaces closing the sheet, for example to ask about unsaved text. Null has no button.
 */
@Composable
fun SheetHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onClose: (() -> Unit)? = LocalSheetDismiss.current,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val lines = if (LocalDensity.current.fontScale > 1.3f) 4 else 2
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = OnvoSpacing.page, end = OnvoSpacing.page, top = OnvoSpacing.lg, bottom = OnvoSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Column(
            Modifier.weight(1f).semantics(mergeDescendants = true) { heading() },
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(title, style = OnvoTheme.type.title2, maxLines = lines, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = OnvoTheme.type.meta,
                    color = OnvoTheme.colors.textSecondary,
                    maxLines = lines,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing?.invoke()
        if (onClose != null) {
            IconButton(OnvoIcon.Close, tr("common.close"), onClose, surface = IconButtonSurface.Fill, size = 36.dp)
        }
    }
}

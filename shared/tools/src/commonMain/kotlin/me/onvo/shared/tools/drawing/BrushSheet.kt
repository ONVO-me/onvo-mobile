package me.onvo.shared.tools.drawing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlin.math.roundToInt
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/** The finer settings of the tool in hand. */
@Composable
internal fun BrushSheet(
    tools: BoardTools,
    onDismiss: () -> Unit,
) {
    val mode = tools.mode
    OnvoSheet(onDismiss) {
        SheetHeader(tr("tools.draw.settings"))
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = OnvoSpacing.page).padding(bottom = OnvoSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
        ) {
            if (mode != BoardMode.Ink(InkTool.Eraser)) {
                Setting(tr("tools.draw.opacity"), tools.opacity, from = 0.05f) { tools.opacity = it }
            }
            if (mode is BoardMode.Ink) {
                Setting(tr("tools.draw.smoothing"), tools.smoothing, tr("tools.draw.smoothingHint")) { tools.smoothing = it }
            }
            if (mode == BoardMode.Fill) {
                Setting(tr("tools.draw.tolerance"), tools.tolerance, tr("tools.draw.toleranceHint")) { tools.tolerance = it }
            }
        }
    }
}

@Composable
private fun Setting(
    title: String,
    value: Float,
    hint: String? = null,
    from: Float = 0f,
    onChange: (Float) -> Unit,
) {
    val percent = tr("tools.draw.percent", "n" to (value * 100).roundToInt())
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
            Text(title, Modifier.weight(1f), style = OnvoTheme.type.label)
            Text(percent, style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
        }
        InkSlider({ value }, onChange, title, range = from..1f, valueText = percent)
        if (hint != null) Text(hint, style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
    }
}

package me.onvo.feature.settings.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.SheetStyle
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing

/** A sheet that changes one thing: a title, a few fields and one button. */
@Composable
fun EditorSheet(
    title: String,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    canSave: Boolean,
    isSaving: Boolean,
    action: String = tr("settings.account.save"),
    style: SheetStyle = SheetStyle.Fitted,
    content: @Composable ColumnScope.() -> Unit,
) {
    OnvoSheet(onDismiss, style, canDismiss = !isSaving) {
        SheetHeader(title)
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.md),
            Arrangement.spacedBy(OnvoSpacing.lg),
            content = content,
        )
        OnvoButton(
            title = action,
            onClick = onSave,
            modifier = Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.md),
            size = ButtonSize.Large,
            fullWidth = true,
            isLoading = isSaving,
            enabled = canSave,
        )
    }
}

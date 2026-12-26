package me.onvo.design.controls

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Choices that need more words or more room than a menu. A tap closes the sheet first and then runs the entry. */
@Composable
fun ActionSheet(
    title: String,
    items: List<MenuEntry>,
    onDismiss: () -> Unit,
    message: String? = null,
) {
    OnvoSheet(onDismiss) {
        SheetHeader(title, subtitle = message)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
            val hasChecks = items.any { it.isChecked != null }
            for (item in items) {
                MenuRow(item, hasChecks) {
                    onDismiss()
                    item.onClick()
                }
            }
        }
    }
}

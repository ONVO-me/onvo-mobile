package me.onvo.feature.settings.appearance

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import me.onvo.core.text.AppLocale
import me.onvo.design.components.ActionRow
import me.onvo.design.components.EmptyState
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.SearchField
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.settings.LanguagePreference

/** Every language the app speaks (30 locales + System), searchable by native or English name. */
@Composable
fun LanguagePickerSheet(
    selected: LanguagePreference,
    deviceLanguage: LanguagePreference,
    onSelect: (LanguagePreference) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val trimmed = query.trim()
    val selectable =
        remember(selected, trimmed) {
            val all = LanguagePreference.selectable
            if (trimmed.isEmpty()) {
                val chosen = all.filter { it == selected }
                val rest = all.filter { it != selected }
                chosen + rest
            } else {
                all.filter { pref ->
                    val locale = AppLocale.of(pref.code) ?: return@filter false
                    locale.nativeName.contains(trimmed, ignoreCase = true) ||
                        locale.englishName.contains(trimmed, ignoreCase = true) ||
                        locale.code.contains(trimmed, ignoreCase = true)
                }
            }
        }
    OnvoSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().heightIn(max = 580.dp)) {
            SheetHeader(tr("appearance.language"), onClose = onDismiss)
            SearchField(
                text = query,
                onTextChange = { query = it },
                prompt = tr("appearance.language.search"),
                modifier = Modifier.padding(horizontal = OnvoSpacing.page).padding(bottom = OnvoSpacing.sm),
            )
            LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                if (trimmed.isEmpty()) {
                    item(key = "system") {
                        ActionRow(
                            title = tr("settings.look.deviceLanguage"),
                            detail = AppLocale.nativeName(deviceLanguage.code),
                            accessory = if (selected == LanguagePreference.System) RowAccessory.Check else RowAccessory.None,
                            onClick = {
                                onDismiss()
                                if (selected != LanguagePreference.System) onSelect(LanguagePreference.System)
                            },
                        )
                    }
                }
                items(selectable, key = { it.code }, contentType = { "language" }) { pref ->
                    val locale = AppLocale.of(pref.code)
                    val title = locale?.nativeName ?: pref.code
                    val detail = locale?.englishName?.takeIf { it != title }
                    ActionRow(
                        title = title,
                        detail = detail,
                        accessory = if (selected == pref) RowAccessory.Check else RowAccessory.None,
                        onClick = {
                            onDismiss()
                            if (selected != pref) onSelect(pref)
                        },
                    )
                }
                if (selectable.isEmpty()) {
                    item(key = "empty") {
                        EmptyState(
                            title = tr("appearance.language.noResults"),
                            icon = OnvoIcon.Search,
                            modifier = Modifier.padding(OnvoSpacing.xl),
                        )
                    }
                }
            }
        }
    }
}

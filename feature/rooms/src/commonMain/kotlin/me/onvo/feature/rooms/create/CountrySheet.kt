package me.onvo.feature.rooms.create

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import me.onvo.core.format.OnvoCountry
import me.onvo.design.components.ActionRow
import me.onvo.design.components.Chip
import me.onvo.design.components.ChipRow
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.Hint
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.SearchField
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.SheetStyle
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/** Whose players may come in. An empty list is for everyone. */
@Composable
internal fun CountrySheet(
    chosen: List<String>,
    own: String?,
    onToggle: (String) -> Unit,
    onDismiss: () -> Unit,
) = OnvoSheet(onDismiss, SheetStyle.Tall) { CountryChoice(chosen, own, onToggle) }

@Composable
internal fun ColumnScope.CountryChoice(
    chosen: List<String>,
    own: String?,
    onToggle: (String) -> Unit,
) {
    val language = LocalLanguage.current
    var query by remember { mutableStateOf("") }
    val countries = remember(query, language) { OnvoCountry.matching(query, language) }
    SheetHeader(
        tr("rooms.setup.countries"),
        subtitle = if (chosen.isEmpty()) tr("rooms.setup.countries.everyone") else tr("rooms.filter.selected", "count" to chosen.size),
    )
    SearchField(query, { query = it }, tr("rooms.setup.countries.search"), Modifier.padding(horizontal = OnvoSpacing.page))
    AnimatedVisibility(chosen.isNotEmpty(), enter = OnvoTheme.motion.unfold, exit = OnvoTheme.motion.fold) {
        ChipRow(Modifier.padding(top = OnvoSpacing.sm)) {
            for (code in chosen) {
                val label = OnvoCountry.byCode[code]?.label(language) ?: code
                val remove = tr("rooms.setup.countries.remove", "country" to OnvoCountry.name(code, language))
                Chip(label, { onToggle(code) }, Modifier.semantics { contentDescription = remove }, isOn = true, showsClear = true)
            }
        }
    }
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = OnvoSpacing.xl)) {
        item("note") {
            Column(Modifier.padding(OnvoSpacing.page), Arrangement.spacedBy(OnvoSpacing.sm)) {
                Hint(tr("rooms.setup.countries.note"))
                if (own != null && chosen.isNotEmpty() && own.uppercase() !in chosen) {
                    Hint(tr("rooms.setup.countries.host"), icon = OnvoIcon.Info)
                }
            }
        }
        items(countries, key = { it.id }) { country ->
            val isChosen = country.id in chosen
            ActionRow(
                country.label(language),
                { onToggle(country.id) },
                Modifier.semantics { selected = isChosen },
                accessory = if (isChosen) RowAccessory.Check else RowAccessory.None,
            )
        }
        if (countries.isEmpty()) item("none") { EmptyState(tr("rooms.setup.countries.none"), art = EmptyArt.Search) }
    }
}

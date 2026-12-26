package me.onvo.feature.inbox.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.design.components.SearchField
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.SheetStyle
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.feature.inbox.list.column
import me.onvo.shared.people.PersonRow
import me.onvo.shared.people.picker.PeoplePickerState
import me.onvo.shared.people.picker.peopleChoices
import org.koin.compose.viewmodel.koinViewModel

/** Chooses who to write to. */
@Composable
internal fun NewMessageSheet(
    onDismiss: () -> Unit,
    onNewGroup: () -> Unit,
    onPick: (Author) -> Unit,
) {
    val model = koinViewModel<NewMessageViewModel>()
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(model) { model.onIntent(NewMessageIntent.Appeared) }
    OnvoSheet(onDismiss, SheetStyle.Tall) { NewMessagePage(state, model::onIntent, onNewGroup, onPick) }
}

@Composable
internal fun ColumnScope.NewMessagePage(
    state: PeoplePickerState,
    onIntent: (NewMessageIntent) -> Unit,
    onNewGroup: () -> Unit,
    onPick: (Author) -> Unit,
) {
    SheetHeader(tr("inbox.list.new"))
    SearchField(
        text = state.query,
        onTextChange = { onIntent(NewMessageIntent.Search(it)) },
        prompt = tr("inbox.group.search"),
        modifier = Modifier.align(Alignment.CenterHorizontally).column().padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.sm),
        isLoading = state.isSearching,
        focusesOnAppear = true,
    )
    LazyColumn(
        Modifier.weight(1f).fillMaxWidth(),
        contentPadding = PaddingValues(bottom = OnvoSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (state.found == null) item("group") { NewGroup(onNewGroup) }
        peopleChoices(state, { onIntent(NewMessageIntent.Retry) }) { person ->
            PersonRow(person, hasMenu = false, onClick = { onPick(person) })
        }
    }
}

@Composable
private fun NewGroup(onClick: () -> Unit) {
    val colors = OnvoTheme.colors
    Row(
        Modifier
            .column()
            .padding(horizontal = OnvoSpacing.page)
            .pressable(onClick = onClick)
            .heightIn(min = 64.dp),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(46.dp).background(colors.action, CircleShape), contentAlignment = Alignment.Center) {
            Icon(OnvoIcon.People, null, isSolid = true, size = 22.dp, tint = colors.onAction)
        }
        Text(tr("inbox.list.newGroup"), Modifier.weight(1f), style = OnvoTheme.type.label)
        Icon(OnvoIcon.ChevronRight, null, size = 18.dp, tint = colors.textTertiary)
    }
}

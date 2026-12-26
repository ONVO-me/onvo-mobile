package me.onvo.design.components

import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.format.OnvoCountry
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/**
 * One choice from a longer list, for a sheet or a page: languages, topics, devices. With [onSearch]
 * a field above the list calls it for every change, and [choices] holds what was found.
 *
 * The row of [saving] shows a wheel and the others wait.
 */
@Composable
fun <V> ListPicker(
    selection: V?,
    choices: ImmutableList<Choice<V>>,
    onSelect: (V) -> Unit,
    modifier: Modifier = Modifier,
    query: String = "",
    onSearch: ((String) -> Unit)? = null,
    searchPrompt: String = tr("ui.picker.search"),
    emptyTitle: String = tr("ui.picker.empty"),
    saving: V? = null,
    leading: (@Composable (V) -> Unit)? = null,
) {
    val list = rememberLazyListState()
    val focus = LocalFocusManager.current
    // The best match is at the top.
    LaunchedEffect(query) { list.requestScrollToItem(0) }
    // Scrolling through results needs the room of the keyboard.
    val isDragged by list.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(isDragged) { if (isDragged) focus.clearFocus() }
    Column(modifier.fillMaxWidth().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (onSearch != null) {
            SearchField(
                query,
                onSearch,
                searchPrompt,
                Modifier.widthIn(max = OnvoSize.readable).padding(horizontal = OnvoSpacing.page).padding(bottom = OnvoSpacing.sm),
            )
        }
        LazyColumn(
            Modifier.widthIn(max = OnvoSize.readable).weight(1f, fill = false),
            list,
            contentPadding = PaddingValues(bottom = OnvoSpacing.xl),
        ) {
            items(choices, key = { it.value.toString() }, contentType = { "choice" }) { choice ->
                ActionRow(
                    choice.title,
                    { onSelect(choice.value) },
                    icon = choice.icon,
                    value = choice.note,
                    accessory = if (choice.value == selection && saving == null) RowAccessory.Check else RowAccessory.None,
                    isLoading = saving != null && choice.value == saving,
                    enabled = saving == null || choice.value == saving,
                    leading = leading?.let { { it(choice.value) } },
                )
            }
            if (choices.isEmpty()) item("empty") { EmptyState(emptyTitle, icon = OnvoIcon.Search) }
        }
    }
}

/**
 * Countries by their name in the language of the app. The chosen one stands first until somebody
 * searches. [without] leaves out countries that are already in a list, by their code.
 */
@Composable
fun CountryPicker(
    selection: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    without: Set<String> = emptySet(),
    saving: String? = null,
) {
    val language = LocalLanguage.current
    var query by rememberSaveable { mutableStateOf("") }
    val own = selection?.uppercase()
    // Its place must not change under the finger that just chose another one.
    val first = remember { own }
    val choices =
        remember(query, language, without) {
            val found = OnvoCountry.matching(query, language, without)
            val sorted = if (query.isBlank() && first != null) found.sortedByDescending { it.id == first } else found
            sorted.map { Choice(it.id, it.name(language)) }.toImmutableList()
        }
    ListPicker(
        own,
        choices,
        onSelect,
        modifier,
        query,
        { query = it },
        tr("ui.country.search"),
        tr("ui.country.empty"),
        saving?.uppercase(),
    ) { code -> CountryFlag(code) }
}

/** The flag of a country code. A name always stands beside it, so TalkBack skips it. */
@Composable
fun CountryFlag(
    code: String,
    modifier: Modifier = Modifier,
) {
    val flag = OnvoCountry.byCode[code.uppercase()]?.flag ?: return
    Text(flag, modifier.clearAndSetSemantics {}, style = OnvoTheme.type.title)
}

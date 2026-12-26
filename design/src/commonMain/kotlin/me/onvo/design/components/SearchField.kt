package me.onvo.design.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.Spinner
import me.onvo.design.controls.pressable
import me.onvo.design.glass.glass
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.opticallyCentered
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme

enum class SearchSurface {
    /** On a page. */
    Fill,

    /** Floating over content. */
    Glass,
}

/**
 * Search with a button to clear it. With [onCancel] the magnifier turns into an arrow that leaves
 * the search while it is in use: it clears the text, closes the keyboard and then calls [onCancel].
 *
 * [isLoading] turns the magnifier into a spinner while results are on their way.
 * [focusesOnAppear] is for a page that is opened in order to search.
 */
@Composable
fun SearchField(
    text: String,
    onTextChange: (String) -> Unit,
    prompt: String,
    modifier: Modifier = Modifier,
    surface: SearchSurface = SearchSurface.Fill,
    isLoading: Boolean = false,
    focusesOnAppear: Boolean = false,
    focusRequester: FocusRequester = remember { FocusRequester() },
    onSearch: ((String) -> Unit)? = null,
    onCancel: (() -> Unit)? = null,
) {
    val colors = OnvoTheme.colors
    val source = remember { MutableInteractionSource() }
    val isFocused by source.collectIsFocusedAsState()
    val field = rememberFieldText(text)
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val words = OnvoTheme.type.callout.copy(textDirection = TextDirection.Content)
    if (focusesOnAppear) LaunchedEffect(Unit) { focusRequester.requestFocus() }
    val back = if (surface == SearchSurface.Glass) Modifier.glass() else Modifier.clip(OnvoShape.pill).background(colors.fill)
    BareField(
        field = field,
        onTextChange = onTextChange,
        modifier = modifier.fillMaxWidth().focusRequester(focusRequester).semantics { contentDescription = prompt },
        enabled = true,
        style = words,
        keyboardOptions =
            KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Search,
            ),
        keyboardActions =
            KeyboardActions(
                onSearch = {
                    keyboard?.hide()
                    onSearch?.invoke(field.value.text)
                },
            ),
        source = source,
    ) { inner ->
        Row(back.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            SearchLead(
                when {
                    onCancel != null && (isFocused || field.value.text.isNotEmpty()) -> Lead.Leave
                    isLoading -> Lead.Wait
                    else -> Lead.Search
                },
            ) {
                field.clear()?.let(onTextChange)
                focus.clearFocus()
                onCancel?.invoke()
            }
            Box(Modifier.weight(1f).opticallyCentered(words, field.value.text.ifEmpty { prompt })) {
                if (field.value.text.isEmpty()) Prompt(prompt, words)
                inner()
            }
            if (isLoading && onCancel != null && (isFocused || field.value.text.isNotEmpty())) {
                Spinner(size = 17.dp, color = colors.textSecondary)
            }
            if (field.value.text.isNotEmpty()) {
                ClearButton({
                    field.clear()?.let(onTextChange)
                    focusRequester.requestFocus()
                })
                Spacer(Modifier.width(4.dp))
            } else {
                Spacer(Modifier.width(16.dp))
            }
        }
    }
}

private enum class Lead { Search, Wait, Leave }

@Composable
private fun SearchLead(
    lead: Lead,
    onLeave: () -> Unit,
) {
    val colors = OnvoTheme.colors
    AnimatedContent(lead, transitionSpec = { fadeSwap }) { shown ->
        when (shown) {
            Lead.Leave ->
                Box(Modifier.pressable(scale = 0.9f, onClick = onLeave).named(tr("common.cancel")).size(48.dp), Alignment.Center) {
                    Icon(OnvoIcon.ArrowLeft, null, size = 21.dp.besideText(), tint = colors.text)
                }
            Lead.Wait -> Box(Modifier.size(48.dp), Alignment.Center) { Spinner(size = 18.dp, color = colors.textSecondary) }
            Lead.Search ->
                Box(
                    Modifier.size(48.dp),
                    Alignment.Center,
                ) { Icon(OnvoIcon.Search, null, size = 20.dp.besideText(), tint = colors.textSecondary) }
        }
    }
}

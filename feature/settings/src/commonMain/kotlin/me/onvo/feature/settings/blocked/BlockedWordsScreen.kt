package me.onvo.feature.settings.blocked

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.design.components.EmptyState
import me.onvo.design.components.ErrorState
import me.onvo.design.components.FlowLayout
import me.onvo.design.components.OnvoTextField
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.account.BlockedWords
import me.onvo.feature.settings.common.SettingsEffects
import me.onvo.feature.settings.common.SettingsPage
import me.onvo.feature.settings.common.SettingsSkeleton
import me.onvo.feature.settings.common.text
import me.onvo.navigation.LocalNavigator
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun BlockedWordsRoot(model: BlockedWordsViewModel = koinViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    SettingsEffects(model.effects)
    BlockedWordsScreen(state, model::onIntent, LocalNavigator.current::back)
}

/** Words that keep a message away. */
@Composable
fun BlockedWordsScreen(
    state: BlockedWordsState,
    onIntent: (BlockedWordsIntent) -> Unit,
    onBack: () -> Unit,
) {
    SettingsPage(tr("settings.safety.blockedWords"), onBack) {
        Text(tr("settings.words.text"), style = OnvoTheme.type.callout, color = OnvoTheme.colors.textSecondary)
        val words = state.words
        when {
            // Saving now would replace a list that nobody can see.
            state.error != null ->
                ErrorState(state.error, onRetry = { onIntent(BlockedWordsIntent.Load) }, message = tr("settings.words.error"))
            words == null -> SettingsSkeleton(3)
            else -> {
                AddField(state, words.size, onIntent)
                if (words.isEmpty()) {
                    EmptyState(
                        title = tr("settings.words.emptyTitle"),
                        modifier = Modifier.fillMaxWidth(),
                        icon = OnvoIcon.Text,
                        message = tr("settings.words.emptyText"),
                    )
                } else {
                    FlowLayout(Modifier.fillMaxWidth().animateContentSize()) {
                        for (word in words) key(word) { WordChip(word, !state.isSaving) { onIntent(BlockedWordsIntent.Remove(word)) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddField(
    state: BlockedWordsState,
    count: Int,
    onIntent: (BlockedWordsIntent) -> Unit,
) {
    val focus = remember { FocusRequester() }
    val add = {
        // The keyboard stays, because words come in groups.
        focus.requestFocus()
        onIntent(BlockedWordsIntent.Add)
    }
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        OnvoTextField(
            label = tr("settings.safety.blockedWords"),
            text = state.text,
            onTextChange = { onIntent(BlockedWordsIntent.Type(it)) },
            prompt = tr("settings.words.placeholder"),
            error = state.problem?.text(),
            keyboardOptions =
                KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Done,
                ),
            focusRequester = focus,
            onImeAction = add,
        )
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md), Alignment.CenterVertically) {
            Text(
                text = if (count >= NEARLY_FULL) tr("settings.words.count", "count" to count, "max" to BlockedWords.LIMIT) else "",
                modifier = Modifier.weight(1f),
                style = OnvoTheme.type.meta,
                color = OnvoTheme.colors.textSecondary,
            )
            OnvoButton(
                title = tr("settings.safety.addWord"),
                onClick = add,
                icon = OnvoIcon.Plus,
                size = ButtonSize.Small,
                isLoading = state.isSaving,
                enabled = state.text.isNotBlank(),
            )
        }
    }
}

@Composable
private fun WordChip(
    word: String,
    enabled: Boolean,
    onRemove: () -> Unit,
) {
    Row(
        Modifier
            .pressable(onRemove, tr("settings.safety.removeWord", "word" to word), enabled = enabled, shape = OnvoShape.pill)
            .background(OnvoTheme.colors.fill, OnvoShape.pill)
            .heightIn(min = OnvoSize.touch)
            .padding(horizontal = 14.dp),
        Arrangement.spacedBy(6.dp),
        Alignment.CenterVertically,
    ) {
        Label(word, Modifier.weight(1f, fill = false), color = OnvoTheme.colors.text, maxLines = 2)
        Icon(OnvoIcon.Close, null, size = 14.dp, tint = OnvoTheme.colors.textSecondary)
    }
}

/** From here on it helps to know how much room is left. */
private const val NEARLY_FULL = 150

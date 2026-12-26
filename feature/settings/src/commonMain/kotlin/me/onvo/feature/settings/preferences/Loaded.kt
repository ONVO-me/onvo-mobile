package me.onvo.feature.settings.preferences

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import me.onvo.core.error.AppError
import me.onvo.design.components.ErrorState
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.components.ToggleRow
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.account.AccountPreferences
import me.onvo.domain.account.PreferenceKey
import me.onvo.feature.settings.common.SettingsSkeleton
import me.onvo.feature.settings.common.Words
import me.onvo.feature.settings.common.setting
import me.onvo.feature.settings.common.text

/** The preferences as soon as they are known. Before that a placeholder, or why there are none. */
@Composable
internal fun LoadedPreferences(
    preferences: AccountPreferences?,
    error: AppError?,
    isRefreshing: Boolean,
    onRetry: () -> Unit,
    vararg groups: Int,
    content: @Composable (AccountPreferences) -> Unit,
) {
    when {
        preferences != null -> content(preferences)
        error != null -> ErrorState(error, onRetry = onRetry, message = tr("settings.home.error"), isRetrying = isRefreshing)
        else -> SettingsSkeleton(*groups)
    }
}

/** One switch of the account. When its change was taken back, the reason stands right below it. */
@Composable
internal fun PreferenceToggle(
    key: PreferenceKey,
    title: String,
    icon: OnvoIcon,
    state: PreferencesPageState,
    onIntent: (PreferencesIntent) -> Unit,
    detail: String? = null,
    enabled: Boolean = true,
) {
    Column {
        ToggleRow(
            title = tr(title),
            isOn = state.preferences?.get(key) == true,
            onChange = { onIntent(PreferencesIntent.Set(key, it)) },
            modifier = Modifier.setting(title),
            detail = detail,
            icon = icon,
            enabled = enabled,
        )
        Failure(state.failures[key])
    }
}

@Composable
internal fun Failure(words: Words?) {
    if (words == null) return
    Hint(
        text = words.text(),
        modifier =
            Modifier
                .padding(horizontal = OnvoSpacing.lg)
                .padding(bottom = OnvoSpacing.sm)
                .semantics { liveRegion = LiveRegionMode.Polite },
        icon = OnvoIcon.Alert,
        tone = HintTone.Danger,
    )
}

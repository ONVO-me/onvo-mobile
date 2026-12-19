package me.onvo.ui.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nativra.ui.ExperimentalNativraUiApi
import io.github.nativra.ui.sheet.AdaptiveBottomSheet
import io.github.nativra.ui.sheet.rememberAdaptiveSheetState
import io.github.nativra.ui.tabs.AdaptiveTabItem
import io.github.nativra.ui.tabs.AdaptiveTabRow
import kotlinx.coroutines.launch
import me.onvo.domain.repository.LanguageRepository
import me.onvo.domain.repository.SettingsRepository
import me.onvo.domain.repository.ThemeRepository
import me.onvo.domain.settings.LanguagePreference
import me.onvo.domain.settings.ThemePreference
import me.onvo.ui.common.AppLocale
import me.onvo.ui.common.toAppLocale
import me.onvo.ui.common.tr
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoSpacing
import org.koin.compose.koinInject

/**
 * Live appearance + language sheet mirroring `apps/ios/Sources/Features/Shell/AppearanceSheet.swift`.
 *
 * Switching theme or language updates the local repositories immediately (non-destructive locale
 * switch via `OnvoLocaleProvider` — navigation state is never reset) and syncs the selection to
 * the server via [SettingsRepository.setTheme] / [SettingsRepository.setLanguage].
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalNativraUiApi::class)
@Composable
fun AppearanceSheet(
    onDismiss: () -> Unit,
    themeRepository: ThemeRepository = koinInject(),
    languageRepository: LanguageRepository = koinInject(),
    settingsRepository: SettingsRepository = koinInject(),
) {
    val sheetState = rememberAdaptiveSheetState(skipPartiallyExpanded = false)
    LaunchedEffect(Unit) { sheetState.show() }

    val scope = rememberCoroutineScope()
    val themePref by themeRepository.current.collectAsStateWithLifecycle(initialValue = ThemePreference.System)
    val languagePref by languageRepository.current.collectAsStateWithLifecycle(initialValue = LanguagePreference.English)
    val activeLocale = languagePref.toAppLocale()

    val themeOptions =
        listOf(
            ThemePreference.Light to "light",
            ThemePreference.Dark to "dark",
            ThemePreference.System to "system",
        )
    val selectedThemeIndex = themeOptions.indexOfFirst { it.first == themePref }.coerceAtLeast(0)

    val localeOptions =
        listOf(
            AppLocale.En to LanguagePreference.English,
            AppLocale.Ar to LanguagePreference.Arabic,
        )
    val selectedLocaleIndex = localeOptions.indexOfFirst { it.first == activeLocale }.coerceAtLeast(0)

    AdaptiveBottomSheet(
        onDismissRequest = onDismiss,
        adaptiveSheetState = sheetState,
        containerColor = OnvoColor.systemGroupedBackground,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = OnvoSpacing.lg)
                    .padding(bottom = OnvoSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = tr("appearance.theme"),
                    style = OnvoFont.headline,
                    color = OnvoColor.label,
                    modifier = Modifier.align(Alignment.Center),
                )
                Row(
                    modifier = Modifier.align(Alignment.CenterEnd),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(
                            text = tr("common.done"),
                            style = OnvoFont.body.copy(fontWeight = FontWeight.SemiBold),
                            color = OnvoColor.brand,
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
                Text(
                    text = tr("appearance.theme").uppercase(),
                    style = OnvoFont.footnote.copy(fontWeight = FontWeight.Medium),
                    color = OnvoColor.secondaryLabel,
                    modifier = Modifier.padding(horizontal = OnvoSpacing.xs),
                )
                AdaptiveTabRow(
                    selectedTabIndex = selectedThemeIndex,
                    tabs =
                        listOf(
                            AdaptiveTabItem(label = tr("appearance.light")),
                            AdaptiveTabItem(label = tr("appearance.dark")),
                            AdaptiveTabItem(label = tr("appearance.system")),
                        ),
                    onTabSelected = { index ->
                        val (choice, wire) = themeOptions.getOrNull(index) ?: return@AdaptiveTabRow
                        scope.launch {
                            themeRepository.set(choice)
                            settingsRepository.setTheme(wire)
                        }
                    },
                    equalWidth = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
                Text(
                    text = tr("appearance.language").uppercase(),
                    style = OnvoFont.footnote.copy(fontWeight = FontWeight.Medium),
                    color = OnvoColor.secondaryLabel,
                    modifier = Modifier.padding(horizontal = OnvoSpacing.xs),
                )
                AdaptiveTabRow(
                    selectedTabIndex = selectedLocaleIndex,
                    tabs =
                        listOf(
                            AdaptiveTabItem(label = tr("appearance.english")),
                            AdaptiveTabItem(label = tr("appearance.arabic")),
                        ),
                    onTabSelected = { index ->
                        val (locale, pref) = localeOptions.getOrNull(index) ?: return@AdaptiveTabRow
                        scope.launch {
                            languageRepository.set(pref)
                            settingsRepository.setLanguage(locale.code)
                        }
                    },
                    equalWidth = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(Modifier.height(OnvoSpacing.sm))
        }
    }
}

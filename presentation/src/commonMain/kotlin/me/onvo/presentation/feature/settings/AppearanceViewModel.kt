package me.onvo.presentation.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.repository.LanguageRepository
import me.onvo.domain.repository.SettingsRepository
import me.onvo.domain.repository.ThemeRepository
import me.onvo.domain.settings.LanguagePreference
import me.onvo.domain.settings.ThemePreference

sealed interface AppearanceEffect {
    data class Error(val error: AppError) : AppearanceEffect
}

/**
 * ViewModel for `AppearanceSettingsRoot` (ports iOS `AppearanceSettingsScreen`).
 *
 * Applies theme and language changes locally right away (non-destructive recomposition) and
 * persists them to `POST settings/preferences` in the background, emitting an error toast on failure.
 */
class AppearanceViewModel(
    private val themeRepository: ThemeRepository,
    private val languageRepository: LanguageRepository,
    private val settingsRepository: SettingsRepository,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    val theme: StateFlow<ThemePreference> =
        themeRepository.current.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ThemePreference.System,
        )

    val language: StateFlow<LanguagePreference> =
        languageRepository.current.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = LanguagePreference.English,
        )

    private val _effect = Channel<AppearanceEffect>(Channel.BUFFERED)
    val effect: Flow<AppearanceEffect> = _effect.receiveAsFlow()

    fun setTheme(preference: ThemePreference) {
        viewModelScope.launch {
            themeRepository.set(preference)
            val wire =
                when (preference) {
                    ThemePreference.Light -> "light"
                    ThemePreference.Dark -> "dark"
                    ThemePreference.System -> "system"
                }
            val result = withContext(dispatchers.io) { settingsRepository.setTheme(wire) }
            if (result is AppResult.Failure) {
                _effect.send(AppearanceEffect.Error(result.error))
            }
        }
    }

    fun setLanguage(preference: LanguagePreference) {
        viewModelScope.launch {
            languageRepository.set(preference)
            val wire = if (preference == LanguagePreference.Arabic) "ar" else "en"
            val result = withContext(dispatchers.io) { settingsRepository.setLanguage(wire) }
            if (result is AppResult.Failure) {
                _effect.send(AppearanceEffect.Error(result.error))
            }
        }
    }
}

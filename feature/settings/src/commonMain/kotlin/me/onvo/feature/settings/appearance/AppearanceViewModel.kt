package me.onvo.feature.settings.appearance

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import me.onvo.domain.account.PreferencesRepository
import me.onvo.domain.repository.LanguageRepository
import me.onvo.domain.repository.ThemeRepository
import me.onvo.domain.settings.Autoplay
import me.onvo.domain.settings.DevicePreferences
import me.onvo.domain.settings.DevicePreferencesRepository
import me.onvo.domain.settings.LanguagePreference
import me.onvo.domain.settings.ThemePreference
import me.onvo.feature.settings.common.SettingsViewModel
import me.onvo.platform.system.AppLanguages

@Immutable
data class AppearanceState(
    val theme: ThemePreference = ThemePreference.System,
    val language: LanguagePreference = LanguagePreference.System,
    /** What "System" means on this device. */
    val deviceLanguage: LanguagePreference = LanguagePreference.English,
    val device: DevicePreferences = DevicePreferences(),
)

sealed interface AppearanceIntent {
    data class SetTheme(
        val theme: ThemePreference,
    ) : AppearanceIntent

    data class SetLanguage(
        val language: LanguagePreference,
    ) : AppearanceIntent

    data class ReduceTransparency(
        val isOn: Boolean,
    ) : AppearanceIntent

    data class SetHaptics(
        val isOn: Boolean,
    ) : AppearanceIntent

    data class SetAutoplay(
        val autoplay: Autoplay,
    ) : AppearanceIntent

    data class SaveData(
        val isOn: Boolean,
    ) : AppearanceIntent
}

/** The look and the language. Everything but the language stays on this device. */
class AppearanceViewModel(
    private val themes: ThemeRepository,
    private val languages: LanguageRepository,
    private val device: DevicePreferencesRepository,
    private val preferences: PreferencesRepository,
    private val system: AppLanguages,
) : SettingsViewModel<AppearanceState, AppearanceIntent>(AppearanceState(deviceLanguage = system.first())) {
    init {
        themes.current.onEach { update { copy(theme = it) } }.launchIn(viewModelScope)
        languages.current.onEach { update { copy(language = it) } }.launchIn(viewModelScope)
        device.preferences.onEach { update { copy(device = it) } }.launchIn(viewModelScope)
    }

    override fun onIntent(intent: AppearanceIntent) {
        when (intent) {
            is AppearanceIntent.SetTheme -> viewModelScope.launch { themes.set(intent.theme) }
            is AppearanceIntent.SetLanguage -> setLanguage(intent.language)
            is AppearanceIntent.ReduceTransparency -> device.update { it.copy(reduceTransparency = intent.isOn) }
            is AppearanceIntent.SetHaptics -> device.update { it.copy(haptics = intent.isOn) }
            is AppearanceIntent.SetAutoplay -> device.update { it.copy(autoplay = intent.autoplay) }
            is AppearanceIntent.SaveData -> device.update { it.copy(dataSaver = intent.isOn) }
        }
    }

    private fun setLanguage(language: LanguagePreference) {
        if (language == state.value.language) return
        viewModelScope.launch {
            languages.set(language)
            val code = if (language == LanguagePreference.System) system.first().code() else language.code()
            system.choose(code.takeIf { language != LanguagePreference.System })
            // Mails and push messages follow.
            preferences.setLanguage(code)
        }
    }
}

/** The language ONVO speaks when it follows the device: the first one it knows. */
private fun AppLanguages.first(): LanguagePreference =
    if (ofDevice().firstOrNull { it == "ar" || it == "en" } == "ar") LanguagePreference.Arabic else LanguagePreference.English

private fun LanguagePreference.code(): String = if (this == LanguagePreference.Arabic) "ar" else "en"

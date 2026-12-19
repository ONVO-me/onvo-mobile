package me.onvo.ui.feature.settings

import me.onvo.presentation.feature.settings.AccountViewModel
import me.onvo.presentation.feature.settings.AppearanceViewModel
import me.onvo.presentation.feature.settings.BlockedAccountsViewModel
import me.onvo.presentation.feature.settings.BlockedWordsViewModel
import me.onvo.presentation.feature.settings.ChangePasswordViewModel
import me.onvo.presentation.feature.settings.EditFieldViewModel
import me.onvo.presentation.feature.settings.EditProfileViewModel
import me.onvo.presentation.feature.settings.OgLinkCardViewModel
import me.onvo.presentation.feature.settings.ScheduleViewModel
import me.onvo.presentation.feature.settings.SessionsViewModel
import me.onvo.presentation.feature.settings.SettingsPrefsViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/**
 * Koin bindings for the Settings feature. Included by `@shell` in `composeApp/di/AppModules.kt`.
 */
val settingsFeatureModule =
    module {
        viewModel {
            SettingsPrefsViewModel(
                settingsRepository = get(),
                authRepository = get(),
                statusRepository = get(),
                appEvents = get(),
                dispatchers = get(),
            )
        }
        viewModel {
            EditProfileViewModel(
                settingsRepository = get(),
                userRepository = get(),
                mediaRepository = get(),
                statusRepository = get(),
                dispatchers = get(),
            )
        }
        viewModel {
            AccountViewModel(
                settingsRepository = get(),
                accountControls = get(),
                authRepository = get(),
                statusRepository = get(),
                appEvents = get(),
                dispatchers = get(),
            )
        }
        viewModel {
            EditFieldViewModel(
                userRepository = get(),
                dispatchers = get(),
            )
        }
        viewModel {
            ChangePasswordViewModel(
                settingsRepository = get(),
                dispatchers = get(),
            )
        }
        viewModel {
            BlockedWordsViewModel(
                accountControls = get(),
                dispatchers = get(),
            )
        }
        viewModel {
            BlockedAccountsViewModel(
                blockingRepository = get(),
                dispatchers = get(),
            )
        }
        viewModel {
            ScheduleViewModel(
                accountControls = get(),
                dispatchers = get(),
            )
        }
        viewModel {
            SessionsViewModel(
                accountControls = get(),
                authRepository = get(),
                statusRepository = get(),
                appEvents = get(),
                dispatchers = get(),
            )
        }
        viewModel {
            AppearanceViewModel(
                themeRepository = get(),
                languageRepository = get(),
                settingsRepository = get(),
                dispatchers = get(),
            )
        }
        viewModel {
            OgLinkCardViewModel(
                accountControls = get(),
                dispatchers = get(),
            )
        }
    }

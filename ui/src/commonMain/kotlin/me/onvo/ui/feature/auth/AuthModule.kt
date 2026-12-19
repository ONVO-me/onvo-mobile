package me.onvo.ui.feature.auth

import me.onvo.presentation.feature.auth.AuthViewModel
import me.onvo.presentation.feature.auth.ForgotPasswordViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/**
 * Koin module for the auth feature (`AuthViewModel` and `ForgotPasswordViewModel`).
 * Included in `composeApp/di/AppModules.kt` by the shell module.
 */
val authFeatureModule =
    module {
        viewModel {
            AuthViewModel(
                savedStateHandle = get(),
                authRepository = get(),
                dispatchers = get(),
            )
        }
        viewModel {
            ForgotPasswordViewModel(
                authRepository = get(),
                dispatchers = get(),
            )
        }
    }

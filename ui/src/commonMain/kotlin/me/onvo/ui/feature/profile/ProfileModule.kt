package me.onvo.ui.feature.profile

import me.onvo.presentation.feature.profile.MyCommentsViewModel
import me.onvo.presentation.feature.profile.ProfilePeopleViewModel
import me.onvo.presentation.feature.profile.ProfileViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/**
 * Koin bindings for the Profile feature ViewModels (lives in `:ui` where Koin DSL is on the
 * classpath; `:presentation` stays Koin-free). `@shell` can include this in `AppModules.kt`.
 */
val profileFeatureModule =
    module {
        viewModel {
            ProfileViewModel(
                userRepository = get(),
                feedRepository = get(),
                interactions = get(),
                dispatchers = get(),
                blocking = get(),
                storiesRepository = get(),
            )
        }
        viewModel {
            ProfilePeopleViewModel(
                repository = get(),
                dispatchers = get(),
                interactions = get(),
            )
        }
        viewModel {
            MyCommentsViewModel(
                repository = get(),
                interactions = get(),
                dispatchers = get(),
            )
        }
    }

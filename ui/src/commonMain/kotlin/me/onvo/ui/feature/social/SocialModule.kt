package me.onvo.ui.feature.social

import me.onvo.presentation.feature.social.PeopleListViewModel
import me.onvo.presentation.feature.social.ReportSheetViewModel
import me.onvo.presentation.feature.social.SuggestedUsersViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val socialFeatureModule =
    module {
        viewModel { ReportSheetViewModel(repository = get(), dispatchers = get()) }
        viewModel { PeopleListViewModel(feedRepository = get(), dispatchers = get()) }
        viewModel {
            SuggestedUsersViewModel(
                searchRepository = get(),
                userRepository = get(),
                dispatchers = get(),
            )
        }
    }

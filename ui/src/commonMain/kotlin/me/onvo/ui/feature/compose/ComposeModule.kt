package me.onvo.ui.feature.compose

import me.onvo.presentation.feature.compose.AnswerComposerViewModel
import me.onvo.presentation.feature.compose.AskComposerViewModel
import me.onvo.presentation.feature.compose.CatalogSearchViewModel
import me.onvo.presentation.feature.compose.ComposeViewModel
import me.onvo.presentation.feature.compose.EditMessageViewModel
import me.onvo.presentation.feature.compose.QuoteComposerViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** Koin bindings for all composer ViewModels in `me.onvo.presentation.feature.compose`. */
val composeFeatureModule = module {
    viewModel { ComposeViewModel(get(), get(), get(), get()) }
    viewModel { AnswerComposerViewModel(get(), get(), get(), get()) }
    viewModel { QuoteComposerViewModel(get(), get(), get()) }
    viewModel { EditMessageViewModel(get(), get(), get()) }
    viewModel { AskComposerViewModel(get(), get(), get()) }
    viewModel { CatalogSearchViewModel(get(), get()) }
}

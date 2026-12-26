package me.onvo.feature.player.ui

import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

internal val playerUiModule =
    module {
        viewModel { PlayerViewModel(get(), get(), get(), get(), get()) }
    }

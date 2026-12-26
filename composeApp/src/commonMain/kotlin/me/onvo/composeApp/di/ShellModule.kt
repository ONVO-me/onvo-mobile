package me.onvo.composeApp.di

import me.onvo.composeApp.shell.ShellViewModel
import me.onvo.design.controls.ToastCenter
import me.onvo.navigation.PublicAddress
import me.onvo.platform.push.PushTaps
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** The frame of the app. */
val shellModule =
    module {
        single { ToastCenter() }
        viewModel {
            ShellViewModel(
                saved = get(),
                session = get(),
                live = get(),
                play = get(),
                network = get(),
                links = get<PublicAddress>()::read,
                pushes = PushTaps.taps,
            )
        }
    }

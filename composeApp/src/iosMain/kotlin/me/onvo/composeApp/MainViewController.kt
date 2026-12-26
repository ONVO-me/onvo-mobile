@file:OptIn(kotlin.experimental.ExperimentalNativeApi::class, kotlinx.cinterop.ExperimentalForeignApi::class)

package me.onvo.composeApp

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.window.ComposeUIViewController
import kotlin.native.setUnhandledExceptionHook
import kotlin.native.terminateWithUnhandledException
import me.onvo.composeApp.arrivals.Arrival
import me.onvo.composeApp.arrivals.Asked
import me.onvo.composeApp.arrivals.arrivalOf
import me.onvo.composeApp.di.appModules
import me.onvo.composeApp.shell.OnvoRoot
import me.onvo.composeApp.shell.ShellViewModel
import me.onvo.composeApp.shell.startBackground
import me.onvo.design.media.OnvoImages
import me.onvo.navigation.PublicAddress
import me.onvo.platform.system.PlatformDeepLinkBus
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.context.startKoin
import platform.Foundation.NSLocale
import platform.Foundation.NSLog
import platform.Foundation.preferredLanguages

/** Entry point consumed by iosApp/iOSApp.swift. */
fun MainViewController() = ComposeUIViewController(
    configure = {
        // Configurations like onFocusBehavior, opaque, etc., go here.
    },
) {
    WithAppOwners {
        val shell = koinViewModel<ShellViewModel>()
        val addresses = koinInject<PublicAddress>()
        LaunchedEffect(shell) {
            fun handleUrl(url: String) {
                val arrival = arrivalOf(Asked(Asked.Kind.View, address = url), addresses::read)
                when (arrival) {
                    is Arrival.Link -> shell.receive(arrival.link)
                    is Arrival.Post -> shell.receive(arrival.draft)
                    Arrival.NewRoom -> shell.receiveNewRoom()
                    is Arrival.GameFile -> shell.receiveFile(arrival.address)
                    is Arrival.SignInAnswer, null -> Unit
                }
            }
            PlatformDeepLinkBus.consumePending()?.let(::handleUrl)
            PlatformDeepLinkBus.urls.collect(::handleUrl)
        }
        OnvoRoot(shell)
    }
}

/** Bootstraps Koin from Swift via `MainViewControllerKt.initializeKoin()`. */
fun initializeKoin() {
    setUnhandledExceptionHook { throwable ->
        val trace = throwable.stackTraceToString()
        println("[ONVO] Unhandled Kotlin exception:\n$trace")
        NSLog("[ONVO] Unhandled Kotlin exception:\n%@", trace)
        terminateWithUnhandledException(throwable)
    }
    val koinApp = startKoin { modules(appModules()) }
    OnvoImages.install()
    koinApp.koin.startBackground {
        (NSLocale.preferredLanguages.firstOrNull() as? String)
            ?.substringBefore('-')
            ?.substringBefore('_')
            ?.lowercase()
            ?: "en"
    }
}

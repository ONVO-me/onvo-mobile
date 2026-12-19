package me.onvo.composeApp

import androidx.compose.ui.window.ComposeUIViewController
import me.onvo.composeApp.di.appModules
import me.onvo.platform.providePlatformInfo
import org.koin.core.context.startKoin
import platform.Foundation.NSProcessInfo

private fun isIosDemoMode(): Boolean {
    if (!providePlatformInfo().isDebug) return false
    val process = NSProcessInfo.processInfo
    val hasFlag = process.arguments.any { it?.toString() == "--demo" }
    val hasEnv = process.environment["ONVO_DEMO"]?.toString() == "1"
    return hasFlag || hasEnv
}

/** Entry point consumed by iosApp/iOSApp.swift. */
fun MainViewController() =
    ComposeUIViewController(
        configure = {
            // Default UIKit host configuration.
        },
    ) {
        App(demoMode = isIosDemoMode())
    }

/** Bootstraps Koin from Swift via `MainViewControllerKt.initializeKoin()`. */
fun initializeKoin() {
    startKoin { modules(appModules(demoMode = isIosDemoMode())) }
}

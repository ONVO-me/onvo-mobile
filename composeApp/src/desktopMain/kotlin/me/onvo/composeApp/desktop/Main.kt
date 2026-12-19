package me.onvo.composeApp.desktop

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import me.onvo.composeApp.App
import me.onvo.composeApp.di.appModules
import org.koin.core.context.startKoin

fun main(args: Array<String>) {
    Thread.setDefaultUncaughtExceptionHandler { thread, t ->
        System.err.println("[ONVO] Uncaught exception on thread ${thread.name}:")
        t.printStackTrace(System.err)
    }
    val demoMode = "--demo" in args || System.getenv("ONVO_DEMO") == "1"
    startKoin { modules(appModules(demoMode = demoMode)) }
    application {
        Window(onCloseRequest = ::exitApplication, title = "ONVO") {
            App(demoMode = demoMode)
        }
    }
}

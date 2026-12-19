package me.onvo.composeApp

import androidx.lifecycle.ViewModelProvider
import me.onvo.platform.fingerprint.DeviceFingerprintProvider

internal actual fun platformDefaultViewModelFactory(): ViewModelProvider.Factory = ViewModelProvider.NewInstanceFactory.instance

internal actual fun installPlatformUncaughtHandler(onError: (String) -> Unit): () -> Unit {
    val previous = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, t ->
        System.err.println("[ONVO] composition uncaught on ${thread.name}:")
        t.printStackTrace(System.err)
        onError("[${thread.name}] ${t::class.simpleName}: ${t.message}\n${t.stackTraceToString()}")
        previous?.uncaughtException(thread, t)
    }
    return { Thread.setDefaultUncaughtExceptionHandler(previous) }
}

internal actual fun createDeviceFingerprintProvider(): DeviceFingerprintProvider = DeviceFingerprintProvider()

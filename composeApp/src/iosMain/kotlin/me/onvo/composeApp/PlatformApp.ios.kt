package me.onvo.composeApp

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.viewModelFactory
import me.onvo.platform.fingerprint.DeviceFingerprintProvider

internal actual fun platformDefaultViewModelFactory(): ViewModelProvider.Factory =
    viewModelFactory { } // empty fallback; real ViewModels come from Koin's factory

internal actual fun installPlatformUncaughtHandler(onError: (String) -> Unit): () -> Unit = { }

internal actual fun createDeviceFingerprintProvider(): DeviceFingerprintProvider = DeviceFingerprintProvider()

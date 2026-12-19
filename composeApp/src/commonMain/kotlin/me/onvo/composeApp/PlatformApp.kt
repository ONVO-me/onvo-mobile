package me.onvo.composeApp

import androidx.lifecycle.ViewModelProvider
import me.onvo.platform.fingerprint.DeviceFingerprintProvider

/**
 * Platform fallback ViewModel factory. JVM (Android/Desktop) uses
 * `ViewModelProvider.NewInstanceFactory`; Kotlin/Native (iOS) has no such class, so it
 * returns an empty factory (the real ViewModels are created by Koin's factory anyway).
 */
internal expect fun platformDefaultViewModelFactory(): ViewModelProvider.Factory

/**
 * Installs a platform global uncaught-exception sink that reports a formatted message via
 * [onError]; returns a dispose lambda. JVM hooks `Thread.setDefaultUncaughtExceptionHandler`;
 * iOS is a no-op (no JVM `Thread`/`System`).
 */
internal expect fun installPlatformUncaughtHandler(onError: (String) -> Unit): () -> Unit

/** Instantiates platform [DeviceFingerprintProvider] (its `expect` lacks a common default ctor). */
internal expect fun createDeviceFingerprintProvider(): DeviceFingerprintProvider

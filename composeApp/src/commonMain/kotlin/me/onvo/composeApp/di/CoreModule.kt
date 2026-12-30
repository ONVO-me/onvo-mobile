package me.onvo.composeApp.di

import co.touchlab.kermit.Severity
import me.onvo.core.crash.CrashReporter
import me.onvo.core.crash.CrashReporting
import me.onvo.core.crash.NoOpCrashReporter
import me.onvo.core.dispatcher.DefaultDispatcherProvider
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.flag.FeatureFlagProvider
import me.onvo.core.flag.StaticFeatureFlagProvider
import me.onvo.core.log.AppLogger
import me.onvo.core.log.KermitAppLogger
import me.onvo.platform.PlatformInfo
import org.koin.dsl.module

/** What every layer needs: logs, dispatchers, the scope of the app. */
val coreModule =
    module {
        single<AppLogger> {
            val isDebug = getOrNull<PlatformInfo>()?.isDebug ?: false
            KermitAppLogger(minSeverity = if (isDebug) Severity.Verbose else Severity.Warn)
        }
        single<DispatcherProvider> { DefaultDispatcherProvider() }
        // Application-lifetime scope for navigation-surviving work (uploads, destructive account
        // mutations) launched from composables that have no ViewModel of their own.
        single {
            me.onvo.core.dispatcher.AppCoroutineScope(
                kotlinx.coroutines.CoroutineScope(
                    kotlinx.coroutines.SupervisorJob() + get<DispatcherProvider>().default,
                ),
            )
        }
        // overridden per platform when available. createdAtStart + install() wires the resolved
        // reporter into the process-wide CrashReporting handle (M26) so dependency-free code like
        // Throwable.toAppError() can report swallowed non-fatals.
        single<CrashReporter>(createdAtStart = true) {
            NoOpCrashReporter().also { CrashReporting.install(it) }
        }
        single<FeatureFlagProvider> { StaticFeatureFlagProvider() }
    }

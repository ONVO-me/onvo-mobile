@file:OptIn(
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlinx.coroutines.ExperimentalCoroutinesApi::class,
)

package me.onvo.composeApp

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.window.ComposeUIViewController
import kotlin.native.Platform
import kotlin.native.setUnhandledExceptionHook
import kotlin.native.terminateWithUnhandledException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import me.onvo.composeApp.arrivals.Arrival
import me.onvo.composeApp.arrivals.Asked
import me.onvo.composeApp.arrivals.arrivalOf
import me.onvo.composeApp.di.appModules
import me.onvo.composeApp.shell.OnvoRoot
import me.onvo.composeApp.shell.ShellViewModel
import me.onvo.composeApp.shell.startBackground
import me.onvo.core.text.AppLocale
import me.onvo.core.text.Strings
import me.onvo.data.games.PlayActivityHttp
import me.onvo.design.media.OnvoImages
import me.onvo.design.media.trimMemoryIos
import me.onvo.design.media.warmUpIos
import me.onvo.design.theme.preloadOnvoFontsIos
import me.onvo.domain.play.PlayActivityApi
import me.onvo.domain.session.SessionScopedCache
import me.onvo.navigation.PublicAddress
import me.onvo.platform.storage.IosKeychainWarmup
import me.onvo.platform.system.PlatformDeepLinkBus
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.context.startKoin
import org.koin.core.qualifier.named
import org.koin.dsl.bind
import org.koin.dsl.module
import platform.Foundation.NSBundle
import platform.Foundation.NSLocale
import platform.Foundation.NSLog
import platform.Foundation.NSNotificationCenter
import platform.Foundation.preferredLanguages
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import platform.UIKit.UIApplicationDidReceiveMemoryWarningNotification

/** Entry point consumed by iosApp/iOSApp.swift. */
fun MainViewController() = ComposeUIViewController(
    configure = {
        // Configurations like onFocusBehavior, opaque, etc., go here.
    },
) {
    WithAppOwners(preserveLifecycle = true) {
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
        if (Platform.isDebugBinary) {
            val trace = throwable.stackTraceToString()
            println("[ONVO] Unhandled Kotlin exception:\n$trace")
            NSLog("[ONVO] Unhandled Kotlin exception:\n%@", trace)
        }
        terminateWithUnhandledException(throwable)
    }
    val deviceLang =
        AppLocale.normalize(
            (NSLocale.preferredLanguages.firstOrNull() as? String)?.replace('_', '-'),
        )
    // Pre-warm hot Keychain entries, active locale strings, and Coil disk cache off the main thread
    // with bounded parallelism so startup never fans out excess Kotlin/Native worker pthreads.
    val warmupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(2))
    warmupScope.launch { IosKeychainWarmup.warmUp() }
    warmupScope.launch {
        Strings.preload(deviceLang)
        preloadOnvoFontsIos(deviceLang)
    }

    val koinApp =
        startKoin {
            modules(appModules())
            modules(
                module {
                    single(named("ios-image-session-cache")) {
                        object : SessionScopedCache {
                            override fun clearSession() {
                                OnvoImages.trimMemoryIos()
                            }
                        }
                    } bind SessionScopedCache::class
                },
            )
            if (NSBundle.mainBundle.objectForInfoDictionaryKey("ONVO_ANALYTICS_V2") == "1") {
                modules(module { single<PlayActivityApi> { PlayActivityHttp(get(), get(), get(), get(), platform = "ios") } })
            }
        }
    OnvoImages.install()
    warmupScope.launch { OnvoImages.warmUpIos() }
    installIosMemoryObservers()
    koinApp.koin.startBackground {
        AppLocale.normalize(
            (NSLocale.preferredLanguages.firstOrNull() as? String)?.replace('_', '-'),
        )
    }
}

private var memoryObserversInstalled = false

/** Mirrors native Swift `ImageCache.swift`: drop decoded bitmaps on memory warning or background. */
private fun installIosMemoryObservers() {
    if (memoryObserversInstalled) return
    memoryObserversInstalled = true
    val center = NSNotificationCenter.defaultCenter
    center.addObserverForName(
        name = UIApplicationDidReceiveMemoryWarningNotification,
        `object` = null,
        queue = null,
    ) { _ ->
        OnvoImages.trimMemoryIos()
    }
    center.addObserverForName(
        name = UIApplicationDidEnterBackgroundNotification,
        `object` = null,
        queue = null,
    ) { _ ->
        OnvoImages.trimMemoryIos()
    }
}

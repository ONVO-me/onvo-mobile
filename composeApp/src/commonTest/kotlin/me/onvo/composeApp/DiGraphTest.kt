package me.onvo.composeApp

import androidx.lifecycle.SavedStateHandle
import kotlin.test.Test
import me.onvo.composeApp.di.appModules
import me.onvo.domain.events.AppEvents
import me.onvo.domain.navigation.PendingDeepLinks
import me.onvo.domain.repository.StatusRepository
import me.onvo.domain.repository.SubscriptionsRepository
import me.onvo.platform.billing.BillingManager
import me.onvo.platform.media.AudioPlayer
import me.onvo.platform.media.ImageResizer
import me.onvo.platform.media.VideoPlayer
import me.onvo.platform.storage.LegacyIosSessionMigrator
import me.onvo.platform.system.ActivityProvider
import me.onvo.platform.system.BiometricAuth
import me.onvo.platform.system.Clipboard
import me.onvo.platform.system.DeepLinkHandler
import me.onvo.platform.system.GallerySaver
import me.onvo.platform.system.Haptics
import me.onvo.platform.system.ImagePicker
import me.onvo.platform.system.InAppBrowser
import me.onvo.platform.system.ShareSheet
import me.onvo.platform.system.TrackingPermission
import me.onvo.ui.navigation.VerifyEmailDismissStore
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.koin.test.check.checkModules

/**
 * Koin DI graph verification for both production and DemoMode module graphs.
 */
class DiGraphTest {
    @Test
    @Suppress("DEPRECATION")
    fun di_graph_resolves_all_bindings() {
        koinApplication {
            modules(appModules(demoMode = false) + module { single { SavedStateHandle() } })
            checkModules()
        }
    }

    @Test
    @Suppress("DEPRECATION")
    fun demo_mode_di_graph_resolves_all_bindings() {
        koinApplication {
            modules(appModules(demoMode = true) + module { single { SavedStateHandle() } })
            checkModules()
        }
    }

    @Test
    fun all_injected_platform_and_shell_services_resolve() {
        val app = koinApplication { modules(appModules(demoMode = false) + module { single { SavedStateHandle() } }) }
        val koin = app.koin
        koin.get<ImagePicker>()
        koin.get<ShareSheet>()
        koin.get<Clipboard>()
        koin.get<GallerySaver>()
        koin.get<Haptics>()
        koin.get<BiometricAuth>()
        koin.get<DeepLinkHandler>()
        koin.get<ActivityProvider>()
        koin.get<AudioPlayer>()
        koin.get<VideoPlayer>()
        koin.get<ImageResizer>()
        koin.get<BillingManager>()
        koin.get<InAppBrowser>()
        koin.get<TrackingPermission>()
        koin.get<LegacyIosSessionMigrator>()
        koin.get<StatusRepository>()
        koin.get<SubscriptionsRepository>()
        koin.get<PendingDeepLinks>()
        koin.get<AppEvents>()
        koin.get<VerifyEmailDismissStore>()
        app.close()
    }
}

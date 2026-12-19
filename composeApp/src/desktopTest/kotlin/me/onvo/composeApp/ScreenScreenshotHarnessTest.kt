package me.onvo.composeApp

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SAVED_STATE_REGISTRY_OWNER_KEY
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.VIEW_MODEL_STORE_OWNER_KEY
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.enableSavedStateHandles
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.compose.LocalSavedStateRegistryOwner
import java.io.File
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertTrue
import me.onvo.composeApp.di.appModules
import me.onvo.domain.settings.ThemePreference
import me.onvo.ui.common.AppLocale
import me.onvo.ui.common.OnvoLocaleProvider
import me.onvo.ui.feature.auth.AuthRoot
import me.onvo.ui.feature.auth.ForgotPasswordRoot
import me.onvo.ui.feature.dms.DirectMessagesRoot
import me.onvo.ui.feature.home.BookmarksRoot
import me.onvo.ui.feature.home.TimelineRoot
import me.onvo.ui.feature.messages.InboxRoot
import me.onvo.ui.feature.notifications.NotificationsRoot
import me.onvo.ui.feature.premium.PremiumRoot
import me.onvo.ui.feature.profile.ProfileRoot
import me.onvo.ui.feature.qr.OnvoLinkRoot
import me.onvo.ui.feature.search.DiscoverRoot
import me.onvo.ui.feature.settings.InboxRulesRoot
import me.onvo.ui.feature.settings.NotificationPrefsRoot
import me.onvo.ui.feature.settings.SafetyRoot
import me.onvo.ui.feature.settings.SettingsRoot
import me.onvo.ui.feature.settings.UsernameEditRoot
import me.onvo.ui.feature.settings.YourAccountRoot
import me.onvo.ui.navigation.LaunchView
import me.onvo.ui.theme.OnvoTheme
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.dsl.module

/**
 * Compose UI screenshot harness rendering the iOS-parity KMP screens on Desktop against the
 * offline DemoMode Koin graph.
 */
@OptIn(ExperimentalTestApi::class)
class ScreenScreenshotHarnessTest {
    @BeforeTest
    fun setUp() {
        if (initialized) return
        if (GlobalContext.getOrNull() == null) {
            startKoin { modules(appModules(demoMode = true) + module { single { SavedStateHandle() } }) }
        }
        initialized = true
    }

    @Test fun launch() = capture("00_launch") { LaunchView() }

    @Test fun auth() = capture("01_auth") { AuthRoot(onOpenUrl = {}) }

    @Test fun forgotPassword() = capture("02_forgot_password") { ForgotPasswordRoot(onDismiss = {}) }

    @Test fun timeline() = capture("10_timeline") {
        TimelineRoot(
            onOpenThread = { _, _ -> },
            onOpenProfile = {},
            onOpenBookmarks = {},
            onOpenAppearance = {},
        )
    }

    @Test fun discover() = capture("11_discover") {
        DiscoverRoot(onOpenCategory = {}, onOpenProfile = {})
    }

    @Test fun inbox() = capture("12_inbox") { InboxRoot() }

    @Test fun dms() = capture("13_dms") { DirectMessagesRoot(onBack = {}, onOpenThread = { _, _ -> }) }

    @Test fun notifications() = capture("14_notifications") { NotificationsRoot(onOpen = {}) }

    @Test fun profile() = capture("20_profile") { ProfileRoot(idOrUsername = "maya", isRoot = true) }

    @Test fun onvoLink() = capture("21_onvo_link") { OnvoLinkRoot(onBack = {}) }

    @Test fun bookmarks() = capture("22_bookmarks") {
        BookmarksRoot(onBack = {}, onOpenThread = { _, _ -> }, onOpenProfile = {})
    }

    @Test fun settings() = capture("40_settings") {
        SettingsRoot(
            onNavigateProfile = {},
            onNavigateAccount = {},
            onNavigateSafety = {},
            onNavigateInbox = {},
            onNavigateNotifications = {},
        )
    }

    @Test fun account() = capture("41_account") { YourAccountRoot(onBack = {}) }

    @Test fun usernameEdit() = capture("42_username_edit") { UsernameEditRoot(onBack = {}) }

    @Test fun safety() = capture("43_safety") { SafetyRoot(onBack = {}) }

    @Test fun inboxRules() = capture("44_inbox_rules") { InboxRulesRoot(onBack = {}) }

    @Test fun notificationPrefs() = capture("45_notification_prefs") { NotificationPrefsRoot(onBack = {}) }

    @Test fun premium() = capture("50_premium") { PremiumRoot(onBack = {}) }

    private fun capture(
        name: String,
        content: @Composable () -> Unit,
    ) = runDesktopComposeUiTest(width = 390, height = 844) {
        setContent { Harnessed(content) }
        waitForIdle()
        val image = onRoot().captureToImage()
        val png = Image.makeFromBitmap(image.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)?.bytes
        assertTrue(png != null && png.size > 1_000, "screenshot '$name' produced no/too-small PNG")
        val dir = File("build/reports/ui-harness").apply { mkdirs() }
        File(dir, "$name.png").writeBytes(png)
    }

    @Composable
    private fun Harnessed(content: @Composable () -> Unit) {
        val owners = remember { HarnessOwners().also { it.start() } }
        CompositionLocalProvider(
            LocalLifecycleOwner provides owners,
            LocalSavedStateRegistryOwner provides owners,
            LocalViewModelStoreOwner provides owners,
        ) {
            OnvoTheme(themePreference = ThemePreference.Dark) {
                OnvoLocaleProvider(locale = AppLocale.En) {
                    Box(Modifier.size(390.dp, 844.dp)) { content() }
                }
            }
        }
    }

    private class HarnessOwners :
        ViewModelStoreOwner,
        LifecycleOwner,
        SavedStateRegistryOwner,
        HasDefaultViewModelProviderFactory {
        private val lifecycleRegistry = LifecycleRegistry(this)
        private val savedStateController = SavedStateRegistryController.create(this)
        private val store = ViewModelStore()

        override val viewModelStore: ViewModelStore get() = store
        override val lifecycle: Lifecycle get() = lifecycleRegistry
        override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

        override val defaultViewModelCreationExtras: CreationExtras
            get() =
                MutableCreationExtras().apply {
                    set(SAVED_STATE_REGISTRY_OWNER_KEY, this@HarnessOwners)
                    set(VIEW_MODEL_STORE_OWNER_KEY, this@HarnessOwners)
                }

        override val defaultViewModelProviderFactory: ViewModelProvider.Factory
            get() = platformDefaultViewModelFactory()

        fun start() {
            savedStateController.performRestore(null)
            enableSavedStateHandles()
            lifecycleRegistry.currentState = Lifecycle.State.RESUMED
        }
    }

    private companion object {
        @Volatile
        private var initialized = false
    }
}

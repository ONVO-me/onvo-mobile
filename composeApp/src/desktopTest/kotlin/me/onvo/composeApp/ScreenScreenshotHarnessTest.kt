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
import kotlinx.coroutines.runBlocking
import me.onvo.composeApp.di.appModules
import me.onvo.core.result.AppResult
import me.onvo.domain.feature.auth.AuthStrategy
import me.onvo.domain.repository.AuthRepository
import me.onvo.domain.repository.UserRepository
import me.onvo.domain.settings.ThemePreference
import me.onvo.ui.feature.auth.LoginRoot
import me.onvo.ui.feature.auth.ResetPasswordRoot
import me.onvo.ui.feature.auth.SignupRoot
import me.onvo.ui.feature.generic.DiscoveryRoot
import me.onvo.ui.feature.generic.MessagesRoot
import me.onvo.ui.feature.generic.PremiumRoot
import me.onvo.ui.feature.home.HomeRoot
import me.onvo.ui.feature.misc.SendBoxRoot
import me.onvo.ui.feature.notifications.NotificationsRoot
import me.onvo.ui.feature.profile.ProfileRoot
import me.onvo.ui.feature.qr.QrCardRoot
import me.onvo.ui.feature.search.SearchRoot
import me.onvo.ui.feature.settings.InboxRulesRoot
import me.onvo.ui.feature.settings.NotificationPrefsRoot
import me.onvo.ui.feature.settings.SafetyRoot
import me.onvo.ui.feature.settings.SettingsRoot
import me.onvo.ui.feature.settings.UsernameEditRoot
import me.onvo.ui.feature.settings.YourAccountRoot
import me.onvo.ui.feature.stories.AddStoryRoot
import me.onvo.ui.theme.OnvoTheme
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.dsl.module

/**
 * Compose UI **screenshot harness** — the screen-verification vehicle for this work. Renders real
 * screen composables on Desktop via [runDesktopComposeUiTest], driving them through the production
 * Koin graph + the same owner wiring the app uses ([HarnessOwners] mirrors `App.kt`'s `AppOwners`).
 * A live `kmpuser` session is seeded once so user-dependent chrome populates (e.g. the QR card
 * renders the real scannable code). Each screen is captured to `build/reports/ui-harness/<name>.png`.
 *
 * What this proves (automated): every covered screen **composes through DI and produces pixels**
 * without crashing — across the auth flow, all five bottom tabs (home/discovery/messages/
 * notifications/search), profile, settings + sub-screens, premium, QR hub, add-story, sendbox.
 * List-backed screens may capture their loading/empty state (the goal lists these as states to
 * verify) because the app's data loads run on real dispatchers outside the test clock.
 *
 * What remains human: **visual sign-off vs the RN app**, host-constrained here (RN can't run on
 * this Windows box for a live side-by-side — see PARITY_LOG "Desktop verification"). Parity was
 * built against the RN source + the reference docs.
 *
 * Note: the Skia render/encode works here because `runDesktopComposeUiTest` initializes the Skia
 * native runtime (a bare unit-test JVM does not — see QrSaveDesktopTest).
 */
@OptIn(ExperimentalTestApi::class)
class ScreenScreenshotHarnessTest {
    @BeforeTest
    fun setUp() {
        if (initialized) return
        if (GlobalContext.getOrNull() == null) {
            startKoin { modules(appModules() + module { single { SavedStateHandle() } }) }
        }
        // Best-effort: seed a logged-in session so user-dependent screens render populated chrome.
        // If onvo-api is unreachable the harness still runs (screens capture their empty state).
        runCatching {
            runBlocking {
                val koin = GlobalContext.get()
                val auth = koin.get<AuthRepository>()
                val users = koin.get<UserRepository>()
                val candidate = auth.lookupIdentifier("kmpuser")
                if (candidate is AppResult.Success) {
                    auth.login(AuthStrategy.EmailPassword(candidate.value.id, "test123"))
                    users.fetchCurrentUser()
                }
            }
        }
        initialized = true
    }

    // ─── Auth flow ───────────────────────────────────────────────────────────
    @Test fun login() = capture("01_login") {
        LoginRoot(onNavigateHome = {}, onNavigateSignup = {}, onNavigateForgotPassword = {}, onNavigateToPassword = {})
    }

    @Test fun signup() = capture("02_signup") { SignupRoot(onNavigateHome = {}, onNavigateLogin = {}) }

    @Test fun resetPassword() = capture("03_reset_password") { ResetPasswordRoot(onNavigateLogin = {}) }

    // ─── Bottom tabs ───────────────────────────────────────────────────────────
    @Test fun home() = capture("10_home") {
        HomeRoot(
            onPostClicked = {},
            onAuthorClicked = {},
            onComposeClicked = {},
            onAddStoryClicked = {},
            onStoryClicked = {},
            onOpenDrawer = {},
            onOpenPremium = {},
            avatarUrl = null,
        )
    }

    @Test fun discovery() = capture("11_discovery") { DiscoveryRoot(onPostClicked = {}) }

    @Test fun messages() = capture("12_messages") { MessagesRoot(onConversationClicked = {}) }

    @Test fun notifications() = capture("13_notifications") {
        NotificationsRoot(onOpen = {})
    }

    @Test fun search() = capture("14_search") { SearchRoot(onProfileClicked = {}) }

    // ─── Profile / identity ──────────────────────────────────────────────────
    @Test fun profile() = capture("20_profile") {
        ProfileRoot(userId = "210", username = "kmpuser", onMessageClicked = {})
    }

    @Test fun qrCard() = capture("22_qr_card") { QrCardRoot(onClose = {}) }

    // ─── Compose / create ──────────────────────────────────────────────────────
    @Test fun sendBox() = capture("30_sendbox") {
        SendBoxRoot(toUserId = null, replyToPostId = null, onClose = {})
    }

    @Test fun addStory() = capture("31_add_story") { AddStoryRoot(onClose = {}) }

    // ─── Settings + sub-screens ────────────────────────────────────────────────
    @Test fun settings() = capture("40_settings") {
        SettingsRoot(
            onNavigateProfile = {},
            onNavigateAccount = {},
            onNavigateSafety = {},
            onNavigateInbox = {},
            onNavigateNotifications = {},
        )
    }

    @Test fun yourAccount() = capture("41_your_account") { YourAccountRoot(onBack = {}) }

    @Test fun usernameEdit() = capture("42_username_edit") { UsernameEditRoot(onBack = {}) }

    @Test fun safety() = capture("43_safety") { SafetyRoot(onBack = {}) }

    @Test fun inboxRules() = capture("44_inbox_rules") { InboxRulesRoot(onBack = {}) }

    @Test fun notificationPrefs() = capture("45_notification_prefs") { NotificationPrefsRoot(onBack = {}) }

    // ─── Premium ───────────────────────────────────────────────────────────────
    @Test fun premium() = capture("50_premium") { PremiumRoot(onClose = {}) }

    /**
     * Renders [content] in the app's owner/theme environment, waits for idle, asserts it produced
     * a non-trivial image, and writes the PNG to `build/reports/ui-harness/<name>.png`.
     */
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
                Box(Modifier.size(390.dp, 844.dp)) { content() }
            }
        }
    }

    /** Test mirror of `App.kt`'s private `AppOwners` (the three owners every Compose VM needs). */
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

        override val defaultViewModelCreationExtras: CreationExtras get() =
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

package me.onvo.composeApp

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SAVED_STATE_REGISTRY_OWNER_KEY
import androidx.lifecycle.VIEW_MODEL_STORE_OWNER_KEY
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.enableSavedStateHandles
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.compose.LocalSavedStateRegistryOwner
import kotlinx.coroutines.launch
import me.onvo.core.result.AppResult
import me.onvo.data.cache.ThreadCache
import me.onvo.data.push.PushRegistrationCoordinator
import me.onvo.domain.events.AppEvent
import me.onvo.domain.events.AppEvents
import me.onvo.domain.feature.auth.AuthState
import me.onvo.domain.navigation.PendingDeepLinks
import me.onvo.domain.repository.AuthRepository
import me.onvo.domain.repository.LanguageRepository
import me.onvo.domain.repository.SubscriptionsRepository
import me.onvo.domain.repository.ThemeRepository
import me.onvo.domain.settings.LanguagePreference
import me.onvo.domain.settings.ThemePreference
import me.onvo.platform.billing.BillingManager
import me.onvo.platform.push.PushHandler
import me.onvo.platform.storage.LegacyIosSessionMigrator
import me.onvo.ui.common.OnvoLocaleProvider
import me.onvo.ui.common.OnvoToastHost
import me.onvo.ui.common.toAppLocale
import me.onvo.ui.image.ConfigureOnvoImageLoader
import me.onvo.ui.navigation.OnvoNavHost
import me.onvo.ui.theme.LocalArabicFontFamily
import me.onvo.ui.theme.OnvoTheme
import me.onvo.ui.theme.rememberOnvoArabicFontFamily
import org.koin.compose.koinInject

/**
 * Root composable for Android, iOS, and Desktop.
 *
 * - Runs one-time [LegacyIosSessionMigrator] before session bootstrap so live iOS users stay signed
 *   in and keep their theme + language preferences.
 * - Wraps the entire navigation tree ONCE in [OnvoTheme] and [OnvoLocaleProvider] so theme and
 *   EN/AR locale switches apply instantaneously via recomposition without resetting navigation.
 * - Wires StoreKit 2 JWS verification + launch/foreground entitlement reconciliation when signed in.
 * - Hosts [OnvoToastHost] once at the composition root.
 */
@Composable
fun App(demoMode: Boolean = false) {
    val bootError = remember { mutableStateOf<String?>(null) }
    InstallUncaughtSink(bootError)

    ConfigureOnvoImageLoader()

    bootError.value?.let {
        StartupErrorScreen(it)
        return
    }

    val authRepository = koinInject<AuthRepository>()
    val themeRepository = koinInject<ThemeRepository>()
    val languageRepository = koinInject<LanguageRepository>()
    val legacyMigrator = koinInject<LegacyIosSessionMigrator>()
    val billingManager = koinInject<BillingManager>()
    val subscriptionsRepository = koinInject<SubscriptionsRepository>()
    val appEvents = koinInject<AppEvents>()
    val threadCache = koinInject<ThreadCache>()
    val pushHandler = koinInject<PushHandler>()
    val pendingDeepLinks = koinInject<PendingDeepLinks>()
    val pushRegistration = koinInject<PushRegistrationCoordinator>()

    // Migrate legacy iOS Keychain + UserDefaults (onvo_theme / onvo_lang) once before restore.
    LaunchedEffect(demoMode) {
        if (!demoMode) {
            val migration = legacyMigrator.migrateIfNeeded()
            migration.migratedTheme?.let { raw ->
                val pref =
                    when (raw.lowercase()) {
                        "light" -> ThemePreference.Light
                        "dark" -> ThemePreference.Dark
                        else -> ThemePreference.System
                    }
                themeRepository.set(pref)
            }
            migration.migratedLanguage?.let { raw ->
                val pref =
                    when (raw.lowercase()) {
                        "ar" -> LanguagePreference.Arabic
                        else -> LanguagePreference.English
                    }
                languageRepository.set(pref)
            }
        }
        authRepository.restoreSession()
    }

    // Wire JWS verifier so StoreKit 2 finishes transactions ONLY after POST subscriptions/apple succeeds.
    LaunchedEffect(billingManager, subscriptionsRepository, appEvents) {
        billingManager.setJwsVerifier { jws ->
            val ok = subscriptionsRepository.linkAppleTransaction(jws) is AppResult.Success
            if (ok) appEvents.emit(AppEvent.PlusStatusChanged)
            ok
        }
    }

    val authState by authRepository.authState.collectAsStateWithLifecycle()
    val signedInUserId = (authState as? AuthState.Authenticated)?.userId
    val owners = rememberAppOwners(signedInUserId)

    // Register FCM token with POST /v3/devices outside demo mode.
    LaunchedEffect(pushRegistration, demoMode) {
        if (!demoMode) pushRegistration.start()
    }

    // Reconcile pending Apple Plus entitlements on launch and every foreground resume when signed in.
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(signedInUserId, demoMode) {
        if (signedInUserId != null && !demoMode) {
            billingManager.reconcilePendingEntitlements()
        }
    }
    DisposableEffect(lifecycleOwner, signedInUserId, demoMode) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME && signedInUserId != null && !demoMode) {
                    scope.launch { billingManager.reconcilePendingEntitlements() }
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Propagate cross-feature lifecycle events (relationship cache clear, logout push cleanup).
    LaunchedEffect(appEvents) {
        appEvents.events.collect { event ->
            when (event) {
                AppEvent.RelationshipChanged -> threadCache.onRelationshipChanged()
                AppEvent.SignedOut -> {
                    pushHandler.clearDeliveredNotifications()
                    pendingDeepLinks.consume()
                }
                else -> Unit
            }
        }
    }

    CompositionLocalProvider(
        LocalLifecycleOwner provides owners,
        LocalSavedStateRegistryOwner provides owners,
        LocalViewModelStoreOwner provides owners,
    ) {
        ThemedRoot(
            demoMode = demoMode,
            themeRepository = themeRepository,
            languageRepository = languageRepository,
        )
    }
}

@Composable
private fun ThemedRoot(
    demoMode: Boolean,
    themeRepository: ThemeRepository,
    languageRepository: LanguageRepository,
) {
    val themePref by themeRepository.current.collectAsStateWithLifecycle(initialValue = ThemePreference.System)
    val language by languageRepository.current.collectAsStateWithLifecycle(initialValue = LanguagePreference.English)
    val effectiveTheme = if (demoMode) ThemePreference.Dark else themePref
    val arabicFont = rememberOnvoArabicFontFamily()

    OnvoTheme(themePreference = effectiveTheme) {
        CompositionLocalProvider(LocalArabicFontFamily provides arabicFont) {
            OnvoLocaleProvider(locale = language.toAppLocale()) {
                Box(modifier = Modifier.fillMaxSize()) {
                    OnvoNavHost(demoMode = demoMode)
                    OnvoToastHost()
                }
            }
        }
    }
}

/**
 * Start the saved-state registry before any child ViewModel is requested. A
 * session transition disposes the old owner, never the newly composed screen's.
 */
@Composable
internal fun rememberAppOwners(sessionUserId: String?): AppOwners {
    val owners = remember(sessionUserId) { AppOwners().also { it.start() } }
    DisposableEffect(owners) { onDispose { owners.dispose() } }
    return owners
}

/** Owner shared by app-root ViewModels for one signed-in identity or signed-out flow. */
internal class AppOwners :
    ViewModelStoreOwner,
    LifecycleOwner,
    SavedStateRegistryOwner,
    HasDefaultViewModelProviderFactory {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    private val viewModelStoreField = ViewModelStore()

    override val viewModelStore: ViewModelStore get() = viewModelStoreField
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    override val defaultViewModelCreationExtras: CreationExtras
        get() =
            MutableCreationExtras().apply {
                set(SAVED_STATE_REGISTRY_OWNER_KEY, this@AppOwners)
                set(VIEW_MODEL_STORE_OWNER_KEY, this@AppOwners)
            }

    override val defaultViewModelProviderFactory: ViewModelProvider.Factory
        get() = platformDefaultViewModelFactory()

    fun start() {
        savedStateController.performRestore(null)
        enableSavedStateHandles()
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
    }

    fun dispose() {
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        viewModelStoreField.clear()
    }
}

@Composable
private fun InstallUncaughtSink(bootError: androidx.compose.runtime.MutableState<String?>) {
    DisposableEffect(Unit) {
        val dispose =
            installPlatformUncaughtHandler { message ->
                if (bootError.value == null) bootError.value = message
            }
        onDispose { dispose() }
    }
}

@Composable
private fun StartupErrorScreen(message: String) {
    MaterialTheme {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(Color(0xFF1A0606))
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "ONVO failed to start",
                color = Color(0xFFFF6B6B),
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                "An exception was thrown during initial composition. Verbatim stack trace below — paste it for diagnosis.",
                color = Color(0xFFEEEEEE),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                message,
                color = Color(0xFFFFE0E0),
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            )
        }
    }
}

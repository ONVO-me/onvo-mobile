package me.onvo.composeApp.di

import io.ktor.client.engine.HttpClientEngineFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import me.onvo.composeApp.createDeviceFingerprintProvider
import me.onvo.core.crash.CrashReporter
import me.onvo.core.crash.CrashReporting
import me.onvo.core.crash.NoOpCrashReporter
import me.onvo.core.dispatcher.AppCoroutineScope
import me.onvo.core.dispatcher.DefaultDispatcherProvider
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.flag.FeatureFlagProvider
import me.onvo.core.flag.StaticFeatureFlagProvider
import me.onvo.core.log.AppLogger
import me.onvo.core.log.KermitAppLogger
import me.onvo.data.auth.AuthRepositoryImpl
import me.onvo.data.auth.NoOpPasswordHasher
import me.onvo.data.cache.ResponseCache
import me.onvo.data.cache.ThreadCache
import me.onvo.data.config.BaseUrlProvider
import me.onvo.data.config.platformBaseUrlProvider
import me.onvo.data.demo.DemoModeEngine
import me.onvo.data.fingerprint.DeviceFingerprintGeneratorImpl
import me.onvo.data.http.ApiClientFactory
import me.onvo.data.preferences.LanguageRepositoryImpl
import me.onvo.data.preferences.ThemeRepositoryImpl
import me.onvo.data.push.PushRegistrationCoordinator
import me.onvo.data.repository.AccountControlsImpl
import me.onvo.data.repository.BlockingRepositoryImpl
import me.onvo.data.repository.DeviceTokenRepositoryImpl
import me.onvo.data.repository.FeedRepositoryImpl
import me.onvo.data.repository.MediaCatalogImpl
import me.onvo.data.repository.MediaRepositoryImpl
import me.onvo.data.repository.MessagingRepositoryImpl
import me.onvo.data.repository.NotificationsRepositoryImpl
import me.onvo.data.repository.QuestionActionsImpl
import me.onvo.data.repository.ReportingRepositoryImpl
import me.onvo.data.repository.SearchRepositoryImpl
import me.onvo.data.repository.SettingsRepositoryImpl
import me.onvo.data.repository.StatusRepositoryImpl
import me.onvo.data.repository.StoriesRepositoryImpl
import me.onvo.data.repository.StoryDiscussionImpl
import me.onvo.data.repository.StubAdsRepository
import me.onvo.data.repository.SubscriptionsRepositoryImpl
import me.onvo.data.repository.UserRepositoryImpl
import me.onvo.data.settings.KvStore
import me.onvo.domain.auth.PasswordHasher
import me.onvo.domain.events.AppEvents
import me.onvo.domain.events.DefaultAppEvents
import me.onvo.domain.feature.feed.PostInteractionStore
import me.onvo.domain.feature.media.ImageDownscaler
import me.onvo.domain.navigation.PendingDeepLinks
import me.onvo.domain.repository.AccountControls
import me.onvo.domain.repository.AdsRepository
import me.onvo.domain.repository.AuthRepository
import me.onvo.domain.repository.BlockingRepository
import me.onvo.domain.repository.DeviceTokenRepository
import me.onvo.domain.repository.DirectMessagesRepository
import me.onvo.domain.repository.FeedRepository
import me.onvo.domain.repository.LanguageRepository
import me.onvo.domain.repository.MediaCatalog
import me.onvo.domain.repository.MediaRepository
import me.onvo.domain.repository.MessagingRepository
import me.onvo.domain.repository.NotificationsRepository
import me.onvo.domain.repository.QuestionActions
import me.onvo.domain.repository.ReportingRepository
import me.onvo.domain.repository.SearchRepository
import me.onvo.domain.repository.SettingsRepository
import me.onvo.domain.repository.StatusRepository
import me.onvo.domain.repository.StoriesRepository
import me.onvo.domain.repository.StoryDiscussion
import me.onvo.domain.repository.SubscriptionsRepository
import me.onvo.domain.repository.ThemeRepository
import me.onvo.domain.repository.UserRepository
import me.onvo.domain.session.SessionScopedCache
import me.onvo.domain.usecase.auth.ChangePasswordUseCase
import me.onvo.domain.usecase.auth.IsUserRegisteredUseCase
import me.onvo.domain.usecase.auth.LoginUseCase
import me.onvo.domain.usecase.auth.LogoutUseCase
import me.onvo.domain.usecase.auth.RequestPasswordResetUseCase
import me.onvo.domain.usecase.auth.SignupUseCase
import me.onvo.domain.usecase.auth.SubmitResetCodeUseCase
import me.onvo.platform.ads.AdProvider
import me.onvo.platform.ads.AdProviderFactory
import me.onvo.platform.auth.AppleSignInLauncher
import me.onvo.platform.auth.AppleSignInLauncherFactory
import me.onvo.platform.auth.WebOAuthLauncher
import me.onvo.platform.auth.WebOAuthLauncherFactory
import me.onvo.platform.billing.BillingManager
import me.onvo.platform.billing.BillingManagerFactory
import me.onvo.platform.db.DatabaseFilePathProvider
import me.onvo.platform.fingerprint.DeviceFingerprintGenerator
import me.onvo.platform.fingerprint.DeviceFingerprintProvider
import me.onvo.platform.http.providePlatformHttpEngineFactory
import me.onvo.platform.media.AudioPlayer
import me.onvo.platform.media.AudioPlayerFactory
import me.onvo.platform.media.ImageResizer
import me.onvo.platform.media.ImageResizerFactory
import me.onvo.platform.media.VideoPlayer
import me.onvo.platform.media.VideoPlayerFactory
import me.onvo.platform.providePlatformInfo
import me.onvo.platform.push.PushHandler
import me.onvo.platform.push.PushHandlerFactory
import me.onvo.platform.push.PushTokenProvider
import me.onvo.platform.push.PushTokenProviderFactory
import me.onvo.platform.storage.LegacyIosSessionMigrator
import me.onvo.platform.storage.LocalFileReader
import me.onvo.platform.storage.SecureStorage
import me.onvo.platform.storage.SecureStorageFactory
import me.onvo.platform.system.ActivityProvider
import me.onvo.platform.system.BiometricAuthFactory
import me.onvo.platform.system.ClipboardFactory
import me.onvo.platform.system.DeepLinkHandlerFactory
import me.onvo.platform.system.GallerySaverFactory
import me.onvo.platform.system.HapticsFactory
import me.onvo.platform.system.ImagePickerFactory
import me.onvo.platform.system.InAppBrowser
import me.onvo.platform.system.InAppBrowserFactory
import me.onvo.platform.system.ShareSheetFactory
import me.onvo.platform.system.TrackingPermission
import me.onvo.platform.system.TrackingPermissionFactory
import me.onvo.presentation.feature.search.SearchViewModel
import me.onvo.presentation.feature.settings.SettingsViewModel
import me.onvo.ui.feature.auth.authFeatureModule
import me.onvo.ui.feature.compose.composeFeatureModule
import me.onvo.ui.feature.home.detail.threadDetailFeatureModule
import me.onvo.ui.feature.home.feedFeatureModule
import me.onvo.ui.feature.messages.messagingFeatureModule
import me.onvo.ui.feature.premium.premiumFeatureModule
import me.onvo.ui.feature.profile.profileFeatureModule
import me.onvo.ui.feature.settings.settingsFeatureModule
import me.onvo.ui.feature.social.socialFeatureModule
import me.onvo.ui.feature.stories.storiesFeatureModule
import me.onvo.ui.navigation.KeyedVerifyEmailDismissStore
import me.onvo.ui.navigation.VerifyEmailDismissStore
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import org.koin.dsl.onClose

val coreModule: Module =
    module {
        single<AppLogger> { KermitAppLogger() }
        single<DispatcherProvider> { DefaultDispatcherProvider() }
        single {
            AppCoroutineScope(
                CoroutineScope(
                    SupervisorJob() + get<DispatcherProvider>().default,
                ),
            )
        }
        single<CrashReporter>(createdAtStart = true) {
            NoOpCrashReporter().also { CrashReporting.install(it) }
        }
        single<FeatureFlagProvider> { StaticFeatureFlagProvider() }
    }

fun platformModule(demoMode: Boolean = false): Module =
    module {
        single<SecureStorage> {
            if (demoMode) DemoModeEngine.createDemoSecureStorage() else SecureStorageFactory().create()
        }
        single { LocalFileReader() }
        single { LegacyIosSessionMigrator() }
        single<DeviceFingerprintProvider> { createDeviceFingerprintProvider() }
        single<DatabaseFilePathProvider> { DatabaseFilePathProvider() }
        single<WebOAuthLauncher> { WebOAuthLauncherFactory().create() }
        single<AppleSignInLauncher> { AppleSignInLauncherFactory().create() }
        single<AdProvider> { AdProviderFactory().create() }
        single<PushTokenProvider> { PushTokenProviderFactory().create() }
        single<PushHandler> { PushHandlerFactory().create() }
        single<AudioPlayer> { AudioPlayerFactory().create() }
        single<VideoPlayer> { VideoPlayerFactory().create() }
        single<ImageResizer> { ImageResizerFactory().create() }
        single<BillingManager> { BillingManagerFactory().create() }
        single<InAppBrowser> { InAppBrowserFactory().create() }
        single<TrackingPermission> { TrackingPermissionFactory().create() }
        single { ActivityProvider() }
        single { HapticsFactory().create() }
        single { ClipboardFactory().create() }
        single { ShareSheetFactory().create() }
        single { ImagePickerFactory().create() }
        single { BiometricAuthFactory().create() }
        single { DeepLinkHandlerFactory().create() }
        single { GallerySaverFactory().create() }
    }

fun dataModule(demoMode: Boolean = false): Module =
    module {
        single<BaseUrlProvider> { platformBaseUrlProvider() }
        single { KvStore(com.russhwolf.settings.Settings()) }
        single<VerifyEmailDismissStore> {
            val kv = get<KvStore>()
            KeyedVerifyEmailDismissStore(
                readBool = { key -> kv.getBoolean(key, false) },
                writeBool = { key, value -> kv.putBoolean(key, value) },
            )
        }

        single<DeviceFingerprintGenerator> {
            DeviceFingerprintGeneratorImpl(
                provider = get(),
                secureStorage = get(),
                hash = { input -> fnv1aHex(input) },
            )
        }

        single<HttpClientEngineFactory<*>> {
            if (demoMode) DemoModeEngine.create() else providePlatformHttpEngineFactory()
        }
        single {
            ApiClientFactory(
                engineFactory = get(),
                baseUrlProvider = get(),
                secureStorage = get(),
                fingerprintGenerator = get(),
                logger = get(),
                isDebug = providePlatformInfo().isDebug,
            )
        }
        single { get<ApiClientFactory>().create() }

        single<PasswordHasher> { NoOpPasswordHasher() }
        single { ResponseCache(secureStorage = get()) }
        single { ThreadCache() }

        single<ImageDownscaler> {
            val resizer = get<ImageResizer>()
            ImageDownscaler { bytes, maxPixels, quality ->
                resizer.resizeToJpeg(bytes, maxPixels, quality) ?: bytes
            }
        }

        single<StatusRepository> { StatusRepositoryImpl(http = get()) }
        single<SubscriptionsRepository> { SubscriptionsRepositoryImpl(http = get()) }

        single<AuthRepository> {
            AuthRepositoryImpl(
                http = get(),
                secureStorage = get(),
                passwordHasher = get(),
                webOAuth = get(),
                appleSignIn = get(),
                dispatchers = get(),
                sessionCaches =
                    listOf(
                        get<PostInteractionStore>(),
                        get<UserRepository>() as SessionScopedCache,
                        get<StatusRepository>() as SessionScopedCache,
                        get<ResponseCache>(),
                        get<ThreadCache>(),
                    ),
                responseCache = get(),
            )
        } onClose { (it as? AuthRepositoryImpl)?.shutdown() }

        single<UserRepository> {
            UserRepositoryImpl(
                http = get(),
                baseUrlProvider = get(),
                fileReader = get(),
            )
        }
        single<MediaCatalog> { MediaCatalogImpl(get()) }
        single<StoryDiscussion> { StoryDiscussionImpl(get()) }
        single<AccountControls> { AccountControlsImpl(get()) }
        single<QuestionActions> { QuestionActionsImpl(get()) }
        single<FeedRepository> { FeedRepositoryImpl(http = get()) }
        single { PostInteractionStore(feedRepository = get(), dispatchers = get()) }
        single<StoriesRepository> {
            StoriesRepositoryImpl(
                http = get(),
                baseUrlProvider = get(),
                fileReader = get(),
            )
        }
        single { MessagingRepositoryImpl(http = get(), responseCache = get()) }
        single<MessagingRepository> { get<MessagingRepositoryImpl>() }
        single<DirectMessagesRepository> { get<MessagingRepositoryImpl>() }
        single<MediaRepository> {
            MediaRepositoryImpl(
                http = get(),
                baseUrlProvider = get(),
                fileReader = get(),
                dispatchers = get(),
                downscaler = get(),
            )
        }
        single<NotificationsRepository> { NotificationsRepositoryImpl(http = get()) }
        single<DeviceTokenRepository> { DeviceTokenRepositoryImpl(http = get()) }
        single {
            PushRegistrationCoordinator(
                authRepository = get(),
                pushTokenProvider = get(),
                deviceTokens = get(),
                platform = providePlatformInfo().name,
                dispatchers = get(),
            )
        } onClose { it?.shutdown() }
        single<SearchRepository> { SearchRepositoryImpl(http = get()) }
        single<SettingsRepository> { SettingsRepositoryImpl(http = get(), passwordHasher = get()) }
        single<BlockingRepository> { BlockingRepositoryImpl(http = get()) }
        single<ReportingRepository> { ReportingRepositoryImpl(http = get()) }
        single<AdsRepository> { StubAdsRepository() }
        single<LanguageRepository> { LanguageRepositoryImpl(get()) }
        single<ThemeRepository> { ThemeRepositoryImpl(get()) }
    }

val domainModule: Module =
    module {
        single { PendingDeepLinks() }
        single<AppEvents> { DefaultAppEvents() }
        factory { LoginUseCase(get()) }
        factory { SignupUseCase(get()) }
        factory { LogoutUseCase(get()) }
        factory { IsUserRegisteredUseCase(get()) }
        factory { RequestPasswordResetUseCase(get()) }
        factory { SubmitResetCodeUseCase(get()) }
        factory { ChangePasswordUseCase(get()) }
    }

val presentationModule: Module =
    module {
        viewModel {
            SearchViewModel(
                savedStateHandle = get(),
                repository = get(),
                userRepository = get(),
                dispatchers = get(),
            )
        }
        viewModel { SettingsViewModel(dispatchers = get()) }
    }

fun appModules(demoMode: Boolean = false): List<Module> =
    listOf(
        coreModule,
        platformModule(demoMode = demoMode),
        dataModule(demoMode = demoMode),
        domainModule,
        presentationModule,
        authFeatureModule,
        feedFeatureModule,
        threadDetailFeatureModule,
        composeFeatureModule,
        socialFeatureModule,
        storiesFeatureModule,
        profileFeatureModule,
        messagingFeatureModule,
        settingsFeatureModule,
        premiumFeatureModule,
    )

private fun fnv1aHex(input: String): String {
    var hash = 0xcbf29ce484222325uL
    for (byte in input.encodeToByteArray()) {
        hash = hash xor byte.toUByte().toULong()
        hash *= 0x100000001b3uL
    }
    return hash.toString(16).padStart(16, '0')
}

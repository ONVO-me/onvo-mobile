package me.onvo.composeApp.di

import me.onvo.core.crash.CrashReporter
import me.onvo.core.crash.CrashReporting
import me.onvo.core.crash.NoOpCrashReporter
import me.onvo.core.dispatcher.DefaultDispatcherProvider
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.flag.FeatureFlagProvider
import me.onvo.core.flag.StaticFeatureFlagProvider
import me.onvo.core.log.AppLogger
import me.onvo.core.log.KermitAppLogger
import me.onvo.data.auth.AuthRepositoryImpl
import me.onvo.data.auth.NoOpPasswordHasher
import me.onvo.data.config.BaseUrlProvider
import me.onvo.data.config.platformBaseUrlProvider
import me.onvo.data.fingerprint.DeviceFingerprintGeneratorImpl
import me.onvo.data.http.ApiClientFactory
import me.onvo.data.preferences.LanguageRepositoryImpl
import me.onvo.data.preferences.ThemeRepositoryImpl
import me.onvo.data.push.PushRegistrationCoordinator
import me.onvo.data.repository.BlockingRepositoryImpl
import me.onvo.data.repository.DeviceTokenRepositoryImpl
import me.onvo.data.repository.FeedRepositoryImpl
import me.onvo.data.repository.MediaRepositoryImpl
import me.onvo.data.repository.MessagingRepositoryImpl
import me.onvo.data.repository.NotificationsRepositoryImpl
import me.onvo.data.repository.ReportingRepositoryImpl
import me.onvo.data.repository.SearchRepositoryImpl
import me.onvo.data.repository.SettingsRepositoryImpl
import me.onvo.data.repository.StoriesRepositoryImpl
import me.onvo.data.repository.StubAdsRepository
import me.onvo.data.repository.UserRepositoryImpl
import me.onvo.data.settings.KvStore
import me.onvo.domain.auth.PasswordHasher
import me.onvo.domain.feature.feed.PostInteractionStore
import me.onvo.domain.repository.AdsRepository
import me.onvo.domain.repository.AuthRepository
import me.onvo.domain.repository.BlockingRepository
import me.onvo.domain.repository.DeviceTokenRepository
import me.onvo.domain.repository.FeedRepository
import me.onvo.domain.repository.LanguageRepository
import me.onvo.domain.repository.MediaRepository
import me.onvo.domain.repository.MessagingRepository
import me.onvo.domain.repository.NotificationsRepository
import me.onvo.domain.repository.ReportingRepository
import me.onvo.domain.repository.SearchRepository
import me.onvo.domain.repository.SettingsRepository
import me.onvo.domain.repository.StoriesRepository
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
import me.onvo.platform.db.DatabaseFilePathProvider
import me.onvo.platform.fingerprint.DeviceFingerprintGenerator
import me.onvo.platform.fingerprint.DeviceFingerprintProvider
import me.onvo.platform.http.providePlatformHttpEngineFactory
import me.onvo.platform.media.AudioPlayer
import me.onvo.platform.media.AudioPlayerFactory
import me.onvo.platform.media.VideoPlayer
import me.onvo.platform.media.VideoPlayerFactory
import me.onvo.platform.push.PushHandler
import me.onvo.platform.push.PushHandlerFactory
import me.onvo.platform.push.PushTokenProvider
import me.onvo.platform.push.PushTokenProviderFactory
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
import me.onvo.platform.system.ShareSheetFactory
import me.onvo.presentation.feature.auth.login.LoginViewModel
import me.onvo.presentation.feature.auth.reset.ResetPasswordViewModel
import me.onvo.presentation.feature.auth.signup.SignupViewModel
import me.onvo.presentation.feature.generic.DiscoveryViewModel
import me.onvo.presentation.feature.generic.MessagesViewModel
import me.onvo.presentation.feature.generic.PremiumViewModel
import me.onvo.presentation.feature.generic.ReportViewModel
import me.onvo.presentation.feature.generic.StoriesViewModel
import me.onvo.presentation.feature.home.HomeViewModel
import me.onvo.presentation.feature.misc.BookmarksViewModel
import me.onvo.presentation.feature.misc.FollowersViewModel
import me.onvo.presentation.feature.misc.PostDetailsViewModel
import me.onvo.presentation.feature.misc.SendBoxViewModel
import me.onvo.presentation.feature.notifications.NotificationsViewModel
import me.onvo.presentation.feature.profile.ProfileViewModel
import me.onvo.presentation.feature.search.SearchViewModel
import me.onvo.presentation.feature.settings.SettingsViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import org.koin.dsl.onClose

val coreModule =
    module {
        single<AppLogger> { KermitAppLogger() }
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

val platformModule =
    module {
        single<SecureStorage> { SecureStorageFactory().create() }
        single { LocalFileReader() }
        single<DeviceFingerprintProvider> { DeviceFingerprintProvider() }
        single<DatabaseFilePathProvider> { DatabaseFilePathProvider() }
        single<WebOAuthLauncher> { WebOAuthLauncherFactory().create() }
        single<AppleSignInLauncher> { AppleSignInLauncherFactory().create() }
        single<AdProvider> { AdProviderFactory().create() }
        single<PushTokenProvider> { PushTokenProviderFactory().create() }
        single<PushHandler> { PushHandlerFactory().create() }
        single<AudioPlayer> { AudioPlayerFactory().create() }
        single<VideoPlayer> { VideoPlayerFactory().create() }
        single { ActivityProvider() }
        single { HapticsFactory().create() }
        single { ClipboardFactory().create() }
        single { ShareSheetFactory().create() }
        single { ImagePickerFactory().create() }
        single { BiometricAuthFactory().create() }
        single { DeepLinkHandlerFactory().create() }
        single { GallerySaverFactory().create() }
    }

val dataModule =
    module {
        // Backend config — platform-aware base URL (local/staging by default, never
        // production unless explicitly overridden). See data/config/BackendConfig.kt
        // and the per-platform actuals (Desktop=localhost, Android emulator=10.0.2.2).
        single<BaseUrlProvider> { platformBaseUrlProvider() }

        // KV stores
        single { KvStore(com.russhwolf.settings.Settings()) }

        // Fingerprint generator (depends on platform provider + secure storage)
        single<DeviceFingerprintGenerator> {
            DeviceFingerprintGeneratorImpl(
                provider = get(),
                secureStorage = get(),
                hash = ::fingerprintHashHex,
            )
        }

        // HTTP client
        single { providePlatformHttpEngineFactory() }
        single {
            ApiClientFactory(
                engineFactory = get(),
                baseUrlProvider = get(),
                secureStorage = get(),
                fingerprintGenerator = get(),
                logger = get(),
                isDebug =
                    me.onvo.platform
                        .providePlatformInfo()
                        .isDebug,
            )
        }
        single { get<ApiClientFactory>().create() }

        // Strategies
        single<PasswordHasher> { NoOpPasswordHasher() }

        // Repositories
        single<AuthRepository> {
            AuthRepositoryImpl(
                http = get(),
                secureStorage = get(),
                passwordHasher = get(),
                webOAuth = get(),
                appleSignIn = get(),
                dispatchers = get(),
                // Per-user caches wiped on logout so the next account starts clean (SessionScopedCache).
                sessionCaches =
                    listOf(
                        get<PostInteractionStore>(),
                        get<UserRepository>() as SessionScopedCache,
                    ),
            )
            // M5: cancel the app-lifetime validator scope on Koin teardown.
        } onClose { (it as? AuthRepositoryImpl)?.shutdown() }
        single<UserRepository> {
            UserRepositoryImpl(
                http = get(),
                baseUrlProvider = get(),
                fileReader = get(),
            )
        }
        single<me.onvo.domain.repository.MediaCatalog> { me.onvo.data.repository.MediaCatalogImpl(get()) }
        single<me.onvo.domain.repository.StoryDiscussion> { me.onvo.data.repository.StoryDiscussionImpl(get()) }
        single<me.onvo.domain.repository.AccountControls> { me.onvo.data.repository.AccountControlsImpl(get()) }
        single<me.onvo.domain.repository.QuestionActions> { me.onvo.data.repository.QuestionActionsImpl(get()) }
        single<FeedRepository> { FeedRepositoryImpl(http = get()) }
        // App-scoped single source of truth for post like/bookmark/repost state. Wraps FeedRepository
        // so every feed surface (Home, PostDetails, Profile, Discovery, Bookmarks) stays in sync.
        single { PostInteractionStore(feedRepository = get(), dispatchers = get()) }
        single<StoriesRepository> {
            StoriesRepositoryImpl(
                http = get(),
                baseUrlProvider = get(),
                fileReader = get(),
            )
        }
        single { MessagingRepositoryImpl(http = get()) }
        single<MessagingRepository> { get<MessagingRepositoryImpl>() }
        single<me.onvo.domain.repository.DirectMessagesRepository> { get<MessagingRepositoryImpl>() }
        single<MediaRepository> {
            MediaRepositoryImpl(
                http = get(),
                baseUrlProvider = get(),
                fileReader = get(),
                dispatchers = get(),
            )
        }
        single<NotificationsRepository> { NotificationsRepositoryImpl(http = get()) }
        single<DeviceTokenRepository> { DeviceTokenRepositoryImpl(http = get()) }
        // Consumer side of push: register the FCM token (+ rotations) with POST /v3/devices while
        // authenticated. Owns an app-lifetime scope, so cancel it on Koin teardown.
        single {
            PushRegistrationCoordinator(
                authRepository = get(),
                pushTokenProvider = get(),
                deviceTokens = get(),
                platform =
                    me.onvo.platform
                        .providePlatformInfo()
                        .name,
                dispatchers = get(),
            )
        } onClose { it?.shutdown() }
        single<SearchRepository> { SearchRepositoryImpl(http = get()) }
        single<SettingsRepository> {
            SettingsRepositoryImpl(http = get(), passwordHasher = get())
        }
        single<BlockingRepository> { BlockingRepositoryImpl(http = get()) }
        single<ReportingRepository> { ReportingRepositoryImpl(http = get()) }
        single<AdsRepository> { StubAdsRepository() }
        single<LanguageRepository> { LanguageRepositoryImpl(get()) }
        single<ThemeRepository> { ThemeRepositoryImpl(get()) }
    }

val domainModule =
    module {
        factory { LoginUseCase(get()) }
        factory { SignupUseCase(get()) }
        factory { LogoutUseCase(get()) }
        factory { IsUserRegisteredUseCase(get()) }
        factory { RequestPasswordResetUseCase(get()) }
        factory { SubmitResetCodeUseCase(get()) }
        factory { ChangePasswordUseCase(get()) }
    }

val presentationModule =
    module {
        viewModel {
            LoginViewModel(
                savedStateHandle = get(),
                loginUseCase = get(),
                authRepository = get(),
                dispatchers = get(),
            )
        }
        viewModel { SignupViewModel(savedStateHandle = get(), signupUseCase = get(), dispatchers = get()) }
        viewModel { ResetPasswordViewModel(requestReset = get(), submitCode = get(), changePassword = get(), dispatchers = get()) }
        viewModel { HomeViewModel(savedStateHandle = get(), feedRepository = get(), interactions = get(), dispatchers = get()) }
        viewModel { SearchViewModel(savedStateHandle = get(), repository = get(), userRepository = get(), dispatchers = get()) }
        viewModel { me.onvo.presentation.feature.messages.DirectMessagesViewModel(get(), get()) }
        viewModel { NotificationsViewModel(repository = get(), dispatchers = get()) }
        viewModel {
            ProfileViewModel(
                userRepository = get(),
                feedRepository = get(),
                interactions = get(),
                dispatchers = get(),
                blocking = get(),
            )
        }
        viewModel { DiscoveryViewModel(feedRepository = get(), interactions = get(), dispatchers = get()) }
        viewModel { MessagesViewModel(repository = get(), settings = get(), userRepository = get(), dispatchers = get()) }
        viewModel { StoriesViewModel(repository = get(), userRepository = get(), dispatchers = get()) }
        viewModel { PremiumViewModel(userRepository = get(), dispatchers = get()) }
        viewModel { ReportViewModel(repository = get(), dispatchers = get()) }
        viewModel { PostDetailsViewModel(feedRepository = get(), interactions = get(), dispatchers = get()) }
        viewModel { BookmarksViewModel(feedRepository = get(), interactions = get(), dispatchers = get()) }
        viewModel { FollowersViewModel(userRepository = get(), dispatchers = get()) }
        viewModel { me.onvo.presentation.feature.profile.ProfilePeopleViewModel(repository = get(), dispatchers = get()) }
        viewModel { me.onvo.presentation.feature.profile.MyCommentsViewModel(repository = get(), interactions = get(), dispatchers = get()) }
        viewModel { SendBoxViewModel(messaging = get(), feed = get(), media = get(), interactions = get(), dispatchers = get()) }
        viewModel {
            SettingsViewModel(
                dispatchers = get(),
            )
        }
    }

fun appModules() = listOf(coreModule, platformModule, dataModule, domainModule, presentationModule)

/** Deterministic 128-bit FNV-1a hex digest for the opaque device fingerprint header. */
private fun fingerprintHashHex(input: String): String {
    var h1 = -3750763034362895579L
    var h2 = 6364136223846793005L
    for (b in input.encodeToByteArray()) {
        val v = b.toLong() and 0xffL
        h1 = (h1 xor v) * 1099511628211L
        h2 = (h2 xor (v + 0x9e3779b9L)) * 1099511628211L
    }
    return h1.toULong().toString(16).padStart(16, '0') +
        h2.toULong().toString(16).padStart(16, '0')
}

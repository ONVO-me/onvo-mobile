package me.onvo.composeApp.di

import kotlinx.io.files.Path
import me.onvo.composeApp.device.LanguageLink
import me.onvo.core.dispatcher.AppCoroutineScope
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.data.account.AuthRepositoryImpl as AccountAuthRepositoryImpl
import me.onvo.data.account.DevicesRepositoryImpl
import me.onvo.data.account.LoginTokens
import me.onvo.data.account.SettingsStore
import me.onvo.data.agents.AgentsRepositoryImpl
import me.onvo.data.api.ResponseCache
import me.onvo.data.auth.AuthRepositoryImpl
import me.onvo.data.auth.Md5PasswordHasher
import me.onvo.data.build.BuildRepositoryImpl
import me.onvo.data.build.BuilderRepositoryImpl
import me.onvo.data.build.MindwireChatClientImpl
import me.onvo.data.build.PlanKeeper
import me.onvo.data.config.BaseUrlProvider
import me.onvo.data.crew.CrewRepositoryImpl
import me.onvo.data.membership.GiftsRepositoryImpl
import me.onvo.data.membership.MembershipRepositoryImpl
import me.onvo.data.preferences.DevicePreferencesRepositoryImpl
import me.onvo.data.preferences.LanguageRepositoryImpl
import me.onvo.data.preferences.ThemeRepositoryImpl
import me.onvo.data.repository.BlockingRepositoryImpl
import me.onvo.data.repository.DeviceTokenRepositoryImpl
import me.onvo.data.repository.SettingsRepositoryImpl
import me.onvo.data.repository.UserRepositoryImpl
import me.onvo.data.session.accountOf
import me.onvo.domain.account.AccountRepository
import me.onvo.domain.account.AuthRepository as AccountAuthRepository
import me.onvo.domain.account.DeviceInfo
import me.onvo.domain.account.DevicesRepository
import me.onvo.domain.account.PreferencesRepository
import me.onvo.domain.agents.AgentsRepository
import me.onvo.domain.auth.PasswordHasher
import me.onvo.domain.build.BuildRepository
import me.onvo.domain.build.BuilderRepository
import me.onvo.domain.build.MindwireChatClient
import me.onvo.domain.crew.CrewRepository
import me.onvo.domain.feature.feed.PostInteractionStore
import me.onvo.domain.membership.GiftsRepository
import me.onvo.domain.membership.MembershipRepository
import me.onvo.domain.repository.AuthRepository
import me.onvo.domain.repository.BlockingRepository
import me.onvo.domain.repository.DeviceTokenRepository
import me.onvo.domain.repository.LanguageRepository
import me.onvo.domain.repository.SettingsRepository
import me.onvo.domain.repository.ThemeRepository
import me.onvo.domain.repository.UserRepository
import me.onvo.domain.session.SessionScopedCache
import me.onvo.domain.settings.DevicePreferencesRepository
import me.onvo.platform.PlatformInfo
import me.onvo.platform.fingerprint.DeviceFingerprintGenerator
import org.koin.dsl.binds
import org.koin.dsl.module
import org.koin.dsl.onClose

/** Who is signed in, their settings, devices and membership, the studio and its agents. */
val accountModule =
    module {
        // The account (warmed asynchronously by startBackground so startKoin stays instant).
        single {
            LoginTokens(storage = get(), caches = { getAll<SessionScopedCache>() + get<ResponseCache>() })
                .apply { watch(get<AppCoroutineScope>().scope) }
        }
        single<AccountAuthRepository> {
            AccountAuthRepositoryImpl(
                api = get(),
                http = get(),
                storage = get(),
                tokens = get(),
                browser = get(),
                scope = get<AppCoroutineScope>().scope,
                appleSignIn = get(),
            )
        }
        single { SettingsStore(api = get(), values = get(), tokens = get(), scope = get<AppCoroutineScope>().scope) } binds
            arrayOf(AccountRepository::class, PreferencesRepository::class, SessionScopedCache::class)
        single {
            val platform = get<PlatformInfo>()
            val fingerprint = get<DeviceFingerprintGenerator>()
            DevicesRepositoryImpl(api = get(), scope = get<AppCoroutineScope>().scope) {
                DeviceInfo(
                    platform = platform.name.lowercase(),
                    osVersion = platform.version,
                    model = platform.deviceModel,
                    deviceId = fingerprint.getOrCreate(),
                    appVersion = platform.appVersion,
                )
            }
        } binds arrayOf(DevicesRepository::class, SessionScopedCache::class)
        single { MembershipRepositoryImpl(api = get(), scope = get<AppCoroutineScope>().scope, tokens = get()) } binds
            arrayOf(MembershipRepository::class, SessionScopedCache::class)
        single<CrewRepository> { CrewRepositoryImpl(api = get()) }
        single<GiftsRepository> { GiftsRepositoryImpl(api = get()) }
        single {
            val addresses = get<BaseUrlProvider>()
            AgentsRepositoryImpl(api = get(), scope = get<AppCoroutineScope>().scope) { addresses.get().apiBaseUrl.trimEnd('/') + "/v3" }
        } binds arrayOf(AgentsRepository::class, SessionScopedCache::class)
        single {
            val plans =
                PlanKeeper(
                    folder = get<PlatformInfo>().privateFolder?.let { Path(it, "plan") },
                    io = get<DispatcherProvider>().io,
                    account = accountOf(get()),
                )
            BuildRepositoryImpl(api = get(), plans = plans, scope = get<AppCoroutineScope>().scope)
        } binds arrayOf(BuildRepository::class, SessionScopedCache::class)
        single<BuilderRepository> { BuilderRepositoryImpl(api = get()) }
        single<MindwireChatClient> { MindwireChatClientImpl(http = get()) }

        // What the old screens use
        single<PasswordHasher> { Md5PasswordHasher() }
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
                        get<ResponseCache>(),
                    ) + socialCaches(),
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
        single<me.onvo.domain.repository.AccountControls> {
            me.onvo.data.repository
                .AccountControlsImpl(get())
        }
        single<DeviceTokenRepository> { DeviceTokenRepositoryImpl(http = get()) }
        single<SettingsRepository> {
            SettingsRepositoryImpl(http = get(), passwordHasher = get())
        }
        single<BlockingRepository> { BlockingRepositoryImpl(http = get()) }
        single<LanguageRepository> { LanguageRepositoryImpl(get()) }
        single<ThemeRepository> { ThemeRepositoryImpl(get()) }
        single<DevicePreferencesRepository> { DevicePreferencesRepositoryImpl(get()) }
        single { LanguageLink(get(), get(), get(), get()) }
    }

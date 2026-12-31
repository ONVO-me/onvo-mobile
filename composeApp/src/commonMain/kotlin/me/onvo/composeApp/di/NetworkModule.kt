package me.onvo.composeApp.di

import com.russhwolf.settings.Settings
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.withContext
import kotlinx.io.files.Path
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.net.OnvoHosts
import me.onvo.core.text.Strings
import me.onvo.data.api.Api
import me.onvo.data.api.ResponseCache
import me.onvo.data.config.BaseUrlProvider
import me.onvo.data.config.platformBaseUrlProvider
import me.onvo.data.fingerprint.DeviceFingerprintGeneratorImpl
import me.onvo.data.http.ApiClientFactory
import me.onvo.data.http.ClientIdentity
import me.onvo.data.http.StorageKeys
import me.onvo.data.session.AccountServices
import me.onvo.data.session.SessionSignals
import me.onvo.data.session.accountOf
import me.onvo.data.settings.KvStore
import me.onvo.navigation.PublicAddress
import me.onvo.platform.PlatformInfo
import me.onvo.platform.fingerprint.DeviceFingerprintGenerator
import me.onvo.platform.http.providePlatformHttpEngineFactory
import me.onvo.platform.providePlatformInfo
import me.onvo.platform.storage.SecureStorage
import me.onvo.play.network.GuestPass
import org.koin.dsl.module
import org.koin.dsl.onClose

/** How the app talks to the server: addresses, keys, the shared HTTP client. */
val networkModule =
    module {
        // Backend config — platform-aware base URL (local/staging by default, never
        // production unless explicitly overridden). See data/config/BackendConfig.kt
        // and the per-platform actuals (Desktop=localhost, Android emulator=10.0.2.2).
        single<BaseUrlProvider> { platformBaseUrlProvider() }
        // KV stores
        single<Settings> { Settings() }
        single { KvStore(get()) }
        // Fingerprint generator (depends on platform provider + secure storage)
        single<DeviceFingerprintGenerator> {
            DeviceFingerprintGeneratorImpl(
                provider = get(),
                secureStorage = get(),
                hash = { input ->
                    me.onvo.data.auth
                        .Md5PasswordHasher()
                        .hash(input)
                },
            )
        }
        // HTTP client
        single { providePlatformHttpEngineFactory() }
        single { providePlatformInfo() }
        single { SessionSignals() }
        single {
            val platform = get<PlatformInfo>()
            ClientIdentity(platform.appVersion, platform.version, platform.deviceModel) { Strings.language.value }
        }
        // One guest identity even if the first message and the first room open together.
        single {
            val storage = get<SecureStorage>()
            val io = get<DispatcherProvider>().io
            GuestPass(
                load = { withContext(io) { storage.getString(StorageKeys.GUEST_PASS) } },
                save = { pass ->
                    withContext(io) {
                        if (pass == null) storage.remove(StorageKeys.GUEST_PASS) else storage.putString(StorageKeys.GUEST_PASS, pass)
                    }
                },
            )
        }
        single {
            val guest = get<GuestPass>()
            ApiClientFactory(
                engineFactory = get(),
                baseUrlProvider = get(),
                secureStorage = get(),
                fingerprintGenerator = get(),
                logger = get(),
                isDebug = get<PlatformInfo>().isDebug,
                signals = get(),
                identity = get(),
                guestGrant = { send ->
                    guest.present { cookie ->
                        val response = send(cookie)
                        GuestPass.Answer(response, response.headers.getAll(HttpHeaders.SetCookie)?.joinToString(", "))
                    }
                },
            )
        }
        single { get<ApiClientFactory>().create() }
        single {
            ResponseCache(
                folder = get<PlatformInfo>().cacheFolder?.let { Path(it, "answers") },
                io = get<DispatcherProvider>().io,
                account = accountOf(get()),
            )
        }
        single { Api(http = get(), saved = get(), work = get<DispatcherProvider>().default) }
        single { get<BaseUrlProvider>().get().hosts(isDebug = get<PlatformInfo>().isDebug) }
        single { PublicAddress(site = get<OnvoHosts>().site) }
        // The login, the badges and the live connection of this device (warmed in startBackground).
        single {
            AccountServices(
                http = get(),
                api = get(),
                signals = get(),
                settings = get(),
                storage = get(),
                dispatchers = get(),
            )
        } onClose { it?.close() }
        single { get<AccountServices>().session }
        single { get<AccountServices>().live }
        single { get<AccountServices>().badges }
    }

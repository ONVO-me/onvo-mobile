package me.onvo.data.session

import com.russhwolf.settings.MapSettings
import io.ktor.client.engine.cio.CIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import me.onvo.core.dispatcher.DefaultDispatcherProvider
import me.onvo.core.log.KermitAppLogger
import me.onvo.core.result.AppResult
import me.onvo.data.LiveOnvoApi
import me.onvo.data.api.Api
import me.onvo.data.api.ApiRequest
import me.onvo.data.api.Auth
import me.onvo.data.api.ResponseCache
import me.onvo.data.api.jsonBody
import me.onvo.data.http.ApiClientFactory
import me.onvo.data.http.StorageKeys
import me.onvo.data.settings.KvStore
import me.onvo.domain.live.AccountTopics
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.member
import me.onvo.platform.fingerprint.DeviceFingerprintGenerator
import me.onvo.platform.storage.SecureStorage

/** The login, its token and the live connection against the real API of the test stack. */
class AccountLiveTest {
    private class Memory : SecureStorage {
        private val map = java.util.concurrent.ConcurrentHashMap<String, String>()

        override fun putString(
            key: String,
            value: String,
        ) {
            map[key] = value
        }

        override fun getString(key: String): String? = map[key]

        override fun remove(key: String) {
            map.remove(key)
        }

        override fun clear() = map.clear()

        override fun contains(key: String) = map.containsKey(key)
    }

    private class Device {
        val storage = Memory()
        val signals = SessionSignals()
        val http =
            ApiClientFactory(
                engineFactory = CIO,
                baseUrlProvider = LiveOnvoApi.baseUrlProvider(),
                secureStorage = storage,
                fingerprintGenerator =
                    object : DeviceFingerprintGenerator {
                        override suspend fun getOrCreate() = "unused"
                    },
                logger = KermitAppLogger(),
                signals = signals,
            ).create()
        val api = Api(http, ResponseCache(null, Dispatchers.IO, accountOf(storage)))

        suspend fun signIn(name: String) {
            val body = jsonBody("identifier" to name, "password" to LiveOnvoApi.DEV_PASSWORD)
            val pair =
                assertIs<AppResult.Success<Pair<String, String>>>(
                    api.post("auth/login", body, auth = Auth.None) { row ->
                        (row.text("access_token") ?: row.missing("access_token")) to
                            (row.text("refresh_token") ?: row.missing("refresh_token"))
                    },
                ).value
            storage.putString(StorageKeys.ACCESS_TOKEN, pair.first)
            storage.putString(StorageKeys.REFRESH_TOKEN, pair.second)
        }
    }

    private fun live(test: suspend () -> Unit) {
        if (LiveOnvoApi.enabled) runBlocking { withTimeout(60.seconds) { test() } }
    }

    @Test
    fun aMessageReachesTheOtherPersonAtOnce() = live {
        val (sender, receiver) = Device() to Device()
        sender.signIn("maya")
        receiver.signIn("sana")
        val account =
            AccountServices(
                receiver.http,
                receiver.api,
                receiver.signals,
                KvStore(MapSettings()),
                receiver.storage,
                DefaultDispatcherProvider(),
            )
        try {
            val me =
                account.session.state
                    .first { it is SessionState.Member }
                    .member
            assertEquals("sana", me?.author?.username)
            account.live.start()
            account.live.isConnected.first { it }
            val before =
                account.live.counts
                    .filterNotNull()
                    .first()
            runBlocking {
                // The first update only says that the connection stands.
                val changed = async { account.live.changes(AccountTopics.DirectMessages).first() }
                kotlinx.coroutines.delay(1500)
                val sent = sender.api.post("dms", jsonBody("recipient_id" to me?.id?.toLong(), "body" to "Hello from the live test"))
                assertIs<AppResult.Success<Unit>>(sent)
                assertTrue(AccountTopics.DirectMessages in changed.await())
            }
            val after =
                account.live.counts
                    .filterNotNull()
                    .first { it != before }
            assertTrue(after.unreadMessages > before.unreadMessages)
            assertEquals(after, account.badges.counts.first { it == after })
        } finally {
            account.close()
        }
    }

    @Test
    fun aGuestAndARenewedToken() = live {
        val device = Device()
        assertIs<AppResult.Success<*>>(device.api.answer(ApiRequest.get("games", "limit" to 1, auth = Auth.AnonOrUser)))
        assertEquals("anon", AccessToken.read(assertNotNull(device.storage.getString(StorageKeys.GUEST_TOKEN)))?.subject?.take(4))

        device.signIn("leo")
        val refresh = device.storage.getString(StorageKeys.REFRESH_TOKEN)
        // Not a token of the server: it says that it has run out, so it must be replaced before it leaves.
        device.storage.putString(
            StorageKeys.ACCESS_TOKEN,
            me.onvo.data.TestServer
                .token("0", expiresAt = 1),
        )
        val name = device.api.get("auth/status") { it.accountStatus()?.author?.username }
        assertEquals("leo", assertIs<AppResult.Success<String>>(name).value)
        assertNotEquals(refresh, device.storage.getString(StorageKeys.REFRESH_TOKEN))
    }
}

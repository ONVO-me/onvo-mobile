package me.onvo.data.demo

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.log.AppLogger
import me.onvo.core.result.AppResult
import me.onvo.data.auth.AuthRepositoryImpl
import me.onvo.data.config.ProductionBackend
import me.onvo.data.config.StaticBaseUrlProvider
import me.onvo.data.http.ApiClientFactory
import me.onvo.data.repository.AccountControlsImpl
import me.onvo.data.repository.FeedRepositoryImpl
import me.onvo.data.repository.MessagingRepositoryImpl
import me.onvo.data.repository.NotificationsRepositoryImpl
import me.onvo.data.repository.SearchRepositoryImpl
import me.onvo.data.repository.SettingsRepositoryImpl
import me.onvo.data.repository.StoriesRepositoryImpl
import me.onvo.data.repository.UserRepositoryImpl
import me.onvo.domain.auth.PasswordHasher
import me.onvo.domain.common.PageCursor
import me.onvo.domain.feature.auth.AuthState
import me.onvo.domain.feature.messaging.InboxTab
import me.onvo.platform.auth.AppleSignInLauncher
import me.onvo.platform.auth.AppleSignInResult
import me.onvo.platform.auth.OAuthLaunchResult
import me.onvo.platform.auth.WebOAuthLauncher
import me.onvo.platform.fingerprint.DeviceFingerprintGenerator
import me.onvo.platform.storage.LocalFileReader

@OptIn(ExperimentalCoroutinesApi::class)
class DemoModeEngineTest {
    private fun <T> AppResult<T, *>.requireValue(): T = assertIs<AppResult.Success<T>>(this).value

    @Test
    fun demoModeBootsSignedInAndServesAllCoreRepositoriesEndToEnd() = runTest {
        val secureStorage = DemoModeEngine.createDemoSecureStorage()
        val baseUrls = StaticBaseUrlProvider(ProductionBackend.DEFAULT)
        val http =
            ApiClientFactory(
                engineFactory = DemoModeEngine.create(),
                baseUrlProvider = baseUrls,
                secureStorage = secureStorage,
                fingerprintGenerator = FixedFingerprint(),
                logger = SilentLogger(),
            ).create()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers =
            object : DispatcherProvider {
                override val main: CoroutineDispatcher = dispatcher
                override val io: CoroutineDispatcher = dispatcher
                override val default: CoroutineDispatcher = dispatcher
                override val unconfined: CoroutineDispatcher = dispatcher
            }
        val noOpHasher =
            object : PasswordHasher {
                override fun hash(plaintext: String): String = plaintext
            }

        val auth =
            AuthRepositoryImpl(
                http = http,
                secureStorage = secureStorage,
                passwordHasher = noOpHasher,
                webOAuth = NoWebOAuth(),
                appleSignIn = NoAppleSignIn(),
                dispatchers = dispatchers,
            )
        runCurrent()
        assertEquals(AuthState.Authenticated("1", "maya"), auth.authState.value)

        // Feed + Thread
        val feedRepo = FeedRepositoryImpl(http)
        val timeline = feedRepo.fetchTimeline(PageCursor.FirstPage).requireValue()
        assertEquals(5, timeline.items.size)
        val thread = feedRepo.fetchThread("101", "101").requireValue()
        assertEquals("101", thread.root.id)
        assertEquals(2, thread.replies.size)

        // Stories
        val storiesRepo = StoriesRepositoryImpl(http, baseUrls, LocalFileReader())
        val storyFeed = storiesRepo.fetchStoriesFeed(PageCursor.FirstPage).requireValue()
        assertTrue(storyFeed.followedStories.isNotEmpty())

        // Inbox + Sent + DMs (verifies iOS bug #3/#28 fix: sender_id & isFromMe populated)
        val messagingRepo = MessagingRepositoryImpl(http)
        assertEquals(4, messagingRepo.fetchInbox(InboxTab.Inbox, PageCursor.FirstPage).requireValue().conversations.size)
        assertEquals(1, messagingRepo.fetchInbox(InboxTab.Sent, PageCursor.FirstPage).requireValue().conversations.size)
        assertEquals(4, messagingRepo.conversations(PageCursor.FirstPage).requireValue().items.size)
        val dmMessages = messagingRepo.fetchConversation("2", PageCursor.FirstPage).requireValue().items
        assertEquals(8, dmMessages.size)
        assertEquals("2", dmMessages[0].senderId)
        assertFalse(dmMessages[0].isFromMe)
        assertEquals("1", dmMessages[1].senderId)
        assertTrue(dmMessages[1].isFromMe)

        // Notifications, Profile, Search, Settings, Devices
        assertEquals(5, NotificationsRepositoryImpl(http).fetch(PageCursor.FirstPage).requireValue().items.size)
        val profile = UserRepositoryImpl(http, baseUrls, LocalFileReader()).fetchUser(username = "maya").requireValue()
        assertEquals("maya", profile.username)
        val searchHits = SearchRepositoryImpl(http).searchUsers("imani").requireValue()
        assertEquals(1, searchHits.size)
        assertEquals("imani", searchHits.single().username)
        assertTrue(SettingsRepositoryImpl(http, noOpHasher).fetchSafety().requireValue().profanityFilter)
        assertEquals(1, AccountControlsImpl(http).devices().requireValue().size)

        auth.shutdown()
        http.close()
    }

    private class FixedFingerprint : DeviceFingerprintGenerator {
        override suspend fun getOrCreate(): String = "demo-fp"
    }

    private class SilentLogger : AppLogger {
        override fun verbose(message: String, throwable: Throwable?, tag: String?) = Unit
        override fun debug(message: String, throwable: Throwable?, tag: String?) = Unit
        override fun info(message: String, throwable: Throwable?, tag: String?) = Unit
        override fun warn(message: String, throwable: Throwable?, tag: String?) = Unit
        override fun error(message: String, throwable: Throwable?, tag: String?) = Unit
    }

    private class NoWebOAuth : WebOAuthLauncher {
        override suspend fun launch(authorizationUrl: String, callbackScheme: String) = OAuthLaunchResult.Cancelled
    }

    private class NoAppleSignIn : AppleSignInLauncher {
        override suspend fun launch() = AppleSignInResult.Cancelled
    }
}

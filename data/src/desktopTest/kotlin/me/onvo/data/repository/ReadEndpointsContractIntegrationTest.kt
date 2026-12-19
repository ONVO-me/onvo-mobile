package me.onvo.data.repository

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.url
import io.ktor.client.statement.bodyAsText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.data.LiveOnvoApi
import me.onvo.data.auth.NoOpPasswordHasher
import me.onvo.domain.common.PageCursor
import me.onvo.platform.storage.LocalFileReader

/**
 * Read-path contract — proves the migrated repositories send/receive/parse against LOCAL
 * **onvo-new-api** (`/v3`) for profile, social graph, search, stories, notifications and settings.
 * Toggle-gated (`ONVO_LIVE_TESTS=1`); reads as the seeded dev account via [LiveOnvoApi]. Non-destructive.
 *
 * The profile/social-graph target id is resolved DYNAMICALLY at runtime (a suggested user, else the
 * caller's own id from `GET /v3/auth/status`) instead of a hardcoded seed id, so it survives a reseed.
 */
class ReadEndpointsContractIntegrationTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

    @Test
    fun `core read endpoints parse against onvo-new-api`() = runBlocking {
        if (!LiveOnvoApi.enabled) {
            println("[skip] ReadEndpointsContractIntegrationTest — set ONVO_LIVE_TESTS=1")
            return@runBlocking
        }
        val http = LiveOnvoApi.loggedInClient()
        val base = LiveOnvoApi.baseUrlProvider()
        val files = LocalFileReader()

        val users = UserRepositoryImpl(http = http, baseUrlProvider = base, fileReader = files)
        val search = SearchRepositoryImpl(http)
        val stories = StoriesRepositoryImpl(http = http, baseUrlProvider = base, fileReader = files)
        val notifications = NotificationsRepositoryImpl(http)
        val settings = SettingsRepositoryImpl(http = http, passwordHasher = NoOpPasswordHasher())

        // Resolve a real profile id at runtime: a suggested user if any, else the caller's own id.
        val me =
            when (val r = users.fetchCurrentUser()) {
                is AppResult.Success -> r.value.user.id
                is AppResult.Failure -> fail("fetchCurrentUser failed: ${r.error}")
            }
        val targetId = firstSuggestedUserId(http) ?: me

        // Profile of the resolved user resolves by id (round-trips the requested id).
        val profile = ok("users.fetchUser($targetId)", users.fetchUser(id = targetId))
        assertEquals(targetId, profile.id, "fetchUser should resolve the requested id")

        // Social graph for that user.
        ok("users.fetchFollowers($targetId)", users.fetchFollowers(targetId, PageCursor.FirstPage))
        ok("users.fetchFollowing($targetId)", users.fetchFollowing(targetId, PageCursor.FirstPage))

        // Search, stories feed, notifications, settings.
        ok("search.searchUsers(a)", search.searchUsers("a"))
        ok("stories.fetchStoriesFeed", stories.fetchStoriesFeed(PageCursor.FirstPage))
        ok("notifications.fetch", notifications.fetch(PageCursor.FirstPage))
        ok("settings.fetch", settings.fetch())

        http.close()
    }

    /** First suggested user id, or null if the seed offers none. */
    private suspend fun firstSuggestedUserId(http: HttpClient): String? {
        val res = http.get { url("users/suggested") }
        val raw = res.bodyAsText()
        if (res.status.value !in 200..299) return null
        val data = runCatching { json.parseToJsonElement(raw).jsonObject["data"]?.jsonArray }.getOrNull() ?: return null
        return data
            .firstOrNull()
            ?.let { runCatching { it.jsonObject["id"]?.jsonPrimitive?.content }.getOrNull() }
            ?.takeIf { it.isNotBlank() }
    }

    private fun <T> ok(
        name: String,
        r: AppResult<T, AppError>,
    ): T = when (r) {
        is AppResult.Success -> r.value
        is AppResult.Failure -> fail("$name failed against onvo-new-api: ${r.error}")
    }
}

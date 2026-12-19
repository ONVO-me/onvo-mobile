package me.onvo.data.repository

import kotlin.test.Test
import kotlin.test.fail
import kotlinx.coroutines.runBlocking
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.data.LiveOnvoApi
import me.onvo.data.auth.NoOpPasswordHasher
import me.onvo.platform.storage.LocalFileReader

/**
 * Live contract for the migrated (onvo-new-api `/v3`) Settings + Blocking repos (toggle-gated,
 * seeded dev `you` / `password123`).
 *
 * Verifies the block→list→unblock round-trip against the real server:
 *  1. resolve a seeded target user (`@maya`) to its numeric id;
 *  2. `BlockingRepository.block` → `POST /v3/mutes { target_user_id, action:"mute" }`;
 *  3. `fetchBlocked` → `GET /v3/settings/blocked` and assert the target now appears;
 *  4. `unblock` → `POST /v3/mutes { action:"unmute" }` and assert it's gone (keeps the suite
 *     rerunnable). Also confirms `SettingsRepository.fetch` (GET /v3/settings) parses.
 */
class SettingsContractIntegrationTest {
    @Test
    fun `block, list, unblock round trip against onvo-new-api`() = runBlocking {
        if (!LiveOnvoApi.enabled) {
            println("[skip] SettingsContractIntegrationTest — set ONVO_LIVE_TESTS=1")
            return@runBlocking
        }
        val http = LiveOnvoApi.loggedInClient()
        val users = UserRepositoryImpl(http, LiveOnvoApi.baseUrlProvider(), LocalFileReader())
        val settings = SettingsRepositoryImpl(http = http, passwordHasher = NoOpPasswordHasher())
        val blocking = BlockingRepositoryImpl(http)

        // 0) Settings GET parses.
        ok("settings.fetch", settings.fetch())

        // 1) Resolve a seeded target (a different account than `you`).
        val target = ok("users.fetch(@maya)", users.fetchUser(id = null, username = "maya"))
        val targetId = target.id

        // 2) Block, then assert it shows in the blocked list.
        ok("block($targetId)", blocking.block(targetId))
        val afterBlock = ok("fetchBlocked (after block)", blocking.fetchBlocked())
        if (afterBlock.none { it.id == targetId }) {
            fail("blocked user $targetId did not appear in /v3/settings/blocked: ${afterBlock.map { it.id }}")
        }

        // 3) Unblock, then assert it's gone (suite stays rerunnable).
        ok("unblock($targetId)", blocking.unblock(targetId))
        val afterUnblock = ok("fetchBlocked (after unblock)", blocking.fetchBlocked())
        if (afterUnblock.any { it.id == targetId }) {
            fail("unblocked user $targetId still present in /v3/settings/blocked: ${afterUnblock.map { it.id }}")
        }

        http.close()
    }

    private fun <T> ok(
        name: String,
        r: AppResult<T, AppError>,
    ): T = when (r) {
        is AppResult.Success -> r.value
        is AppResult.Failure -> fail("$name failed against onvo-new-api: ${r.error}")
    }
}

package me.onvo.core.error

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import me.onvo.core.text.Strings
import me.onvo.core.text.loadStringTable

class ErrorTextTest {
    private val table = loadStringTable(Strings.areas)

    private fun refusal(
        status: Int,
        code: String,
        details: Map<String, Any?> = emptyMap(),
    ) = Refusal(status, code, "A sentence of the server", details, null)

    private val all =
        listOf(
            AppError.Network.NoConnection(),
            AppError.Network.Timeout(),
            AppError.Network.ServerError(503),
            AppError.Network.ClientError(400, null),
            AppError.Network.ClientError(403, null),
            AppError.Network.ClientError(404, null),
            AppError.Network.ClientError(422, null),
            AppError.Network.RateLimited(null),
            AppError.Network.RegionBlocked(),
            AppError.Network.Conflict(null),
            AppError.Network.Serialization(),
            AppError.Network.Unknown(),
            AppError.Auth.InvalidCredentials(),
            AppError.Auth.SessionExpired(),
            AppError.Auth.AccountLocked(),
        ) + PlanReason.entries.map { AppError.Network.PlanRequired(it) }

    @Test
    fun everyErrorHasTextsInBothLanguages() {
        for (error in all) {
            for (key in listOf(error.textKey, error.kind.titleKey, error.kind.messageKey, error.kind.shortKey)) {
                for (language in listOf("en", "ar")) assertTrue(table.has(key, language), "$language: $key of $error")
            }
        }
    }

    @Test
    fun whatScreensAskFor() {
        assertTrue(AppError.Network.NoConnection().isOffline)
        assertTrue(AppError.Network.ClientError(404, null).isNotFound)
        assertTrue(AppError.Network.ClientError(403, null).isForbidden)
        assertTrue(AppError.Network.ServerError(503).isTemporary)
        assertEquals(PlanReason.Voice, AppError.Network.PlanRequired(PlanReason.Voice).planReason)
        val invalid = AppError.Network.ClientError(422, null, refusal = refusal(422, "validation_failed", mapOf("path" to "/username")))
        assertEquals("username", invalid.field)
        assertEquals("A sentence of the server", invalid.serverMessage)
        assertNull(AppError.Network.NoConnection().status)
    }

    @Test
    fun howLongToWait() {
        assertEquals(5.seconds, Refusal.retryAfter("5", emptyMap()))
        assertEquals(3600.seconds, Refusal.retryAfter("999999", emptyMap()))
        assertEquals(1500.milliseconds, Refusal.retryAfter(null, mapOf("retryAfterMs" to 1500L)))
        assertNull(Refusal.retryAfter("Fri, 25 Dec 2026 04:00:00 GMT", emptyMap()))
        assertNotNull(Refusal.retryAfter("0", emptyMap()))
    }
}
